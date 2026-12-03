from datetime import datetime, time, timedelta

from django.conf import settings
from django.db.models import Exists, OuterRef, Q
from django.utils import timezone
from rest_framework import generics
from rest_framework.exceptions import AuthenticationFailed, ValidationError
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView
from rest_framework_simplejwt.views import TokenObtainPairView
from rest_framework_simplejwt.tokens import RefreshToken
import logging
import hmac

from .authentication import EmailTokenObtainPairSerializer
from .models import Antecedente, Atencion
from .permissions import IsActiveMedicalUserWithPermission
from .serializers import (
    PatientDirectorySerializer,
    AtencionSerializer,
    GroupedAntecedentesSerializer,
    PatientSearchSerializer,
)
from usuarios.models import Medico, Paciente
from .hospital_integration import (IntegrationError, cancel_patient_appointment, fetch_hospital_availability, fetch_hospital_directory, fetch_hospital_services, fetch_patient_records, rebind_verified_links_to_active_subject, reserve_patient_appointment, simulate_hospital_payment)
from .keycloak_authentication import KeycloakUserAuthentication
from .federation_bridge import IntegratedUserAuthentication, federated_token
from usuarios.models import Usuario, MedicalAccessGrant

logger = logging.getLogger(__name__)


class EmailTokenObtainPairView(TokenObtainPairView):
    permission_classes = (AllowAny,)
    serializer_class = EmailTokenObtainPairSerializer


class KeycloakIdentityView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request):
        profile = Usuario.objects.filter(cuenta=request.user).first()
        if not profile:
            raise AuthenticationFailed("La identidad no tiene un perfil ESSAID vinculado.")

        # La autenticación federada ya validó esta cuenta; emitir localmente
        # para el usuario autenticado no requiere volver a comprobar contraseña.
        try:
            refresh = RefreshToken.for_user(request.user)
            refresh_token = str(refresh)
            access_token = str(refresh.access_token)
            if not refresh_token.strip() or not access_token.strip():
                raise ValueError("SimpleJWT generó un token vacío.")
        except Exception:
            logger.exception("No fue posible emitir tokens para identidad autenticada")
            return Response(
                {"detail": "No fue posible emitir tokens de sesión."},
                status=500,
            )

        return Response({
            "id": profile.pk,
            "nombre": profile.nombre,
            "apellido": profile.apellido,
            "rol": profile.rol,
            "email": profile.correo or request.user.email,
            "access_token": access_token,
            "refresh_token": refresh_token,
        })


class PatientHospitalRecordsView(APIView):
    """Federate only the authenticated patient's own record via delegated tokens."""

    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request):
        claims = request.auth
        claim_roles = claims.get("roles", [])
        roles = set(claim_roles) if isinstance(claim_roles, list) else []
        realm_access = claims.get("realm_access", {})
        if isinstance(realm_access, dict) and isinstance(realm_access.get("roles"), list):
            roles.update(realm_access["roles"])
        if "PACIENTE" not in {str(role).upper() for role in roles}:
            from rest_framework.exceptions import PermissionDenied

            raise PermissionDenied("Solo la identidad de paciente puede consultar su expediente propio.")
        # A patient may have a verified link created under an older, already
        # trusted ESSAID issuer. Rebind only links owned by this account and
        # backed by one of its historical identity bindings.
        rebind_verified_links_to_active_subject(request.user, claims.get("sub"))
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed

            raise AuthenticationFailed("Token Bearer requerido.")
        from .hospital_integration import fetch_stored_records
        try:
            if request.query_params.get('refresh')=='false':return Response(fetch_stored_records(token,claims))
            return Response(fetch_patient_records(token, claims,force=request.query_params.get('force')=='true'))
        except IntegrationError as error:
            return Response({'status':'UNAVAILABLE','errorCode':error.code,'hospitals':[]},status=503)


class PatientHospitalDirectoryView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        try:
            return Response(fetch_hospital_directory(token, request.auth))
        except IntegrationError as error:
            if error.http_status == 403:
                from rest_framework.exceptions import PermissionDenied
                raise PermissionDenied("Se requiere un perfil paciente o médico.") from error
            return Response({"errorCode": error.code}, status=503)


class PatientHospitalServicesView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request, hospital_code):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        try:
            return Response(fetch_hospital_services(token, request.auth, hospital_code.upper()))
        except IntegrationError as error:
            logger.warning(
                "Hospital service catalog unavailable: hospital=%s code=%s upstream_status=%s",
                hospital_code.upper(), error.code, error.http_status,
            )
            if error.http_status == 403:
                from rest_framework.exceptions import PermissionDenied
                raise PermissionDenied("Se requiere un perfil paciente o médico.") from error
            if error.http_status == 404:
                from rest_framework.exceptions import NotFound
                raise NotFound("Hospital no reconocido.") from error
            return Response({"errorCode": error.code}, status=503)
        except Exception:
            logger.exception(
                "Unexpected failure loading hospital service catalog: hospital=%s",
                hospital_code.upper(),
            )
            raise


