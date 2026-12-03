"""Read operational appointments from their hospital owners, independently of clinical FHIR consent."""
from concurrent.futures import ThreadPoolExecutor

from django.conf import settings
from rest_framework.exceptions import PermissionDenied
from rest_framework.response import Response
from rest_framework.views import APIView

from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import (
    HOSPITALS,
    HOSPITAL_NAMES,
    IntegrationError,
    KeycloakTokenBroker,
    _json_request,
    _roles,
)


def _read_hospital_appointments(subject_token, subject, config):
    code, url_setting, audience = config
    try:
        token = KeycloakTokenBroker().exchange(subject_token, subject, audience, ["patient:read"])
        base = getattr(settings, url_setting).rstrip("/")
        appointments = _json_request(f"{base}/api/pacientes/me/citas", token, timeout=10)
        if not isinstance(appointments, list) or any(
            not isinstance(item, dict) or item.get("sourceHospital") != code or not item.get("id")
            for item in appointments
        ):
            raise IntegrationError("UPSTREAM_CONTRACT_INVALID")

        # Empty schedules need no catalog calls. When history exists, resolve its
        # display labels from the owning hospital without exposing subject IDs.
        service_names = {}
        doctor_names = {}
        if appointments:
            try:
                services = _json_request(f"{base}/api/servicios", token, timeout=10)
                doctors = _json_request(f"{base}/api/medicos", token, timeout=10)
                if not isinstance(services, list) or not isinstance(doctors, list):
                    raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
                service_names = {
                    str(item.get("code")): item.get("name")
                    for item in services
                    if isinstance(item, dict) and item.get("code") and item.get("name")
                }
                doctor_names = {
                    str(item.get("subject")): item.get("name")
                    for item in doctors
                    if isinstance(item, dict)
                    and item.get("subject")
                    and item.get("name")
                    and item.get("sourceHospital") == code
                }
            except IntegrationError:
                # Keep the appointment history visible even if optional labels fail.
                service_names, doctor_names = {}, {}

        for appointment in appointments:
            appointment["hospitalName"] = HOSPITAL_NAMES[code]
            appointment["serviceName"] = service_names.get(
                str(appointment.get("serviceCode")), "Servicio médico"
            )
            appointment["doctorName"] = doctor_names.get(
                str(appointment.get("doctorSubject")), "Profesional de salud"
            )
            appointment.pop("doctorSubject", None)

        return {"sourceHospital": code, "status": "AVAILABLE", "appointments": appointments}
    except IntegrationError as error:
        return {
            "sourceHospital": code,
            "status": "UNAVAILABLE",
            "errorCode": error.code,
            "appointments": [],
        }


class OwnHospitalAppointments(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request):
        if "PACIENTE" not in _roles(request.auth):
            raise PermissionDenied("Se requiere una cuenta paciente.")
        raw = request.headers["Authorization"][7:].strip()
        subject = str(request.auth["sub"])

        # Read each hospital concurrently so one slow site does not make the
        # patient's full appointment history wait for all three sites in series.
        with ThreadPoolExecutor(max_workers=len(HOSPITALS)) as executor:
            hospitals = list(
                executor.map(
                    lambda config: _read_hospital_appointments(raw, subject, config),
                    HOSPITALS,
                )
            )

        available = sum(hospital["status"] == "AVAILABLE" for hospital in hospitals)
        status = "AVAILABLE" if available == len(HOSPITALS) else "PARTIAL" if available else "UNAVAILABLE"
        return Response(
            {"status": status, "hospitals": hospitals},
            status=200 if available else 503,
        )
