import logging

from django.conf import settings
from rest_framework.response import Response
from rest_framework.views import APIView

from usuarios.models import Usuario

from .federation_bridge import IntegratedUserAuthentication
from .hospital_integration import IntegrationError, KeycloakTokenBroker, _json_request


OPERATION_LABELS = {
    "fhir.ingest": "SINCRONIZAR_EXPEDIENTE",
    "fhir.patient.read": "CONSULTAR_EXPEDIENTE",
    "fhir.resource.read": "CONSULTAR_RECURSO",
    "fhir.my.read": "CONSULTAR_EXPEDIENTE",
    "appointment.operations.read": "CONSULTAR_CITAS",
}
HOSPITAL_NAMES = {
    "HOSPITAL-1": "Hospital Nacional Arzobispo Loayza",
    "HOSPITAL-2": "Hospital Nacional Cayetano Heredia",
    "HOSPITAL-3": "Hospital Nacional Dos de Mayo",
}
logger = logging.getLogger(__name__)


class OwnActivityView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request):
        claims = request.auth if isinstance(request.auth, dict) else {}
        subject = claims.get("sub")
        header = request.headers.get("Authorization", "")
        raw_token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        base = getattr(settings, "ESSAID_CENTRAL_API_URL", "").rstrip("/")
        if not subject or not raw_token:
            return Response({"detail": "La sesión autenticada no contiene una identidad válida."}, status=401)
        if not base:
            return Response({"detail": "La API central no está configurada."}, status=503)
        try:
            token = KeycloakTokenBroker().exchange(
                raw_token, str(subject), getattr(settings, "ESSAID_CENTRAL_AUDIENCE", "essaid-central-api"),
                ["audit:read:self"],
            )
            result = _json_request(f"{base}/api/central/audit/me/?limit=100", token, timeout=5)
        except IntegrationError as error:
            logger.warning("Own activity upstream failed: code=%s status=%s", error.code, error.http_status)
            # The patient's access token was already accepted by
            # IntegratedUserAuthentication. A 401 from the delegated central
            # API/Keycloak is an upstream service-auth failure, not an expired
            # browser session; don't forward it as 401 or the portal logs out.
            if error.http_status == 403:
                status_code = 403
            elif error.http_status == 401:
                status_code = 502
            else:
                status_code = 503
            return Response({"detail": "No se pudo consultar la actividad."}, status=status_code)

        profile = Usuario.objects.filter(cuenta=request.user).first()
        email = (profile.correo if profile else "") or request.user.email or "—"
        role = profile.rol if profile else "—"
        rows = result.get("results", []) if isinstance(result, dict) else []
        return Response([{
            "id": event["id"],
            "fechaHora": event["occurredAt"],
            "usuario": email,
            "rol": role,
            "operacion": OPERATION_LABELS.get(event.get("operation"), "ACTIVIDAD"),
            "entidad": event.get("resourceType") or "EssAid",
            "entidadId": None,
            "detalle": "Permitido" if event.get("result") in ("ALLOW", "STORED", "DUPLICATE") else "Operación registrada",
            "hospital": HOSPITAL_NAMES.get(event.get("hospital"), ""),
        } for event in rows if isinstance(event, dict) and event.get("id") is not None])
