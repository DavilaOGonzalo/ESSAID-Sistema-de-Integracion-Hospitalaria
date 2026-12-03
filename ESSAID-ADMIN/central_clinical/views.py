import hashlib
import json
import re

from django.db import IntegrityError, transaction
from django.utils.dateparse import parse_datetime
from rest_framework import status
from rest_framework.authentication import SessionAuthentication
from rest_framework.response import Response
from rest_framework.views import APIView

from .authentication import KeycloakServiceAuthentication
from .fhir import InvalidFHIRResource, validate_fhir_resource
from .models import ClinicalAuditEvent, ClinicalResource, ClinicalResourceHead
from rest_framework.exceptions import APIException, ValidationError
from django.utils.dateparse import parse_date


class SourceIdentityConflict(APIException):
    status_code = 409
    default_detail = 'El registro original ya pertenece a otro paciente o sujeto.'


def current_resources(records, request):
    if request.query_params.get('includeHistory') != 'true':
        records = records.filter(pk__in=ClinicalResourceHead.objects.values('record_id'))
    resource_type=request.query_params.get('resourceType')
    if resource_type:
        records=records.filter(resource_type=resource_type)
    for key,lookup in [('desde','source_recorded_at__date__gte'),('hasta','source_recorded_at__date__lte')]:
        if request.query_params.get(key):
            value=parse_date(request.query_params[key])
            if not value:
                raise ValidationError({key:'Usa AAAA-MM-DD.'})
            records=records.filter(**{lookup:value})
    return records
from .permissions import CanReadCentralClinicalData, CanReadOwnAuditEvents, IsTrustedMobileService
from .serializers import ClinicalResourceSerializer
from .access import authorized_links, filter_authorized

HOSPITAL_CODES = {"HOSPITAL-1", "HOSPITAL-2", "HOSPITAL-3"}
IDEMPOTENCY_PATTERN = re.compile(r"^[A-Za-z0-9._:-]{8,160}$")


def _audit(request, *, operation, result, hospital="", patient="", resource_type="", resource_id=""):
    claims = request.auth if isinstance(request.auth, dict) else {}
    ClinicalAuditEvent.objects.create(
        actor_subject=str(claims.get("sub", getattr(request.user, "username", "unknown")))[:160],
        actor_client_id=str(claims.get("azp") or claims.get("client_id") or "admin-session")[:160],
        operation=operation,
        result=result,
        source_hospital=hospital[:32],
        source_patient_id=patient[:120],
        resource_type=resource_type[:40],
        resource_id=resource_id[:120],
    )


def _error(message, status_code):
    return Response({"error": message, "status": status_code}, status=status_code)


def _is_exact_trusted_replay(record, *, request, hospital, patient_id, source_id, resource_type, version, normalized):
    trusted_subjects=getattr(request,'essaid_trusted_subjects',set())
    return bool(
        record.source_user_subject in trusted_subjects
        and record.source_hospital==hospital
        and record.source_patient_id==patient_id
        and record.source_record_id==source_id
        and record.resource_type==resource_type
        and record.source_version_id==version
        and record.normalized_resource==normalized
    )