class PatientHospitalAppointmentReservationView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def post(self, request, hospital_code):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        try:
            result = reserve_patient_appointment(token, request.auth, hospital_code.upper(), request.data)
        except IntegrationError as error:
            if error.code in {'PATIENT_NOT_REGISTERED','SCHEDULE_NOT_FOUND'}:
                messages={'PATIENT_NOT_REGISTERED':'Tu cuenta ESSAID no tiene una ficha vinculada en este hospital. Solicita al hospital que registre o vincule tu identidad antes de reservar.','SCHEDULE_NOT_FOUND':'El horario ya no existe en el hospital. Actualiza la disponibilidad y selecciona otro.'}
                return Response({'errorCode':error.code,'detail':messages[error.code]},status=409)
            if error.http_status in {400, 403, 404}:
                from rest_framework.exceptions import APIException
                exc = APIException("La reserva no está autorizada o los datos no son válidos.")
                exc.status_code = error.http_status
                raise exc from error
            return Response({"status": "UNAVAILABLE", "errorCode": error.code}, status=503)
        return Response(result, status=201)


class PatientHospitalAvailabilityView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def get(self, request, hospital_code, service_code):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        try:
            result = fetch_hospital_availability(token, request.auth, hospital_code.upper(), service_code, request.query_params.get("desde", ""), request.query_params.get("hasta", ""))
        except IntegrationError as error:
            if error.http_status in {400, 403, 404}:
                from rest_framework.exceptions import APIException
                exc = APIException("La consulta no está autorizada o sus parámetros no son válidos.")
                exc.status_code = error.http_status
                raise exc from error
            return Response({"status": "UNAVAILABLE", "sourceHospital": hospital_code.upper(), "errorCode": error.code, "slots": []}, status=503)
        return Response(result)


class PatientHospitalAppointmentCancelView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def post(self, request, hospital_code, appointment_id):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        try:
            result = cancel_patient_appointment(token, request.auth, hospital_code.upper(), appointment_id)
        except IntegrationError as error:
            if error.http_status in {400, 403, 404}:
                from rest_framework.exceptions import APIException
                exc = APIException("La cancelación no está autorizada o la cita no existe.")
                exc.status_code = error.http_status
                raise exc from error
            return Response({"status": "UNAVAILABLE", "sourceHospital": hospital_code.upper(), "errorCode": error.code}, status=503)
        return Response(result)


class PatientHospitalPaymentSimulationView(APIView):
    authentication_classes = (IntegratedUserAuthentication,)

    def post(self, request, hospital_code, appointment_id):
        header = request.headers.get("Authorization", "")
        token = header[7:].strip() if header.lower().startswith("bearer ") else ""
        if not token:
            from rest_framework.exceptions import AuthenticationFailed
            raise AuthenticationFailed("Token Bearer requerido.")
        if not isinstance(request.data, dict) or set(request.data) != {"operationRef"}:
            from rest_framework.exceptions import ValidationError
            raise ValidationError("Envía únicamente operationRef; el importe proviene del hospital.")
        try:
            result = simulate_hospital_payment(token, request.auth, hospital_code.upper(), appointment_id, request.data["operationRef"])
        except IntegrationError as error:
            if error.http_status in {400, 403, 404}:
                from rest_framework.exceptions import APIException
                exc = APIException("El pago simulado no está autorizado o los datos no son válidos.")
                exc.status_code = error.http_status
                raise exc from error
            return Response({"status": "UNAVAILABLE", "errorCode": error.code}, status=503)
        return Response(result, status=200 if result.get("duplicate") else 201)


class PatientSearchView(generics.ListAPIView):
    serializer_class = PatientDirectorySerializer
    permission_classes = (IsActiveMedicalUserWithPermission,)
    required_medical_permission = "paciente.leer"

    def get_queryset(self):
        query = self.request.query_params.get("q", "").strip()
        if len(query) > 100:
            raise ValidationError({"q": "La búsqueda no puede superar 100 caracteres."})
        match = Q()
        if query and query.isdigit():
            if len(query) != 8:
                raise ValidationError({"q": "El DNI debe contener exactamente 8 dígitos."})
            match = Q(usuario__dni=query)
        elif query:
            if len(query) < 2:
                raise ValidationError({"q": "Ingresa al menos 2 caracteres."})
            match = Q(usuario__nombre__icontains=query) | Q(usuario__apellido__icontains=query)
        grants = MedicalAccessGrant.objects.filter(
            doctor__usuario__cuenta=self.request.user,
            patient_id=OuterRef("pk"), revoked_at__isnull=True,
            valid_until__gt=timezone.now(),
        )
        return Paciente.objects.select_related("usuario").annotate(
            acceso_clinico_autorizado=Exists(grants),
        ).filter(
            match, usuario__rol="paciente", acceso_clinico_autorizado=True,
        ).order_by("usuario__apellido", "usuario__nombre", "pk")

    def list(self, request, *args, **kwargs):
        response = super().list(request, *args, **kwargs)
        from .models import PatientDirectoryAccessEvent
        profile = request.user.perfil_essaid
        query = request.query_params.get("q", "").strip()
        count = response.data.get("count", len(response.data)) if isinstance(response.data, dict) else len(response.data)
        PatientDirectoryAccessEvent.objects.create(
            doctor=profile.medico,
            query_sha256=hmac.new(
                settings.SECRET_KEY.encode("utf-8"),
                query.casefold().encode("utf-8"),
                "sha256",
            ).hexdigest(),
            result_count=count,
        )
        return response


