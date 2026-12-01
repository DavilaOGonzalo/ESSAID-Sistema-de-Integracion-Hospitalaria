from datetime import date

from rest_framework import status
from rest_framework.authentication import SessionAuthentication
from rest_framework.response import Response
from rest_framework.views import APIView

from .authentication import KeycloakServiceAuthentication
from .models import ClinicalAuditEvent, ClinicalResource, HospitalCatalogRecord
from .permissions import CanReadAppointmentOperations

HOSPITAL_CODES = ("HOSPITAL-1", "HOSPITAL-2", "HOSPITAL-3")
STATUS_LABELS = {
    "pending": "RESERVADA_TEMPORALMENTE",
    "booked": "CONFIRMADA",
    "arrived":"EN_ATENCION",
    "cancelled": "CANCELADA",
    "fulfilled": "COMPLETADA",
    "noshow": "AUSENTE",
    "entered-in-error": "ANULADA",
}


class AppointmentOperationsView(APIView):
    """Read-only projection of synced hospital appointments; not a second agenda."""

    authentication_classes = (KeycloakServiceAuthentication, SessionAuthentication)
    permission_classes = (CanReadAppointmentOperations,)

    def get(self, request):
        hospital_filter = request.query_params.get("hospital", "").upper()
        if hospital_filter and hospital_filter not in HOSPITAL_CODES:
            return Response({"error": "Hospital no reconocido."}, status=status.HTTP_400_BAD_REQUEST)
        try:
            from_date = date.fromisoformat(request.query_params["dateFrom"]) if request.query_params.get("dateFrom") else None
            to_date = date.fromisoformat(request.query_params["dateTo"]) if request.query_params.get("dateTo") else None
        except ValueError:
            return Response({"error": "Las fechas deben usar YYYY-MM-DD."}, status=status.HTTP_400_BAD_REQUEST)
        if from_date and to_date and from_date > to_date:
            return Response({"error": "dateFrom no puede ser posterior a dateTo."}, status=status.HTTP_400_BAD_REQUEST)
        status_filter = request.query_params.get("status", "").upper()
        valid_statuses = set(STATUS_LABELS.values())
        if status_filter and status_filter not in valid_statuses:
            return Response({"error": "Estado operativo no válido."}, status=status.HTTP_400_BAD_REQUEST)

        query = ClinicalResource.objects.filter(resource_type="Appointment")
        if hospital_filter:
            query = query.filter(source_hospital=hospital_filter)
        latest = {}
        for record in query.order_by("-received_at", "-pk"):
            latest.setdefault((record.source_hospital, record.source_record_id), record)

        catalog = HospitalCatalogRecord.objects.filter(kind__in=("doctor", "service"))
        if hospital_filter:
            catalog = catalog.filter(source_hospital=hospital_filter)
        directory = {(row.source_hospital, row.kind, row.source_id): row for row in catalog}

        appointments = []
        hospitals = {code: {"sourceHospital": code, "status": "NO_SYNC", "lastSyncedAt": None, "appointmentCount": 0} for code in HOSPITAL_CODES}
        for (hospital, source_id), record in latest.items():
            normalized = record.normalized_resource if isinstance(record.normalized_resource, dict) else {}
            source = record.original_source_data if isinstance(record.original_source_data, dict) else {}
            start = str(normalized.get("start") or source.get("start") or "")
            local_date = start[:10]
            if from_date and (not local_date or local_date < from_date.isoformat()):
                continue
            if to_date and (not local_date or local_date > to_date.isoformat()):
                continue
            raw_state = str(normalized.get("status", "")).lower()
            state = STATUS_LABELS.get(raw_state, "ESTADO_DESCONOCIDO")
            if status_filter and state != status_filter:
                continue
            received_at = record.received_at.isoformat()
            hospital_state = hospitals[hospital]
            hospital_state["status"] = "SNAPSHOT_AVAILABLE"
            hospital_state["appointmentCount"] += 1
            if not hospital_state["lastSyncedAt"] or received_at > hospital_state["lastSyncedAt"]:
                hospital_state["lastSyncedAt"] = received_at
            service_types = normalized.get("serviceType") or []
            service_code = service_types[0].get("text", "") if service_types and isinstance(service_types[0], dict) else ""
            service_code = str(source.get("serviceCode") or service_code)
            doctor_subject = str(source.get("doctorSubject") or "")
            doctor = directory.get((hospital, "doctor", doctor_subject))
            service = directory.get((hospital, "service", service_code))
            service_data = service.source_data if service and isinstance(service.source_data, dict) else {}
            appointments.append({
                "id": f"{hospital}:{source_id}",
                "sourceHospital": hospital,
                "sourceRecordId": source_id,
                "patientReference": f"{hospital}:{record.source_patient_id}",
                "doctorName": doctor.name if doctor else "",
                "specialty": str(service_data.get("specialty") or ""),
                "serviceCode": service_code,
                "start": start,
                "end": str(normalized.get("end") or source.get("end") or ""),
                "status": state,
                "paymentMode": str(source.get("paymentMode", "")),
                "price": source.get("price"),
                "currency": str(source.get("currency", "PEN")),
                "lastSyncedAt": received_at,
            })
        appointments.sort(key=lambda item: (item["start"], item["sourceHospital"], item["sourceRecordId"]))
        if not hospital_filter:
            for hospital in hospitals.values():
                if hospital["appointmentCount"]:
                    continue
                if ClinicalResource.objects.filter(resource_type="Appointment", source_hospital=hospital["sourceHospital"]).exists():
                    hospital["status"] = "SNAPSHOT_FILTERED"
        claims = request.auth if isinstance(request.auth, dict) else {}
        ClinicalAuditEvent.objects.create(
            actor_subject=str(claims.get("sub", getattr(request.user, "username", "admin-session")))[:160],
            actor_client_id=str(claims.get("azp") or claims.get("client_id") or "admin-session")[:160],
            operation="appointment.operations.read",
            result="ALLOW",
        )
        return Response({
            "consistency": "CENTRAL_SNAPSHOT_READ_ONLY",
            "sourceOfTruth": "HOSPITAL_APIS",
            "clinicalDetailsIncluded": False,
            "hospitals": list(hospitals.values()),
            "appointments": appointments,
            "total": len(appointments),
        })