class FHIRIngestView(APIView):
    authentication_classes = [KeycloakServiceAuthentication]
    permission_classes = [IsTrustedMobileService]
    required_scope = "fhir:write"

    def post(self, request):
        envelope = request.data
        if not isinstance(envelope, dict):
            return _error("El cuerpo debe ser un objeto JSON.", status.HTTP_400_BAD_REQUEST)

        hospital = str(envelope.get("sourceHospital", "")).strip().upper()
        subject = request.auth.get("sub", "") if isinstance(request.auth, dict) else ""
        source_subject = str(envelope.get("sourceSubject", "")).strip()
        patient_id = str(envelope.get("sourcePatientId", "")).strip()
        source_id = str(envelope.get("sourceRecordId", "")).strip()
        resource = envelope.get("resource")
        idempotency_key = request.headers.get("Idempotency-Key") or envelope.get("idempotencyKey", "")
        if hospital not in HOSPITAL_CODES or not patient_id or not source_id or not source_subject or source_subject != subject:
            _audit(request, operation="fhir.ingest", result="INVALID_SOURCE", hospital=hospital, patient=patient_id)
            return _error("La fuente debe incluir hospital, sujeto autenticado, paciente y registro válidos.", status.HTTP_400_BAD_REQUEST)
        links=authorized_links(request)
        if not any(link['hospital']==hospital and link['patientId']==patient_id for link in links):
            return _error('No existe consentimiento y vinculación vigentes para este paciente y hospital.',403)
        if not isinstance(idempotency_key, str) or not IDEMPOTENCY_PATTERN.fullmatch(idempotency_key):
            _audit(request, operation="fhir.ingest", result="INVALID_KEY", hospital=hospital, patient=patient_id)
            return _error("Envía Idempotency-Key con 8 a 160 caracteres seguros.", status.HTTP_400_BAD_REQUEST)

        try:
            resource_type, normalized = validate_fhir_resource(resource)
        except InvalidFHIRResource as error:
            _audit(request, operation="fhir.ingest", result="INVALID_FHIR", hospital=hospital, patient=patient_id)
            return _error(str(error), status.HTTP_400_BAD_REQUEST)
        except RuntimeError:
            return _error("La validación FHIR no está disponible en este servidor.", status.HTTP_503_SERVICE_UNAVAILABLE)

        resource_id = normalized["id"]
        version = str(envelope.get("sourceVersionId") or normalized.get("meta", {}).get("versionId") or "")[:120]
        source_date_text = envelope.get("sourceRecordedAt")
        source_recorded_at = None
        if source_date_text is not None:
            if not isinstance(source_date_text, str) or not (source_recorded_at := parse_datetime(source_date_text)):
                return _error("sourceRecordedAt debe ser una fecha ISO-8601 válida.", status.HTTP_400_BAD_REQUEST)
        source_data = envelope.get("sourceData", {})
        if not isinstance(source_data, dict):
            return _error("sourceData debe ser un objeto JSON.", status.HTTP_400_BAD_REQUEST)
        fingerprint = {
            "sourceHospital": hospital,
            "sourceSubject": source_subject,
            "sourcePatientId": patient_id,
            "sourceRecordId": source_id,
            "sourceVersionId": version,
            "resource": normalized,
        }
        payload_hash = hashlib.sha256(json.dumps(fingerprint, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()).hexdigest()

        existing_key = ClinicalResource.objects.filter(idempotency_key=idempotency_key).first()
        if existing_key:
            if existing_key.payload_sha256 != payload_hash:
                if _is_exact_trusted_replay(existing_key,request=request,hospital=hospital,patient_id=patient_id,
                    source_id=source_id,resource_type=resource_type,version=version,normalized=normalized):
                    _audit(request, operation="fhir.ingest", result="REBOUND_DUPLICATE", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
                    return Response({"duplicate": True, "record": ClinicalResourceSerializer(existing_key).data}, status=status.HTTP_200_OK)
                _audit(request, operation="fhir.ingest", result="IDEMPOTENCY_CONFLICT", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
                return _error("La clave de idempotencia ya se usó para otro contenido.", status.HTTP_409_CONFLICT)
            _audit(request, operation="fhir.ingest", result="DUPLICATE", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
            return Response({"duplicate": True, "record": ClinicalResourceSerializer(existing_key).data}, status=status.HTTP_200_OK)

        source_match = ClinicalResource.objects.filter(
            source_hospital=hospital,
            resource_type=resource_type,
            source_record_id=source_id,
            source_version_id=version,
        ).first()
        if source_match:
            if source_match.source_user_subject != source_subject:
                if _is_exact_trusted_replay(source_match,request=request,hospital=hospital,patient_id=patient_id,
                    source_id=source_id,resource_type=resource_type,version=version,normalized=normalized):
                    _audit(request, operation="fhir.ingest", result="REBOUND_DUPLICATE", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
                    return Response({"duplicate": True, "record": ClinicalResourceSerializer(source_match).data}, status=status.HTTP_200_OK)
                _audit(request, operation="fhir.ingest", result="SOURCE_SUBJECT_CONFLICT", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
                return _error("El identificador de origen ya está vinculado a otra identidad.", status.HTTP_409_CONFLICT)
            if source_match.payload_sha256 != payload_hash:
                _audit(request, operation="fhir.ingest", result="SOURCE_VERSION_CONFLICT", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
                return _error("La versión de origen ya existe con otro contenido; no se sobrescribió.", status.HTTP_409_CONFLICT)
            _audit(request, operation="fhir.ingest", result="DUPLICATE", hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
            return Response({"duplicate": True, "record": ClinicalResourceSerializer(source_match).data}, status=status.HTTP_200_OK)

        try:
            with transaction.atomic():
                record = ClinicalResource.objects.create(
                    source_hospital=hospital,
                    source_user_subject=source_subject,
                    source_patient_id=patient_id,
                    source_record_id=source_id,
                    resource_type=resource_type,
                    resource_id=resource_id,
                    source_version_id=version,
                    idempotency_key=idempotency_key,
                    source_recorded_at=source_recorded_at,
                    normalized_resource=normalized,
                    original_source_data=source_data,
                    payload_sha256=payload_hash,
                )
                head, _ = ClinicalResourceHead.objects.get_or_create(source_hospital=hospital,
                    resource_type=resource_type, source_record_id=source_id, defaults={'record':record})
                head = ClinicalResourceHead.objects.select_for_update().select_related('record').get(pk=head.pk)
                previous = head.record
                if previous.source_user_subject != source_subject or previous.source_patient_id != patient_id:
                    trusted_subjects = getattr(request, 'essaid_trusted_subjects', {source_subject})
                    same_verified_patient = (
                        previous.source_hospital == hospital
                        and previous.source_patient_id == patient_id
                        and previous.source_user_subject in trusted_subjects
                    )
                    if not same_verified_patient:
                        _audit(request, operation="fhir.ingest", result="SOURCE_SUBJECT_CONFLICT", hospital=hospital,
                               patient=patient_id, resource_type=resource_type, resource_id=source_id)
                        raise SourceIdentityConflict()
                # Preserve old revisions without letting an older source timestamp replace a newer head.
                if not (source_recorded_at and previous.source_recorded_at and source_recorded_at < previous.source_recorded_at):
                    head.record=record
                    head.save(update_fields=['record','synchronized_at'])
                result = "REBOUND_REVISION" if previous.source_user_subject != source_subject else "STORED"
                _audit(request, operation="fhir.ingest", result=result, hospital=hospital, patient=patient_id, resource_type=resource_type, resource_id=source_id)
        except IntegrityError:
            duplicate = ClinicalResource.objects.filter(
                source_hospital=hospital, resource_type=resource_type,
                source_record_id=source_id, source_version_id=version,
            ).first()
            if duplicate and duplicate.payload_sha256 == payload_hash:
                return Response({"duplicate": True, "record": ClinicalResourceSerializer(duplicate).data}, status=status.HTTP_200_OK)
            return _error("El recurso ya fue recibido con otra clave o versión.", status.HTTP_409_CONFLICT)
        return Response({"duplicate": False, "record": ClinicalResourceSerializer(record).data}, status=status.HTTP_201_CREATED)


class ClinicalResourceListView(APIView):
    authentication_classes = [KeycloakServiceAuthentication, SessionAuthentication]
    permission_classes = [CanReadCentralClinicalData]

    def get(self, request, source_hospital, source_patient_id):
        hospital = source_hospital.upper()
        if hospital not in HOSPITAL_CODES:
            return _error("Hospital de origen desconocido.", status.HTTP_404_NOT_FOUND)
        records = filter_authorized(current_resources(ClinicalResource.objects.filter(source_hospital=hospital, source_patient_id=source_patient_id), request), request)
        claims = request.auth if isinstance(request.auth, dict) else {}
        if claims.get("sub"):
            # Patient tokens are confined to their own source subject. A clinician
            # may read another subject only when the live access backchannel has
            # returned this patient's active grant and hospital consent.
            roles = claims.get("roles", [])
            realm = claims.get("realm_access", {})
            if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
                roles = list(roles) + realm["roles"] if isinstance(roles, list) else realm["roles"]
            if "MEDICO" not in {str(role).upper() for role in roles if isinstance(role, str)}:
                records = records.filter(source_user_subject__in=getattr(request,'essaid_trusted_subjects',{claims["sub"]}))
        elif not request.user.has_perm("central_clinical.view_clinicalresource"):
            return _error("Recurso clínico no encontrado.", status.HTTP_404_NOT_FOUND)
        resource_type = request.query_params.get("resourceType")
        if resource_type:
            records = records.filter(resource_type=resource_type)
        try:
            page = max(int(request.query_params.get("page", "1")), 1)
            page_size = min(max(int(request.query_params.get("page_size", "20")), 1), 100)
        except (TypeError, ValueError):
            return _error("page y page_size deben ser números enteros.", status.HTTP_400_BAD_REQUEST)
        start = (page - 1) * page_size
        _audit(request, operation="fhir.patient.read", result="ALLOW", hospital=hospital, patient=source_patient_id)
        return Response({"count": records.count(), "page": page, "pageSize": page_size, "results": ClinicalResourceSerializer(records[start:start + page_size], many=True).data})


class ClinicalResourceDetailView(APIView):
    authentication_classes = [KeycloakServiceAuthentication, SessionAuthentication]
    permission_classes = [CanReadCentralClinicalData]

    def get(self, request, pk):
        record = filter_authorized(ClinicalResource.objects.filter(pk=pk),request).first()
        if not record:
            return _error("Recurso central no encontrado.", status.HTTP_404_NOT_FOUND)
        claims = request.auth if isinstance(request.auth, dict) else {}
        if claims.get("sub") and record.source_user_subject not in getattr(request,'essaid_trusted_subjects',{claims["sub"]}):
            return _error("Recurso central no encontrado.", status.HTTP_404_NOT_FOUND)
        if not claims.get("sub") and not request.user.has_perm("central_clinical.view_clinicalresource"):
            return _error("Recurso central no encontrado.", status.HTTP_404_NOT_FOUND)
        _audit(request, operation="fhir.resource.read", result="ALLOW", hospital=record.source_hospital, patient=record.source_patient_id, resource_type=record.resource_type, resource_id=record.source_record_id)
        return Response(ClinicalResourceSerializer(record).data)


class MyClinicalResourceListView(APIView):
    authentication_classes = [KeycloakServiceAuthentication, SessionAuthentication]
    permission_classes = [CanReadCentralClinicalData]

    def get(self, request):
        claims = request.auth if isinstance(request.auth, dict) else {}
        subject = claims.get("sub")
        if not subject:
            return _error("La lectura propia requiere una identidad de servicio autenticada.", status.HTTP_403_FORBIDDEN)
        records = filter_authorized(current_resources(ClinicalResource.objects.all(), request),request)
        trusted_subjects=getattr(request,'essaid_trusted_subjects',{subject})
        records=records.filter(source_user_subject__in=trusted_subjects)
        hospital = request.query_params.get("hospital", "").upper()
        if hospital:
            if hospital not in HOSPITAL_CODES:
                return _error("Hospital de origen desconocido.", status.HTTP_404_NOT_FOUND)
            records = records.filter(source_hospital=hospital)
        try:
            page = max(int(request.query_params.get("page", "1")), 1)
            page_size = min(max(int(request.query_params.get("page_size", "20")), 1), 100)
        except (TypeError, ValueError):
            return _error("page y page_size deben ser números enteros.", status.HTTP_400_BAD_REQUEST)
        start = (page - 1) * page_size
        _audit(request, operation="fhir.my.read", result="ALLOW", hospital=hospital)
        return Response({"count": records.count(), "page": page, "pageSize": page_size, "results": ClinicalResourceSerializer(records[start:start + page_size], many=True).data})


class MyAuditEventsView(APIView):
    authentication_classes = [KeycloakServiceAuthentication]
    permission_classes = [CanReadOwnAuditEvents]

    def get(self, request):
        subject = request.auth["sub"]
        try:
            limit = min(max(int(request.query_params.get("limit", "100")), 1), 200)
        except (TypeError, ValueError):
            return _error("limit debe ser un número entero.", status.HTTP_400_BAD_REQUEST)
        events = ClinicalAuditEvent.objects.filter(actor_subject=subject).order_by("-occurred_at", "-pk")[:limit]
        # Exclude patient, resource and actor identifiers from this user-facing projection.
        return Response({"results": [{
            "id": event.pk,
            "operation": event.operation,
            "result": event.result,
            "hospital": event.source_hospital,
            "resourceType": event.resource_type,
            "occurredAt": event.occurred_at,
        } for event in events]})
