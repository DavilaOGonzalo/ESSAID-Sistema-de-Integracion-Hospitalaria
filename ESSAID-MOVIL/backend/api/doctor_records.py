"""Read-only cross-hospital appointment and attendance history for authorized doctors."""
from django.conf import settings
from django.utils import timezone
from urllib.parse import quote
from rest_framework.exceptions import NotFound, PermissionDenied
from rest_framework.response import Response
from rest_framework.views import APIView

from usuarios.models import MedicalAccessGrant, Paciente, PatientHospitalLink
from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import HOSPITALS, HOSPITAL_NAMES, IntegrationError, KeycloakTokenBroker, _json_request, _roles
from .permissions import IsActiveMedicalUserWithPermission


class DoctorPatientHospitalRecordsView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)
    permission_classes = (IsActiveMedicalUserWithPermission,)
    required_medical_permission = "paciente.leer"

    def get(self, request, paciente_id):
        patient = Paciente.objects.select_related("usuario").filter(pk=paciente_id).first()
        if not patient:
            raise NotFound("Paciente no encontrado.")
        if not MedicalAccessGrant.objects.filter(
            doctor__usuario__cuenta=request.user, patient=patient,
            scope__in=("read", "write"), revoked_at__isnull=True,
            valid_until__gt=timezone.now(),
        ).exists():
            raise PermissionDenied("No existe una autorización clínica vigente para este paciente.")
        if "MEDICO" not in _roles(request.auth):
            raise PermissionDenied("Se requiere una identidad médica.")

        raw = request.headers.get("Authorization", "")
        subject_token = raw[7:].strip() if raw.lower().startswith("bearer ") else ""
        if not subject_token:
            raise PermissionDenied("Token Bearer requerido.")
        subject = str(request.auth.get("sub", ""))
        broker = KeycloakTokenBroker()
        central_base = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
        central_token = None
        if central_base:
            try:
                central_token = broker.exchange(subject_token, subject,
                    getattr(settings, "ESSAID_CENTRAL_AUDIENCE", "essaid-central-api"), ["clinical:read"])
            except IntegrationError:
                # The live hospital read below remains available if the central snapshot API is offline.
                pass
        outcomes = []
        for code, url_setting, audience in HOSPITALS:
            link = PatientHospitalLink.objects.filter(
                patient=patient, hospital=code, status="VERIFIED",
                revoked_at__isnull=True, consent_at__isnull=False,
            ).first()
            if not link or not link.hospital_patient_id:
                outcomes.append({"sourceHospital": code, "name": HOSPITAL_NAMES[code], "status": "NOT_LINKED", "appointments": [], "attentions": []})
                continue
            base = getattr(settings, url_setting, "").rstrip("/")
            if not base:
                outcomes.append({"sourceHospital": code, "name": HOSPITAL_NAMES[code], "status": "UNAVAILABLE", "appointments": [], "attentions": []})
                continue
            try:
                if central_token:
                    if central_base:
                        try:
                            snapshot = _json_request(central_base + f"/api/central/fhir/patients/{code}/{quote(link.hospital_patient_id, safe='')}/?page_size=100",
                                central_token, timeout=settings.HOSPITAL_READ_TIMEOUT)
                        except IntegrationError:
                            snapshot = None
                        if snapshot is not None and (not isinstance(snapshot, dict) or not isinstance(snapshot.get("results"), list)):
                            snapshot = None
                        if snapshot and snapshot["results"]:
                            appointments, attentions = [], []
                            statuses = {"pending": "Pendiente", "booked": "Confirmada", "arrived": "En atención",
                                "fulfilled": "Completada", "noshow": "No asistió", "cancelled": "Cancelada"}
                            for record in snapshot["results"]:
                                if not isinstance(record, dict):
                                    raise IntegrationError("CENTRAL_CONTRACT_INVALID")
                                resource = record.get("normalized_resource") or {}
                                source = record.get("original_source_data") or {}
                                if resource.get("resourceType") == "Appointment":
                                    service_types = resource.get("serviceType") or []
                                    appointments.append({"id": record.get("source_record_id"), "start": resource.get("start"),
                                        "end": resource.get("end"), "status": statuses.get(resource.get("status"), resource.get("status", "Registrada")),
                                        "service": source.get("serviceName") or (service_types[0].get("text") if service_types and isinstance(service_types[0], dict) else "Servicio médico")})
                                elif resource.get("resourceType") == "Encounter":
                                    diagnosis = source.get("diagnosis") or ", ".join(item.get("text", "") for item in resource.get("reasonCode", []) if isinstance(item, dict))
                                    attentions.append({"id": record.get("source_record_id"), "date": source.get("attendedAt") or resource.get("period", {}).get("start"),
                                        "diagnosis": diagnosis or "Sin diagnóstico consignado",
                                        "treatment": source.get("treatment") or "Sin tratamiento consignado",
                                        "doctor": source.get("doctorName") or "Profesional de salud"})
                            outcomes.append({"sourceHospital": code, "name": HOSPITAL_NAMES[code], "status": "AVAILABLE",
                                "appointments": appointments, "attentions": attentions, "dataSource": "ESSAID central"})
                            continue
                token = broker.exchange(subject_token, subject, audience, ["patient:read"])
                # Hospital endpoints enforce the doctor's active CareGrant locally.
                agenda = _json_request(base + "/api/medico/agenda", token, timeout=settings.HOSPITAL_READ_TIMEOUT)
                attentions = _json_request(base + f"/api/pacientes/{link.hospital_patient_id}/atenciones", token, timeout=settings.HOSPITAL_READ_TIMEOUT)
                services = _json_request(base + "/api/servicios", token, timeout=settings.HOSPITAL_READ_TIMEOUT)
                doctors = _json_request(base + "/api/medicos", token, timeout=settings.HOSPITAL_READ_TIMEOUT)
                if not all(isinstance(value, list) for value in (agenda, attentions, services, doctors)):
                    raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
                service_names = {str(x.get("code")): x.get("name") for x in services if isinstance(x, dict) and x.get("code") and x.get("name")}
                doctor_names = {str(x.get("subject")): x.get("name") for x in doctors if isinstance(x, dict) and x.get("subject") and x.get("name")}
                appts = []
                for item in agenda:
                    if not isinstance(item, dict) or item.get("sourceHospital") != code or str(item.get("patientRecordId")) != link.hospital_patient_id:
                        continue
                    appts.append({"id": item.get("id"), "start": item.get("start"), "end": item.get("end"),
                        "status": item.get("status"), "service": service_names.get(str(item.get("serviceCode")), "Servicio médico")})
                visits = []
                for item in attentions:
                    if not isinstance(item, dict) or item.get("sourceHospital") != code or str(item.get("patientRecordId")) != link.hospital_patient_id:
                        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
                    visits.append({"id": item.get("recordId"), "date": item.get("attendedAt"),
                        "diagnosis": item.get("diagnosis") or "Sin diagnóstico consignado",
                        "treatment": item.get("treatment") or "Sin tratamiento consignado",
                        "doctor": doctor_names.get(str(item.get("doctorSubject")), "Profesional de salud"),
                        "appointmentId": item.get("appointmentId")})
                outcomes.append({"sourceHospital": code, "name": HOSPITAL_NAMES[code], "status": "AVAILABLE", "appointments": appts, "attentions": visits})
            except IntegrationError as error:
                outcomes.append({"sourceHospital": code, "name": HOSPITAL_NAMES[code], "status": "UNAVAILABLE", "errorCode": error.code, "appointments": [], "attentions": []})
        available = sum(item["status"] == "AVAILABLE" for item in outcomes)
        has_accessible_result = any(item["status"] in {"AVAILABLE", "NOT_LINKED"} for item in outcomes)
        status = "AVAILABLE" if available == 3 else "PARTIAL" if available else "UNAVAILABLE"
        return Response({"status": status, "hospitals": outcomes}, status=200 if has_accessible_result else 503)