class AllPatientsDirectoryView(PatientSearchView):
    """Compatibility alias for the paginated, identity-only central directory."""


class PatientDetailView(generics.RetrieveAPIView):
    queryset = Paciente.objects.select_related("usuario")
    serializer_class = PatientSearchSerializer
    permission_classes = (IsActiveMedicalUserWithPermission,)
    required_medical_permission = "paciente.leer"

    def get_queryset(self):
        allowed = MedicalAccessGrant.objects.filter(
            doctor__usuario__cuenta=self.request.user, revoked_at__isnull=True,
            valid_until__gt=timezone.now(),
        ).values('patient_id')
        return self.queryset.filter(pk__in=allowed)


class PatientAntecedentesView(APIView):
    permission_classes = (IsActiveMedicalUserWithPermission,)
    required_medical_permission = "paciente.leer"

    def get(self, request, paciente_id):
        patient = generics.get_object_or_404(Paciente, pk=paciente_id,
            pk__in=MedicalAccessGrant.objects.filter(doctor__usuario__cuenta=request.user,
                revoked_at__isnull=True, valid_until__gt=timezone.now()).values('patient_id'))
        antecedentes = (
            Antecedente.objects.filter(paciente=patient)
            .select_related("registrado_por__usuario")
            .order_by("tipo", "-creado_en", "-pk")
        )
        return Response(GroupedAntecedentesSerializer(antecedentes).data)


class PatientAtencionesView(generics.ListCreateAPIView):
    serializer_class = AtencionSerializer
    permission_classes = (IsActiveMedicalUserWithPermission,)
    permission_by_method = {
        "GET": "paciente.leer",
        "POST": "paciente.editar",
    }

    def create(self, request, *args, **kwargs):
        return Response({'detail':'Las nuevas atenciones se registran en el hospital de origen mediante /api/medico/hospitales/{hospital}/atenciones/. Las atenciones locales anteriores se conservan para consulta.'},status=409)

    def get_queryset(self):
        patient = generics.get_object_or_404(Paciente, pk=self.kwargs["paciente_id"],
            pk__in=MedicalAccessGrant.objects.filter(doctor__usuario__cuenta=self.request.user,
                revoked_at__isnull=True, valid_until__gt=timezone.now()).values('patient_id'))
        queryset = (
            Atencion.objects.filter(paciente=patient)
            .select_related("medico__usuario", "paciente__usuario")
            .order_by("-fecha_atencion", "-pk")
        )
        desde = self.request.query_params.get("desde")
        hasta = self.request.query_params.get("hasta")
        start = self._parse_date(desde, "desde") if desde else None
        end = self._parse_date(hasta, "hasta") if hasta else None
        if start and end and start > end:
            raise ValidationError({"hasta": "Debe ser igual o posterior a desde."})
        if start:
            queryset = queryset.filter(fecha_atencion__gte=timezone.make_aware(datetime.combine(start, time.min)))
        if end:
            end_exclusive = end + timedelta(days=1)
            queryset = queryset.filter(
                fecha_atencion__lt=timezone.make_aware(datetime.combine(end_exclusive, time.min))
            )
        return queryset

    def list(self, request, *args, **kwargs):
        response = super().list(request, *args, **kwargs)
        from .models import PatientClinicalAccessEvent
        PatientClinicalAccessEvent.objects.create(
            doctor=request.user.perfil_essaid.medico,
            patient_id=self.kwargs["paciente_id"],
            operation="attentions.read",
            result_count=response.data.get("count", len(response.data)) if isinstance(response.data, dict) else len(response.data),
        )
        return response

    @staticmethod
    def _parse_date(value, parameter):
        try:
            return datetime.strptime(value, "%Y-%m-%d").date()
        except ValueError as error:
            raise ValidationError({parameter: "Usa el formato YYYY-MM-DD."}) from error

    def perform_create(self, serializer):
        try:
            doctor = Medico.objects.select_related("usuario").get(usuario__cuenta=self.request.user)
        except Medico.DoesNotExist as error:
            raise ValidationError({"detail": "La cuenta no tiene un perfil médico válido."}) from error
        patient = generics.get_object_or_404(Paciente, pk=self.kwargs["paciente_id"])
        serializer.save(paciente=patient, medico=doctor)
