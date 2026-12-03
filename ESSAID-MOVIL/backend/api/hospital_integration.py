import base64
import hashlib
import html
import json
import logging
import socket
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import date, datetime
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

import jwt
from django.conf import settings
from django.utils import timezone
from fhir.resources.R4B.documentreference import DocumentReference
from fhir.resources.R4B.appointment import Appointment
from fhir.resources.R4B.consent import Consent
from fhir.resources.R4B.encounter import Encounter
from fhir.resources.R4B.patient import Patient
from fhir.resources.R4B.observation import Observation
from fhir.resources.R4B.servicerequest import ServiceRequest
from pydantic import ValidationError

logger = logging.getLogger(__name__)


HOSPITALS = (
    ("HOSPITAL-1", "HOSPITAL_1_API_URL", "hospital-1-api"),
    ("HOSPITAL-2", "HOSPITAL_2_API_URL", "hospital-2-api"),
    ("HOSPITAL-3", "HOSPITAL_3_API_URL", "hospital-3-api"),
)
HOSPITAL_NAMES = {
    "HOSPITAL-1": "Hospital Nacional Arzobispo Loayza",
    "HOSPITAL-2": "Hospital Nacional Cayetano Heredia",
    "HOSPITAL-3": "Hospital Nacional Dos de Mayo",
}


def _roles(claims):
    roles = claims.get("roles", [])
    result = {str(role).upper() for role in roles} if isinstance(roles, list) else set()
    realm = claims.get("realm_access", {})
    if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
        result.update(str(role).upper() for role in realm["roles"])
    return result


def _require_clinical_user(claims):
    if not _roles(claims).intersection({"PACIENTE", "MEDICO"}):
        raise IntegrationError("CLINICAL_ROLE_REQUIRED", 403)


def _hospital_config(code):
    return next((item for item in HOSPITALS if item[0] == code), None)


def _current_catalog_item(item):
    if not isinstance(item, dict):
        return False
    label = ' '.join(str(item.get(key, '')) for key in ('name', 'description', 'code', 'license')).casefold()
    return not any(marker in label for marker in ('ficticio', 'demo', 'ejemplo'))


def _valid_doctor_assignment(item, hospital):
    """Only expose doctors assigned to a published, active service at this hospital."""
    return (isinstance(item, dict)
            and item.get('sourceHospital') == hospital
            and item.get('active', True) is True
            and _current_catalog_item(item)
            and all(item.get(key) for key in ('subject', 'name', 'serviceCode')))


def _bookable_services(items, hospital):
    if not isinstance(items, list) or any(not isinstance(item, dict) or item.get('sourceHospital') != hospital for item in items):
        raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
    return [item for item in items if item.get('active') is True and _current_catalog_item(item)]


