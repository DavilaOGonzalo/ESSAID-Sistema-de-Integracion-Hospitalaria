from datetime import timedelta
from django.contrib.auth import authenticate, get_user_model
from django.db.models import Q
from rest_framework.authentication import BaseAuthentication
from rest_framework.exceptions import AuthenticationFailed
from rest_framework.permissions import AllowAny, IsAuthenticated
from rest_framework.response import Response
from rest_framework.throttling import AnonRateThrottle
from rest_framework.views import APIView
from rest_framework_simplejwt.tokens import Token
from . import account_management


class AdminToken(Token):
    token_type = 'admin_identity'
    lifetime = timedelta(hours=8)


class AdminIdentityAuthentication(BaseAuthentication):
    def authenticate(self, request):
        header = request.headers.get('Authorization', '')
        if not header.startswith('Bearer '):
            return None
        try:
            token = AdminToken(header[7:])
            if token.get('aud') != 'essaid-admin-identity' or token.get('iss') != 'essaid-local-identity':
                raise ValueError()
            user = get_user_model().objects.get(pk=token['user_id'], is_active=True, is_superuser=True)
        except Exception as exc:
            raise AuthenticationFailed('Sesión administrativa inválida o vencida.') from exc
        return user, token

    def authenticate_header(self, request):
        return 'Bearer'


class AdminLoginThrottle(AnonRateThrottle):
    rate = '10/min'


class AdminIdentityLogin(APIView):
    authentication_classes = ()
    permission_classes = (AllowAny,)
    throttle_classes = (AdminLoginThrottle,)

    def post(self, request):
        identifier = request.data.get('usuario', '')
        password = request.data.get('contrasena', '')
        if not isinstance(identifier, str) or not isinstance(password, str):
            return Response({'error': 'Datos inválidos.'}, status=400)
        matches = list(get_user_model().objects.filter(Q(username__iexact=identifier.strip()) | Q(email__iexact=identifier.strip()))[:2])
        user = authenticate(username=matches[0].username, password=password) if len(matches) == 1 else None
        if not user or not user.is_superuser or not user.is_active:
            return Response({'error': 'Credenciales administrativas inválidas.'}, status=401)
        token = AdminToken.for_user(user)
        token['aud'] = 'essaid-admin-identity'
        token['iss'] = 'essaid-local-identity'
        return Response({'access': str(token), 'usuario': user.username})


class AdminIdentityMe(APIView):
    authentication_classes = (AdminIdentityAuthentication,)
    permission_classes = (IsAuthenticated,)

    def get(self, request):
        # Explicit operational permission; superuser status confers no clinical access centrally.
        return Response({'id': request.user.pk, 'usuario': request.user.username,
                         'permissions': ['central_clinical.view_appointment_operations']})


class AdminAccounts(AdminIdentityMe):
    def dispatch_account(self, request, account_id=None):
        if account_id is None:
            return account_management.administrar_cuentas(request)
        return account_management.administrar_cuenta(request, account_id)

    def get(self, request, account_id=None):
        return self.dispatch_account(request, account_id)

    def post(self, request):
        return self.dispatch_account(request)

    def patch(self, request, account_id):
        return self.dispatch_account(request, account_id)

    def delete(self, request, account_id):
        return Response({'error': 'Desactiva la cuenta para conservar sus datos.'}, status=405)


class AdminProvisionDoctorIdentity(AdminIdentityMe):
    def post(self, request):
        from usuarios.models import Usuario
        from .federation_bridge import ensure_binding
        account_id = request.data.get('account_id') if isinstance(request.data, dict) else None
        profile = Usuario.objects.select_related('cuenta').filter(
            cuenta_id=account_id, rol='medico', cuenta__is_active=True).first()
        if not profile or not hasattr(profile, 'medico'):
            return Response({'error': 'Cuenta médica activa inexistente.'}, status=404)
        binding, role = ensure_binding(profile.cuenta)
        return Response({'subject': binding.subject, 'role': role})