def fetch_hospital_directory(subject_token, claims):
    """Return only configured hospital identifiers and live REST availability."""
    _require_clinical_user(claims)
    outcomes = []
    broker = KeycloakTokenBroker()
    for code, url_setting, audience in HOSPITALS:
        base = getattr(settings, url_setting, "").rstrip("/")
        outcome = {"id": code, "name": HOSPITAL_NAMES[code], "status": "UNCONFIGURED", "servicesCount": 0}
        if base:
            try:
                token = broker.exchange(subject_token, str(claims["sub"]), audience, ["patient:read"])
                services = _json_request(f"{base}/api/servicios", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
                outcome.update(status="AVAILABLE", servicesCount=len(_bookable_services(services, code)))
            except IntegrationError as error:
                outcome["status"] = "UNAVAILABLE"
                outcome["errorCode"] = error.code
        outcomes.append(outcome)
    return {"hospitals": outcomes}


def fetch_hospital_services(subject_token, claims, hospital_code):
    _require_clinical_user(claims)
    selected = _hospital_config(hospital_code)
    if not selected:
        raise IntegrationError("UNKNOWN_HOSPITAL", 404)
    code, url_setting, audience = selected
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        raise IntegrationError("HOSPITAL_URL_NOT_CONFIGURED")
    broker = KeycloakTokenBroker()
    token = broker.exchange(subject_token, str(claims["sub"]), audience, ["patient:read"])
    services = _json_request(f"{base}/api/servicios", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
    services = _bookable_services(services, code)
    assignments = _json_request(f"{base}/api/medicos", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
    if not isinstance(assignments, list) or any(not isinstance(item, dict) for item in assignments):
        raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
    doctors_by_service = {}
    service_codes = {item['code'] for item in services}
    for item in assignments:
        if not _valid_doctor_assignment(item, code) or item['serviceCode'] not in service_codes:
            continue
        doctors_by_service.setdefault(item.get('serviceCode'), {})[item['subject']] = {
            'subject': item['subject'], 'name': item['name'], 'specialty': item.get('specialty') or '',
        }
    return {"sourceHospital": code, "services": [
        {**service, 'doctors': sorted(doctors_by_service.get(service['code'], {}).values(), key=lambda doctor: doctor['name'])}
        for service in services
    ]}


class IntegrationError(Exception):
    def __init__(self, code, http_status=None, detail=None):
        self.code = code
        self.http_status = http_status
        self.detail = detail
        super().__init__(code)


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _json_request(url, token, *, method="GET", body=None, timeout):
    headers = {"Accept": "application/json", "Authorization": f"Bearer {token}"}
    # Internal service-to-service requests still reach Django behind Caddy's
    # HTTPS-only security middleware. Mark this trusted Docker-network hop as
    # HTTPS so Django does not redirect it to an unreachable TLS port.
    central_base = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
    if central_base and url.startswith(f"{central_base}/"):
        headers["X-Forwarded-Proto"] = "https"
    payload = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        payload = json.dumps(body, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    request = Request(url, data=payload, headers=headers, method=method)
    try:
        with build_opener(_NoRedirect).open(request, timeout=timeout) as response:
            raw = response.read(2_000_001)
    except HTTPError as error:
        try:
            response=json.loads(error.read(8192).decode('utf-8'))
            detail=response.get('message') or response.get('detail') or ''
            if not isinstance(detail,str) or len(detail)>300:detail=''
        except (ValueError,UnicodeError,AttributeError):detail=''
        if error.code==404 and detail=='Paciente no registrado':
            raise IntegrationError('PATIENT_NOT_REGISTERED',409) from error
        if error.code==404 and detail=='Horario no encontrado':
            raise IntegrationError('SCHEDULE_NOT_FOUND',409) from error
        raise IntegrationError("UPSTREAM_HTTP_ERROR", error.code, detail or None) from error
    except (TimeoutError, socket.timeout) as error:
        raise IntegrationError("UPSTREAM_TIMEOUT") from error
    except (URLError, OSError) as error:
        if isinstance(getattr(error, "reason", None), (TimeoutError, socket.timeout)):
            raise IntegrationError("UPSTREAM_TIMEOUT") from error
        raise IntegrationError("UPSTREAM_UNAVAILABLE") from error
    if len(raw) > 2_000_000:
        raise IntegrationError("UPSTREAM_RESPONSE_TOO_LARGE")
    try:
        return json.loads(raw.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as error:
        raise IntegrationError("UPSTREAM_INVALID_JSON") from error


class KeycloakTokenBroker:
    """Exchange a verified user token for an audience-specific delegated token."""

    def __init__(self):
        self.issuer = getattr(settings, "KEYCLOAK_ISSUER_URI", "").rstrip("/")
        self.jwks_url = getattr(settings, "KEYCLOAK_JWK_SET_URI", "")
        self.client_id = getattr(settings, "ESSAID_MOBILE_CLIENT_ID", "")
        self.client_secret = getattr(settings, "ESSAID_MOBILE_CLIENT_SECRET", "")
        self.timeout = getattr(settings, "HOSPITAL_CONNECT_TIMEOUT", 2)

    def exchange(self, subject_token, subject, audience, scopes):
        from .federation_bridge import exchange_subject_token
        subject_token = exchange_subject_token(subject_token, subject)
        if not all((self.issuer, self.jwks_url, self.client_id, self.client_secret)):
            raise IntegrationError("KEYCLOAK_DELEGATION_NOT_CONFIGURED")
        endpoint = f"{self.issuer}/protocol/openid-connect/token"
        fields = {
            "grant_type": "urn:ietf:params:oauth:grant-type:token-exchange",
            "subject_token_type": "urn:ietf:params:oauth:token-type:access_token",
            "subject_token": subject_token,
            "requested_token_type": "urn:ietf:params:oauth:token-type:access_token",
            "audience": audience,
            "scope": " ".join(scopes),
            "client_id": self.client_id,
            "client_secret": self.client_secret,
        }
        request = Request(
            endpoint,
            data=urlencode(fields).encode("ascii"),
            headers={"Accept": "application/json", "Content-Type": "application/x-www-form-urlencoded"},
            method="POST",
        )
        try:
            with build_opener(_NoRedirect).open(request, timeout=self.timeout) as response:
                payload = json.loads(response.read(128_001).decode("utf-8"))
        except HTTPError as error:
            raise IntegrationError("KEYCLOAK_EXCHANGE_REJECTED", error.code) from error
        except (TimeoutError, socket.timeout) as error:
            raise IntegrationError("KEYCLOAK_TIMEOUT") from error
        except (URLError, OSError, UnicodeDecodeError, json.JSONDecodeError) as error:
            raise IntegrationError("KEYCLOAK_UNAVAILABLE") from error

        token = payload.get("access_token") if isinstance(payload, dict) else None
        if not token:
            raise IntegrationError("KEYCLOAK_INVALID_RESPONSE")
        try:
            key = jwt.PyJWKClient(self.jwks_url, cache_keys=True, lifespan=300).get_signing_key_from_jwt(token)
            claims = jwt.decode(
                token,
                key.key,
                algorithms=["RS256"],
                issuer=self.issuer,
                audience=audience,
                options={"require": ["exp", "iss", "sub", "aud"]},
            )
        except (jwt.PyJWTError, ValueError) as error:
            raise IntegrationError("KEYCLOAK_INVALID_DELEGATED_TOKEN") from error
        if claims.get("sub") != subject:
            raise IntegrationError("KEYCLOAK_SUBJECT_MISMATCH")
        client = claims.get("azp") or claims.get("client_id")
        if client != self.client_id:
            raise IntegrationError("KEYCLOAK_CLIENT_MISMATCH")
        granted = set(str(claims.get("scope", "")).split())
        if not set(scopes).issubset(granted):
            raise IntegrationError("KEYCLOAK_SCOPE_MISSING")
        return token


def _fhir_model(model, data):
    try:
        return model.model_validate(data).model_dump(mode="json", exclude_none=True)
    except ValidationError as error:
        raise IntegrationError("FHIR_VALIDATION_FAILED") from error


def _safe_resource_id(prefix, value):
    raw = str(value or "")
    normalized = "".join(character if character.isalnum() or character in "-._" else "-" for character in raw)
    normalized = normalized.strip("-.")[:48] or "unknown"
    return f"{prefix}-{normalized}"[:64]


def _fhir_datetime(value):
    if value is None or not str(value).strip():
        return None
    raw = str(value).strip()
    parsed = datetime.fromisoformat(raw.replace("Z", "+00:00"))
    if timezone.is_naive(parsed):
        parsed = timezone.make_aware(parsed, timezone.get_default_timezone())
    return parsed.isoformat()


def normalize_patient(hospital, dto):
    source_id = dto.get("recordId")
    resource_id = _safe_resource_id("p", f"{hospital[-1]}-{source_id}")
    data = {
        "resourceType": "Patient",
        "id": resource_id,
        "name": [{"family": str(dto.get("lastName", "")), "given": [str(dto.get("firstName", ""))]}],
    }
    if dto.get("document"):
        data["identifier"] = [{"use": "official", "value": str(dto["document"])}]
    if dto.get("birthDate"):
        data["birthDate"] = str(dto["birthDate"])
    if dto.get("phone"):
        data["telecom"] = [{"system": "phone", "value": str(dto["phone"])}]
    if dto.get("address"):
        data["address"] = [{"text": str(dto["address"])}]
    return _fhir_model(Patient, data), resource_id


def normalize_history(hospital, patient_fhir_id, dto):
    description = str(dto.get("description", "")).strip()
    if not description:
        return None
    resource_id = _safe_resource_id("history", f"{hospital[-1]}-{dto.get('recordId')}")
    data = {
        "resourceType": "DocumentReference",
        "id": resource_id,
        "status": "current",
        "subject": {"reference": f"Patient/{patient_fhir_id}"},
        "content": [{"attachment": {
            "contentType": "text/plain; charset=utf-8",
            "data": base64.b64encode(description.encode("utf-8")).decode("ascii"),
        }}],
    }
    if dto.get("recordedAt"):
        data["date"] = _fhir_datetime(dto["recordedAt"])
    return _fhir_model(DocumentReference, data)


def normalize_source_observation(hospital, patient_fhir_id, dto):
    blood_group = str(dto.get("bloodGroup", "")).strip()
    if not blood_group:
        return None
    data = {
        "resourceType": "Observation",
        "id": _safe_resource_id("blood-group", f"{hospital[-1]}-{dto.get('recordId')}"),
        "status": "unknown",
        "code": {"text": "Grupo sanguíneo informado por el hospital"},
        "subject": {"reference": f"Patient/{patient_fhir_id}"},
        "valueCodeableConcept": {"text": blood_group},
    }
    return _fhir_model(Observation, data)


def normalize_visit(hospital, patient_fhir_id, dto):
    resource_id = _safe_resource_id("encounter", f"{hospital[-1]}-{dto.get('recordId')}")
    diagnosis = str(dto.get("diagnosis", "")).strip()
    treatment = str(dto.get("treatment", "")).strip()
    narrative = " ".join(part for part in (diagnosis, treatment) if part)
    data = {
        "resourceType": "Encounter",
        "id": resource_id,
        "status": "finished",
        "class": {
            "system": "http://terminology.hl7.org/CodeSystem/v3-ActCode",
            "code": "AMB",
            "display": "ambulatory",
        },
        "subject": {"reference": f"Patient/{patient_fhir_id}"},
    }
    if diagnosis:
        data["reasonCode"] = [{"text": diagnosis}]
    if narrative:
        data["text"] = {
            "status": "generated",
            "div": f'<div xmlns="http://www.w3.org/1999/xhtml"><p>{html.escape(narrative)}</p></div>',
        }
    attended_at = dto.get("attendedAt")
    if attended_at:
        data["period"] = {"start": _fhir_datetime(attended_at)}
    if dto.get("doctorName"):
        data["participant"] = [{"individual": {"display": str(dto["doctorName"])}}]
    return _fhir_model(Encounter, data)


def normalize_appointment(hospital, patient_fhir_id, dto):
    state = str(dto.get("status", "")).upper()
    status = {"RESERVADA_TEMPORALMENTE": "pending", "CONFIRMADA": "booked", "EN_ATENCION":"arrived", "COMPLETADA":"fulfilled", "NO_ASISTIO":"noshow", "CANCELADA": "cancelled", "EXPIRADA": "cancelled"}.get(state)
    if not status:
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    data = {
        "resourceType": "Appointment",
        "id": _safe_resource_id("appointment", f"{hospital[-1]}-{dto.get('id')}"),
        "status": status,
        "serviceType": [{"text": str(dto.get("serviceName") or "Servicio médico")}],
        "start": _fhir_datetime(dto.get("start")),
        "end": _fhir_datetime(dto.get("end")),
        "participant": [{"actor": {"reference": f"Patient/{patient_fhir_id}"}, "status": "accepted"}],
    }
    if dto.get("doctorName"):
        data["participant"].append({"actor": {"display": str(dto["doctorName"])}, "status": "accepted"})
    return _fhir_model(Appointment, data)


def normalize_authorization(hospital, patient_fhir_id, dto):
    state = str(dto.get("status", "")).upper()
    status = "active" if state == "VIGENTE" else "inactive" if state in {"REVOCADA", "VENCIDA", "UTILIZADA"} else None
    if not status:
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    data = {
        "resourceType": "Consent",
        "id": _safe_resource_id("consent", f"{hospital[-1]}-{dto.get('id')}"),
        "status": status,
        "scope": {"coding": [{"system": "http://terminology.hl7.org/CodeSystem/consentscope", "code": "treatment"}]},
        "category": [{"text": "Autorización clínica emitida por el hospital"}],
        "patient": {"reference": f"Patient/{patient_fhir_id}"},
        "dateTime": _fhir_datetime(dto.get("issuedAt")),
        "identifier": [{"value": str(dto.get("operationRef", dto.get("id", "")))}],
    }
    period = {}
    issued_at = _fhir_datetime(dto.get("issuedAt"))
    valid_until = dto.get("validUntil")
    if issued_at:
        period["start"] = issued_at
    if valid_until:
        period["end"] = f"{valid_until}T23:59:59Z"
    provision = {
        "type": "permit",
        "code": [{"text": f"Servicio autorizado: {dto.get('serviceCode', '')}; alcance: {dto.get('scope', '')}"}],
    }
    doctor = str(dto.get("doctorSubject", "")).strip()
    if doctor:
        provision["actor"] = [{"role": {"text": "Médico emisor"}, "reference": {"reference": f"Practitioner/{_safe_resource_id('doctor', doctor)}"}}]
    if period:
        provision["period"] = period
    data["provision"] = provision
    return _fhir_model(Consent, data)


def normalize_medical_order(hospital, patient_fhir_id, dto):
    state=dto.get('status')
    statuses={'VIGENTE':'active','REVOCADA':'revoked','VENCIDA':'revoked','UTILIZADA':'on-hold'}
    if state not in statuses:raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
    data={'resourceType':'ServiceRequest','id':_safe_resource_id('order',f"{hospital[-1]}-{dto['id']}"),
        'status':statuses[state],'intent':'order','subject':{'reference':'Patient/'+patient_fhir_id},
        'code':{'text':str(dto['serviceCode'])},'authoredOn':_fhir_datetime(dto['issuedAt']),
        'identifier':[{'system':f'urn:essaid:{hospital}:authorization','value':str(dto['operationRef'])},
                      {'system':f'urn:essaid:{hospital}:authorization-id','value':str(dto['id'])}],
        'extension':[{'url':'urn:essaid:authorization-state','valueString':state},
                     {'url':'urn:essaid:authorization-version','valueString':str(dto.get('version',''))},
                     {'url':'urn:essaid:allowed-uses','valueInteger':dto['allowedUses']},
                     {'url':'urn:essaid:used-uses','valueInteger':dto['usedUses']}]}
    if dto.get('doctorSubject'):
        data['requester']={'identifier':{'system':f'urn:essaid:{hospital}:professional-subject','value':dto['doctorSubject']}}
    if dto.get('justification'):data['reasonCode']=[{'text':dto['justification']}]
    if dto.get('validUntil'):data['occurrencePeriod']={'end':_fhir_datetime(dto['validUntil']+'T23:59:59')}
    return _fhir_model(ServiceRequest,data)


def _version(resource):
    canonical = json.dumps(resource, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _ingest(token, hospital, subject, patient_id, source_id, resource, source_data, recorded_at=None):
    version = _version(resource)
    key = f"{hospital.lower()}:{resource['resourceType']}:{source_id}:{version[:32]}"
    envelope = {
        "idempotencyKey": key,
        "sourceHospital": hospital,
        "sourceSubject": subject,
        "sourcePatientId": str(patient_id),
        "sourceRecordId": str(source_id),
        "sourceVersionId": version,
        "resource": resource,
        "sourceData": source_data,
    }
    if recorded_at:
        envelope["sourceRecordedAt"] = _fhir_datetime(recorded_at)
    base = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
    return _json_request(
        f"{base}/api/central/fhir/resources/",
        token,
        method="POST",
        body=envelope,
        timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
    )


def _read_stored(token, hospital):
    base = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
    all_records = []
    page = 1
    while page <= 100:
        result = _json_request(
            f"{base}/api/central/fhir/me/?hospital={hospital}&page={page}&page_size=100",
            token,
            timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
        )
        if not isinstance(result, dict) or not isinstance(result.get("results"), list):
            raise IntegrationError("CENTRAL_CONTRACT_INVALID")
        all_records.extend(result["results"])
        if len(all_records) >= result.get("count", 0) or not result["results"]:
            return {"count": result.get("count", len(all_records)), "results": all_records}
        page += 1
    raise IntegrationError("CENTRAL_RESULT_LIMIT_EXCEEDED")


def _hospital_records(code, url_setting, audience, subject_token, subject, broker, central_token):
    from usuarios.models import PatientHospitalLink
    link = PatientHospitalLink.objects.filter(hospital=code, federated_subject=subject,
        status='VERIFIED', revoked_at__isnull=True, consent_at__isnull=False).first()
    if not link:
        return {'sourceHospital':code,'status':'NOT_LINKED','records':[]}
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        return {"sourceHospital": code, "status": "UNAVAILABLE", "errorCode": "HOSPITAL_URL_NOT_CONFIGURED", "records": []}
    stage = "token_exchange"
    try:
        token = broker.exchange(subject_token, subject, audience, ["patient:read"])
        stage = "patient_read"
        patient = _json_request(f"{base}/api/pacientes/me", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        if not isinstance(patient, dict) or patient.get("sourceHospital") != code or patient.get("recordId") is None:
            raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
        patient_id = str(patient["recordId"])
        if patient_id != link.hospital_patient_id:
            return {'sourceHospital':code,'status':'DENIED','records':[]}
        stage = "clinical_reads"
        history = _json_request(f"{base}/api/pacientes/{patient_id}/antecedentes", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        visits = _json_request(f"{base}/api/pacientes/{patient_id}/atenciones", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        authorizations = _json_request(f"{base}/api/pacientes/{patient_id}/autorizaciones", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        appointments = _json_request(f"{base}/api/pacientes/me/citas", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        entries = _json_request(f'{base}/api/pacientes/{patient_id}/registros-clinicos', token, timeout=getattr(settings, 'HOSPITAL_READ_TIMEOUT', 5))
        if not all(isinstance(value, list) for value in (history, visits, authorizations, appointments)):
            raise IntegrationError("UPSTREAM_CONTRACT_INVALID")

        # Add presentation labels from the hospital's authoritative catalogs while
        # retaining the original identifiers only in this server-side source data.
        try:
            services = _json_request(f"{base}/api/servicios", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
            doctors = _json_request(f"{base}/api/medicos", token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
            if not isinstance(services, list) or not isinstance(doctors, list):
                raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
            service_names = {str(item.get("code")): item.get("name") for item in services if isinstance(item, dict) and item.get("code") and item.get("name")}
            doctor_names = {str(item.get("subject")): item.get("name") for item in doctors if isinstance(item, dict) and item.get("sourceHospital") == code and item.get("subject") and item.get("name")}
        except IntegrationError:
            service_names, doctor_names = {}, {}
        if any(not isinstance(item, dict) for item in visits + appointments):
            raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
        visits = [{**item, "doctorName": doctor_names.get(str(item.get("doctorSubject")), "Profesional de salud")} for item in visits]
        appointments = [{**item, "serviceName": service_names.get(str(item.get("serviceCode")), "Servicio médico"),
            "doctorName": doctor_names.get(str(item.get("doctorSubject")), "Profesional de salud")} for item in appointments]

        patient_resource, patient_fhir_id = normalize_patient(code, patient)
        items = [("Patient", patient_id, patient_resource, patient, None)]
        source_observation = normalize_source_observation(code, patient_fhir_id, patient)
        if source_observation:
            items.append(("Observation", source_observation["id"], source_observation, patient, None))
        for item in history:
            if not isinstance(item, dict) or str(item.get("patientRecordId")) != patient_id:
                raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
            resource = normalize_history(code, patient_fhir_id, item)
            if resource:
                items.append(("DocumentReference", item["recordId"], resource, item, item.get("recordedAt")))
        for item in visits:
            if not isinstance(item, dict) or str(item.get("patientRecordId")) != patient_id:
                raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
            resource = normalize_visit(code, patient_fhir_id, item)
            items.append(("Encounter", item["recordId"], resource, item, item.get("attendedAt")))
        for item in authorizations:
            if not isinstance(item, dict) or str(item.get("patientRecordId")) != patient_id:
                raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
            resource = normalize_medical_order(code, patient_fhir_id, item)
            items.append(("ServiceRequest", item.get("operationRef") or item["id"], resource, item, item.get("issuedAt")))
        for item in appointments:
            if not isinstance(item, dict) or item.get("sourceHospital") != code or item.get("id") is None:
                raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
            resource = normalize_appointment(code, patient_fhir_id, item)
            items.append(("Appointment", item["id"], resource, item, item.get("reservedAt")))

        stored = []
        from .clinical_mapping import normalize_clinical_entry
        if not isinstance(entries,list):
            raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
        stage = "clinical_normalization"
        for entry in entries:
            if not isinstance(entry,dict) or entry.get('sourceHospital') != code or str(entry.get('patientRecordId')) != patient_id:
                raise IntegrationError('UPSTREAM_CONTRACT_INVALID')
            source_index={str(x['recordId']):x for x in entries}
            ancestor=entry; visited=set()
            while ancestor.get('correctsId'):
                previous=str(ancestor['correctsId'])
                if previous in visited or previous not in source_index:
                    raise IntegrationError('UPSTREAM_CORRECTION_CHAIN_INVALID')
                visited.add(previous); ancestor=source_index[previous]
            logical_id=str(ancestor['recordId'])
            resource=normalize_clinical_entry(code,patient_fhir_id,{**entry,'recordId':logical_id})
            # Corrections keep the same logical source identifier and add an immutable central revision.
            items.append((resource['resourceType'],'fact-'+logical_id,resource,entry,entry.get('recordedAt')))
        for _resource_type, source_id, resource, raw, recorded_at in items:
            stage = "central_ingest"
            stored.append(_ingest(central_token, code, subject, patient_id, source_id, resource, raw, recorded_at))
        stage = "central_readback"
        central_page = _read_stored(central_token, code)
        return {
            "sourceHospital": code,
            "status": "AVAILABLE",
            "patient": patient_resource,
            "storedCount": len(stored),
            "records": central_page.get("results", []),
            "count": central_page.get("count", 0),
        }
    except IntegrationError as error:
        logger.warning(
            "Patient record federation failed: hospital=%s stage=%s code=%s upstream_status=%s",
            code, stage, error.code, error.http_status,
        )
        if error.http_status == 404:
            return {"sourceHospital": code, "status": "NOT_LINKED", "records": []}
        if error.http_status in {401, 403}:
            return {"sourceHospital": code, "status": "DENIED", "records": []}
        if error.code in {"KEYCLOAK_EXCHANGE_REJECTED", "KEYCLOAK_SUBJECT_MISMATCH", "KEYCLOAK_SCOPE_MISSING", "KEYCLOAK_INVALID_DELEGATED_TOKEN", "KEYCLOAK_CLIENT_MISMATCH"}:
            return {"sourceHospital": code, "status": "DENIED", "errorCode": error.code, "records": []}
        try:
            cached = _read_stored(central_token, code)
        except IntegrationError:
            cached = {"count": 0, "results": []}
        if cached["results"]:
            return {
                "sourceHospital": code,
                "status": "STALE_AVAILABLE",
                "errorCode": error.code,
                "fromCentralCache": True,
                "records": cached["results"],
                "count": cached["count"],
            }
        return {"sourceHospital": code, "status": "UNAVAILABLE", "errorCode": error.code, "records": []}
    except Exception as error:
        logger.exception(
            "Patient record federation crashed: hospital=%s stage=%s exception=%s",
            code, stage, type(error).__name__,
        )
        raise


def fetch_stored_records(subject_token, claims):
    from usuarios.models import PatientHospitalLink
    broker=KeycloakTokenBroker()
    central=broker.exchange(subject_token,str(claims['sub']),getattr(settings,'ESSAID_CENTRAL_AUDIENCE','essaid-central-api'),['clinical:read'])
    outcomes=[]
    for code,_,_ in HOSPITALS:
        linked=PatientHospitalLink.objects.filter(hospital=code,federated_subject=claims['sub'],status='VERIFIED',revoked_at__isnull=True,consent_at__isnull=False).exists()
        if not linked:
            outcomes.append({'sourceHospital':code,'status':'NOT_LINKED','records':[]});continue
        stored=_read_stored(central,code)
        outcomes.append({'sourceHospital':code,'status':'STORED_AVAILABLE','records':stored['results'],'count':stored['count']})
    return {'status':'STORED','hospitals':outcomes}


def rebind_verified_links_to_active_subject(user, subject):
    """Carry a verified patient's links across their trusted ESSAID identity rotation.

    A link can only move when it belongs to this local account, is still
    consented and verified, and its old subject is present in that account's
    own FederatedIdentityBinding history.
    """
    from usuarios.models import FederatedIdentityBinding, PatientHospitalLink

    if not user or not subject:
        return 0
    previous_subjects = FederatedIdentityBinding.objects.filter(account=user).exclude(
        subject=subject
    ).values_list("subject", flat=True)
    if not previous_subjects.exists():
        return 0
    return PatientHospitalLink.objects.filter(
        patient__usuario__cuenta=user,
        federated_subject__in=previous_subjects,
        status="VERIFIED",
        consent_at__isnull=False,
        revoked_at__isnull=True,
    ).update(federated_subject=subject)


def _hospital_worker(*args):
    from django.db import connections,close_old_connections
    close_old_connections()
    try:return _hospital_records(*args)
    finally:connections.close_all()


def fetch_patient_records(subject_token, claims, force=False):
    from django.core.cache import cache
    from usuarios.models import PatientHospitalLink
    links=list(PatientHospitalLink.objects.filter(federated_subject=claims['sub']).order_by('hospital').values('hospital','status','verified_at','revoked_at','hospital_patient_id','sync_task__generation'))
    cache_key='records:'+str(claims['sub'])+':'+hashlib.sha256(json.dumps(links,default=str,sort_keys=True).encode()).hexdigest()
    if not force:
        existing=cache.get(cache_key)
        if existing:return existing
    broker = KeycloakTokenBroker()
    subject = str(claims["sub"])
    if not getattr(settings, "ESSAID_CENTRAL_API_URL", "").strip():
        return {"status": "UNAVAILABLE", "hospitals": [
            {"sourceHospital": code, "status": "UNAVAILABLE", "errorCode": "CENTRAL_API_URL_NOT_CONFIGURED", "records": []}
            for code, _setting, _audience in HOSPITALS
        ]}
    try:
        central_token = broker.exchange(subject_token, subject, getattr(settings, "ESSAID_CENTRAL_AUDIENCE", "essaid-central-api"), ["fhir:write", "clinical:read"])
    except IntegrationError as error:
        return {"status": "UNAVAILABLE", "hospitals": [
            {"sourceHospital": code, "status": "UNAVAILABLE", "errorCode": error.code, "records": []}
            for code, _setting, _audience in HOSPITALS
        ]}

    outcomes = {}
    with ThreadPoolExecutor(max_workers=3, thread_name_prefix="hospital-api") as pool:
        future_map = {
            pool.submit(_hospital_worker, code, url_setting, audience, subject_token, subject, broker, central_token): code
            for code, url_setting, audience in HOSPITALS
        }
        for future in as_completed(future_map):
            code = future_map[future]
            try:
                outcomes[code] = future.result()
            except Exception as error:
                import logging
                logging.getLogger(__name__).warning('Hospital synchronization failed: %s %s',code,type(error).__name__)
                outcomes[code] = {"sourceHospital": code, "status": "UNAVAILABLE", "errorCode": "INTEGRATION_ERROR", "records": []}
    hospitals = [outcomes[code] for code, _setting, _audience in HOSPITALS]
    fresh = sum(outcome["status"] == "AVAILABLE" for outcome in hospitals)
    stale = sum(outcome["status"] == "STALE_AVAILABLE" for outcome in hospitals)
    status = "AVAILABLE" if fresh == len(hospitals) else "PARTIAL" if fresh + stale else "UNAVAILABLE"
    result={"status": status, "hospitals": hospitals}
    cache.set(cache_key,result,30)
    return result


def reserve_patient_appointment(subject_token, claims, hospital_code, payload):
    """Reserve through the selected hospital REST API and best-effort sync FHIR centrally."""
    roles = claims.get("roles", [])
    roles = set(roles) if isinstance(roles, list) else set()
    realm = claims.get("realm_access", {})
    if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
        roles.update(realm["roles"])
    if "PACIENTE" not in {str(role).upper() for role in roles}:
        raise IntegrationError("PATIENT_ROLE_REQUIRED", 403)
    selected = next((item for item in HOSPITALS if item[0] == hospital_code), None)
    if not selected:
        raise IntegrationError("UNKNOWN_HOSPITAL", 404)
    required = {"scheduleId", "serviceCode", "startAt", "operationRef"}
    allowed = required | {"authorizationId"}
    if not isinstance(payload, dict) or not required.issubset(payload) or set(payload) - allowed:
        raise IntegrationError("INVALID_BOOKING_PAYLOAD", 400)
    code, url_setting, audience = selected
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        raise IntegrationError("HOSPITAL_URL_NOT_CONFIGURED", 503)
    broker = KeycloakTokenBroker()
    subject = str(claims["sub"])
    delegated = broker.exchange(subject_token, subject, audience, ["booking:reserve"])
    result = _json_request(
        f"{base}/api/citas/reservas", delegated, method="POST", body=payload,
        timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
    )
    if not isinstance(result, dict) or result.get("sourceHospital") != code or result.get("status") not in {'RESERVADA_TEMPORALMENTE','CONFIRMADA'}:
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    payment_mode = result.get("paymentMode")
    confirmation_error = None
    if payment_mode in {"IN_PERSON", "POST_SERVICE"} and result.get('status')!='CONFIRMADA':
        try:
            confirm_token = broker.exchange(subject_token, subject, audience, ["booking:confirm"])
            confirmed = _json_request(
                f"{base}/api/citas/{int(result['id'])}/confirmar", confirm_token, method="POST", body={},
                timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
            )
            if not isinstance(confirmed, dict) or confirmed.get("sourceHospital") != code or confirmed.get("status") != "CONFIRMADA":
                raise IntegrationError("UPSTREAM_CONFIRMATION_INVALID")
            result = confirmed
        except IntegrationError as error:
            # The hospital already committed the hold. Return its real state so
            # clients do not create a second booking after a misleading 503.
            confirmation_error = error.code
    elif payment_mode == "INSURANCE":
        # A real insurer decision is not available in this integration; keep the hold pending.
        result = {**result, "insuranceStatus": "PENDING_REVIEW"}
    from .sync_queue import enqueue
    enqueue(code,subject=subject)
    response = {"sourceHospital": code, "status": "RESERVED", "appointment": result, "centralSync": "PENDING"}
    if confirmation_error:
        response['confirmationError'] = confirmation_error
    central = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
    if not central:
        response["centralSyncError"] = "CENTRAL_API_URL_NOT_CONFIGURED"
        return response
    try:
        patient_token = broker.exchange(subject_token, subject, audience, ["patient:read"])
        patient = _json_request(f"{base}/api/pacientes/me", patient_token, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5))
        if patient.get("sourceHospital") != code or not patient.get("recordId"):
            raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
        central_token = broker.exchange(subject_token, subject, getattr(settings, "ESSAID_CENTRAL_AUDIENCE", "essaid-central-api"), ["fhir:write"])
        patient_resource, patient_fhir_id = normalize_patient(code, patient)
        appointment_resource = normalize_appointment(code, patient_fhir_id, result)
        _ingest(central_token, code, subject, patient["recordId"], patient["recordId"], patient_resource, patient)
        _ingest(central_token, code, subject, patient["recordId"], result["id"], appointment_resource, result, result.get("reservedAt"))
        response["centralSync"] = "STORED"
    except IntegrationError as error:
        response["centralSyncError"] = error.code
    return response


def fetch_hospital_availability(subject_token, claims, hospital_code, service_code, start_date, end_date):
    roles = claims.get("roles", [])
    roles = set(roles) if isinstance(roles, list) else set()
    realm = claims.get("realm_access", {})
    if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
        roles.update(realm["roles"])
    if "PACIENTE" not in {str(role).upper() for role in roles}:
        raise IntegrationError("PATIENT_ROLE_REQUIRED", 403)
    selected = next((item for item in HOSPITALS if item[0] == hospital_code), None)
    if not selected:
        raise IntegrationError("UNKNOWN_HOSPITAL", 404)
    try:
        start = date.fromisoformat(start_date)
        end = date.fromisoformat(end_date)
    except (TypeError, ValueError) as error:
        raise IntegrationError("INVALID_DATE_RANGE", 400) from error
    if not service_code or len(service_code) > 60 or end < start:
        raise IntegrationError("INVALID_AVAILABILITY_REQUEST", 400)
    code, url_setting, audience = selected
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        raise IntegrationError("HOSPITAL_URL_NOT_CONFIGURED", 503)
    delegated = KeycloakTokenBroker().exchange(subject_token, str(claims["sub"]), audience, ["patient:read"])
    result = _json_request(
        f"{base}/api/servicios/{service_code}/disponibilidad?desde={start.isoformat()}&hasta={end.isoformat()}",
        delegated, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
    )
    if not isinstance(result, dict) or result.get("sourceHospital") != code or not isinstance(result.get("slots"), list):
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    return result


def cancel_patient_appointment(subject_token, claims, hospital_code, appointment_id):
    roles = claims.get("roles", [])
    roles = set(roles) if isinstance(roles, list) else set()
    realm = claims.get("realm_access", {})
    if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
        roles.update(realm["roles"])
    if "PACIENTE" not in {str(role).upper() for role in roles}:
        raise IntegrationError("PATIENT_ROLE_REQUIRED", 403)
    selected = next((item for item in HOSPITALS if item[0] == hospital_code), None)
    if not selected or not str(appointment_id).isdigit():
        raise IntegrationError("INVALID_APPOINTMENT_REFERENCE", 404)
    code, url_setting, audience = selected
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        raise IntegrationError("HOSPITAL_URL_NOT_CONFIGURED", 503)
    delegated = KeycloakTokenBroker().exchange(subject_token, str(claims["sub"]), audience, ["booking:reserve"])
    result = _json_request(
        f"{base}/api/citas/{int(appointment_id)}/cancelar", delegated, method="POST", body={},
        timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
    )
    if not isinstance(result, dict) or result.get("sourceHospital") != code:
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    from .sync_queue import enqueue
    enqueue(code,subject=str(claims['sub']))
    return {"sourceHospital": code, "status": "CANCELLED", "appointment": result,'centralSync':'PENDING'}


def simulate_hospital_payment(subject_token, claims, hospital_code, appointment_id, operation_ref):
    roles = claims.get("roles", [])
    roles = set(roles) if isinstance(roles, list) else set()
    realm = claims.get("realm_access", {})
    if isinstance(realm, dict) and isinstance(realm.get("roles"), list):
        roles.update(realm["roles"])
    if "PACIENTE" not in {str(role).upper() for role in roles}:
        raise IntegrationError("PATIENT_ROLE_REQUIRED", 403)
    selected = next((item for item in HOSPITALS if item[0] == hospital_code), None)
    if not selected or not str(appointment_id).isdigit():
        raise IntegrationError("INVALID_APPOINTMENT_REFERENCE", 404)
    if not isinstance(operation_ref, str) or not 8 <= len(operation_ref) <= 100:
        raise IntegrationError("INVALID_PAYMENT_REFERENCE", 400)
    code, url_setting, audience = selected
    base = getattr(settings, url_setting, "").rstrip("/")
    if not base:
        raise IntegrationError("HOSPITAL_URL_NOT_CONFIGURED", 503)
    delegated = KeycloakTokenBroker().exchange(subject_token, str(claims["sub"]), audience, ["booking:reserve"])
    result = _json_request(
        f"{base}/api/citas/{int(appointment_id)}/pagos/simular", delegated, method="POST",
        body={"operationRef": operation_ref}, timeout=getattr(settings, "HOSPITAL_READ_TIMEOUT", 5),
    )
    if not isinstance(result, dict) or result.get("sourceHospital") != code or result.get("simulated") is not True:
        raise IntegrationError("UPSTREAM_CONTRACT_INVALID")
    from .sync_queue import enqueue
    enqueue(code,subject=str(claims['sub']))
    return {**result,'centralSync':'PENDING'}
