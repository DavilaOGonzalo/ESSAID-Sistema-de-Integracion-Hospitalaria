"""Identity HTTP gateway. Canonical accounts reside in bd_essaid_central."""
import json
import secrets
from dataclasses import dataclass
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from django.conf import settings
from django.contrib.auth.models import AnonymousUser
from django.contrib.auth import get_user_model
from django.contrib.auth.password_validation import validate_password
from django.contrib.admin.models import LogEntry
from django.core.exceptions import ValidationError
from django.core.validators import validate_email
from django.db import IntegrityError, connection, transaction
from django.db.models import Q
from django.db.models.deletion import ProtectedError
from django.http import JsonResponse
from django.middleware.csrf import get_token
from django.views.decorators.http import require_POST, require_GET, require_http_methods
from django.views.decorators.cache import never_cache


def identity_call(path, method='GET', payload=None, token=None):
    endpoint = urlsplit(settings.ESSAID_IDENTITY_API_URL)
    # Production services talk over the private Docker network; the `mobile`
    # service is not exposed publicly, so HTTPS is not needed on that hop.
    internal_http = endpoint.scheme == 'http' and (
        endpoint.hostname in ('127.0.0.1', 'localhost')
        or (endpoint.hostname == 'mobile' and endpoint.port == 8001)
    )
    if endpoint.scheme != 'https' and not internal_http:
        return 503, {'error': 'La API de cuentas requiere HTTPS, salvo conexiones internas de desarrollo o Docker.'}
    headers = {'Accept': 'application/json', 'Content-Type': 'application/json'}
    if endpoint.scheme == 'http' and endpoint.hostname == 'mobile' and endpoint.port == 8001:
        # Django trusts this header from its reverse proxy; mark the private
        # Docker hop as HTTPS so SECURE_SSL_REDIRECT does not bounce it to the
        # public hostname (which is not reachable through the Docker bridge).
        headers['X-Forwarded-Proto'] = 'https'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    body = json.dumps(payload).encode() if payload is not None else None
    req = Request(settings.ESSAID_IDENTITY_API_URL.rstrip('/') + '/api/identity/admin/' + path,
                  data=body, method=method, headers=headers)
    try:
        with urlopen(req, timeout=5) as response:
            return response.status, json.load(response)
    except HTTPError as error:
        try:
            return error.code, json.load(error)
        except (ValueError, UnicodeError):
            return 502, {'error': 'Respuesta de identidad inválida.'}
    except (URLError, TimeoutError, ValueError):
        return 503, {'error': 'El servicio de cuentas no está disponible.'}


@dataclass
class RemoteAdministrator:
    pk: int
    username: str
    permissions: list
    is_authenticated: bool = True
    is_anonymous: bool = False
    is_active: bool = True
    is_staff: bool = True
    is_superuser: bool = True

    @property
    def id(self):
        return self.pk

    def get_username(self):
        return self.username

    def has_perm(self, permission, obj=None):
        return permission in self.permissions

    def has_module_perms(self, app_label):
        return False


class RemoteIdentityMiddleware:
    def __init__(self, get_response):
        self.get_response = get_response

    def __call__(self, request):
        token = request.session.get('identity_admin_token')
        # Local legacy sessions must not bypass centralized authorization.
        if request.path.startswith('/api/'):
            request.user = AnonymousUser()
        if token and request.path.startswith('/api/'):
            code, data = identity_call('me/', token=token)
            if code == 200:
                request.user = RemoteAdministrator(data['id'], data['usuario'], data.get('permissions', []))
            else:
                request.user = AnonymousUser()
                if code in (401, 403):
                    request.session.flush()
        return self.get_response(request)


@require_POST
def login(request):
    try:
        payload = json.loads(request.body)
        if not isinstance(payload, dict):
            raise ValueError()
    except (ValueError, UnicodeError):
        return JsonResponse({'error': 'JSON inválido.'}, status=400)
    code, data = identity_call('login/', 'POST', payload)
    if code != 200:
        return JsonResponse(data, status=code)
    request.session.flush()
    request.session['identity_admin_token'] = data['access']
    request.session.set_expiry(8 * 60 * 60)
    from django.middleware.csrf import rotate_token
    rotate_token(request)
    return JsonResponse({'usuario': data['usuario'], 'csrfToken': get_token(request)})


@require_GET
@never_cache
def me(request):
    if not request.user.is_authenticated:
        return JsonResponse({'error': 'Inicia sesión.'}, status=401)
    return JsonResponse({'usuario': request.user.get_username()})


@require_POST
def logout(request):
    request.session.flush()
    return JsonResponse({'mensaje': 'Sesión cerrada.', 'csrfToken': get_token(request)})


@require_http_methods(['GET', 'POST', 'PATCH', 'DELETE'])
@never_cache
def accounts(request, cuenta_id=None):
    if not request.user.is_authenticated:
        return JsonResponse({'error': 'Inicia sesión.'}, status=401)
    if not request.user.is_superuser:
        return JsonResponse({'error': 'Acceso administrativo requerido.'}, status=403)
    if request.method == 'DELETE':
        return delete_account(request, cuenta_id)
    payload = None
    if request.method in ('POST', 'PATCH'):
        try:
            payload = json.loads(request.body)
        except (ValueError, UnicodeError):
            return JsonResponse({'error': 'JSON inválido.'}, status=400)
    if request.method == 'PATCH' and cuenta_id is not None:
        from usuarios.models import Usuario
        profile = Usuario.objects.select_related('cuenta').filter(pk=cuenta_id).first()
        if profile and profile.cuenta and profile.cuenta.username.startswith('hospital-doctor-'):
            if payload != {'activo': False}:
                return JsonResponse({'error': 'La cuenta hospitalaria se aprueba y activa mediante el flujo de credenciales médicas.'}, status=403)
    path = 'accounts/' + (str(cuenta_id) + '/' if cuenta_id is not None else '')
    code, data = identity_call(path, request.method, payload, request.session['identity_admin_token'])
    if code == 200 and request.method == 'GET':
        from central_clinical.models import DoctorCredentialState, HospitalCatalogRecord
        accounts_data = data.get('cuentas') if cuenta_id is None else [data.get('cuenta')]
        if isinstance(accounts_data, list):
            ids = [item.get('accountId') for item in accounts_data if isinstance(item, dict)]
            origins = {record.account_id: record for record in HospitalCatalogRecord.objects.filter(kind='doctor', account_id__in=ids)}
            credentials = set(DoctorCredentialState.objects.filter(account_id__in=ids).values_list('account_id', flat=True))
            for item in accounts_data:
                if not isinstance(item, dict):
                    continue
                origin = origins.get(item.get('accountId'))
                if origin:
                    item.update(hospitalOrigen=origin.source_hospital, identificadorHospitalario=origin.source_id,
                                medicoHospitalario=origin.name,
                                aprobacion='Aprobada' if item['estado']=='Activa' else 'Desactivada' if origin.account_id in credentials else 'Pendiente')
    return JsonResponse(data, status=code)


@require_http_methods(['GET', 'POST'])
@never_cache
def patient_hospital_links(request, link_id=None):
    """Proxy identity-verified patient link operations for global administrators only."""
    if not request.user.is_authenticated:
        return JsonResponse({'error': 'Inicia sesión.'}, status=401)
    if not request.user.is_superuser:
        return JsonResponse({'error': 'Acceso administrativo global requerido.'}, status=403)
    if request.method == 'GET' and link_id is not None:
        return JsonResponse({'error': 'Ruta inexistente.'}, status=404)
    if request.method == 'POST' and link_id is None:
        return JsonResponse({'error': 'Indica la solicitud que se va a verificar.'}, status=400)
    payload = None
    if request.method == 'POST':
        try:
            payload = json.loads(request.body)
        except (ValueError, UnicodeError):
            return JsonResponse({'error': 'JSON inválido.'}, status=400)
        if not isinstance(payload, dict) or set(payload) != {'verification_reference'}:
            return JsonResponse({'error': 'Indica una referencia de verificación.'}, status=400)
    path = 'patient-links/' if link_id is None else f'patient-links/{link_id}/approve/'
    code, data = identity_call(path, request.method, payload, request.session['identity_admin_token'])
    return JsonResponse(data, status=code)


@require_POST
@never_cache
@transaction.atomic
def medical_credential(request, cuenta_id):
    """Approve or rotate a federated doctor's primary ESSAID credential once."""
    from central_clinical.models import DoctorCredentialState, HospitalCatalogRecord
    from usuarios.models import Usuario

    if not request.user.is_authenticated:
        return JsonResponse({'error': 'Inicia sesión.'}, status=401)
    if not request.user.is_superuser:
        return JsonResponse({'error': 'Acceso administrativo requerido.'}, status=403)
    try:
        payload = json.loads(request.body)
    except (ValueError, UnicodeError):
        return JsonResponse({'error': 'JSON inválido.'}, status=400)
    if not isinstance(payload, dict) or payload.get('confirm') is not True or payload.get('action') not in ('approve', 'reset'):
        return JsonResponse({'error': 'Confirma la aprobación o el restablecimiento.'}, status=400)
    profile = Usuario.objects.select_related('cuenta').select_for_update().filter(pk=cuenta_id, rol='medico').first()
    account = profile.cuenta if profile else None
    origin = HospitalCatalogRecord.objects.filter(kind='doctor', account=account).first() if account else None
    if not account or not origin or not account.username.startswith('hospital-doctor-'):
        return JsonResponse({'error': 'No existe una cuenta médica hospitalaria vinculada.'}, status=404)
    if payload['action'] == 'approve':
        email = str(payload.get('email', '')).strip().casefold()
        try:
            validate_email(email)
        except ValidationError:
            return JsonResponse({'error': 'Indica un correo verificado del médico.'}, status=400)
        if get_user_model().objects.filter(email__iexact=email).exclude(pk=account.pk).exists() or Usuario.objects.filter(correo__iexact=email).exclude(pk=profile.pk).exists():
            return JsonResponse({'error': 'El correo ya pertenece a otra cuenta ESSAID.'}, status=409)
        account.email = email
        profile.correo = email
        profile.permisos = ['paciente.leer', 'medico.leer_propio']
        profile.save(update_fields=['correo', 'permisos'])
        account.is_active = True
    elif not account.is_active or not account.email:
        return JsonResponse({'error': 'Aprueba primero la cuenta médica.'}, status=409)

    temporary = secrets.token_urlsafe(18)
    validate_password(temporary, user=account)
    account.set_password(temporary)
    account.save(update_fields=['email', 'is_active', 'password'])
    DoctorCredentialState.objects.update_or_create(account=account, defaults={'requires_change': True})
    if payload['action'] == 'approve':
        code, _data = identity_call('medical-provision/', 'POST', {'account_id': account.pk}, request.session['identity_admin_token'])
        if code != 200:
            transaction.set_rollback(True)
            return JsonResponse({'error': 'Keycloak no pudo vincular la cuenta. La aprobación no se guardó.'}, status=503)
    response = JsonResponse({'resultado': 'aprobada' if payload['action']=='approve' else 'restablecida',
                             'cuentaId': profile.pk, 'hospital': origin.source_hospital,
                             'temporaryPassword': temporary})
    response['Cache-Control'] = 'no-store'
    return response


@transaction.atomic
def delete_account(request, cuenta_id):
    """Remove an unused account; revoke access when clinical history must remain."""
    from central_clinical.models import ClinicalAuditEvent, ClinicalResource, HospitalCatalogRecord
    from citas.models import Cita
    from usuarios.models import Paciente, Usuario

    if cuenta_id is None:
        return JsonResponse({'error': 'Indica la cuenta.'}, status=400)
    perfil = Usuario.objects.select_related('cuenta').select_for_update().filter(pk=cuenta_id).first()
    if perfil is None:
        return JsonResponse({'error': 'No se encontró esa cuenta.'}, status=404)
    cuenta = perfil.cuenta
    if cuenta is None:
        return JsonResponse({'error': 'El perfil no tiene cuenta de acceso.'}, status=409)
    if cuenta.pk == request.user.pk:
        return JsonResponse({'error': 'No puedes eliminar tu propia cuenta administrativa.'}, status=403)
    if cuenta.is_superuser:
        if get_user_model().objects.filter(is_superuser=True, is_active=True).count() <= 1:
            return JsonResponse({'error': 'No se puede eliminar el último superadministrador.'}, status=403)
        return JsonResponse({'error': 'Las cuentas administrativas están protegidas en este panel.'}, status=403)

    subjects = [str(cuenta.pk), cuenta.username, cuenta.email]
    nombre = f'{perfil.nombre} {perfil.apellido}'.strip()
    # The mobile backend owns additional models in the same database. Django
    # Admin does not load that app, so its deletion collector cannot see them.
    dependent_rows = (
        ('usuarios_federatedidentitybinding', 'account_id', cuenta.pk),
        ('usuarios_federatedidentitybinding', 'verified_by_id', cuenta.pk),
        ('usuarios_medicalaccessgrant', 'issued_by_id', cuenta.pk),
    )
    patient = Paciente.objects.filter(usuario=perfil).first()
    if patient:
        dependent_rows += tuple((table, column, patient.pk) for table, column in (
            ('usuarios_antecedente', 'paciente_id'),
            ('usuarios_atencion', 'paciente_id'),
            ('usuarios_patientdeclaration', 'patient_id'),
            ('usuarios_patienthospitallink', 'patient_id'),
            ('usuarios_medicalaccessgrant', 'patient_id'),
        ))
    with connection.cursor() as cursor:
        mobile_history = False
        for table, column, identifier in dependent_rows:
            cursor.execute(f'SELECT 1 FROM {table} WHERE {column} = %s LIMIT 1', [identifier])
            if cursor.fetchone():
                mobile_history = True
                break
    has_history = (
        perfil.rol == 'medico'
        or mobile_history
        or ClinicalResource.objects.filter(source_user_subject__in=subjects).exists()
        or ClinicalAuditEvent.objects.filter(actor_subject__in=subjects).exists()
        or HospitalCatalogRecord.objects.filter(account_id=cuenta.pk).exists()
        or LogEntry.objects.filter(user_id=cuenta.pk).exists()
        or Cita.objects.filter(Q(paciente=nombre) | Q(medico=nombre)).exists()
    )
    if has_history:
        cuenta.is_active = False
        cuenta.save(update_fields=['is_active'])
        return JsonResponse({'resultado': 'desactivada', 'cuenta': {
            'id': perfil.pk, 'estado': 'Inactiva'}})
    try:
        with transaction.atomic():
            cuenta.delete()
    except (ProtectedError, IntegrityError):
        cuenta.is_active = False
        cuenta.save(update_fields=['is_active'])
        return JsonResponse({'resultado': 'desactivada', 'cuenta': {
            'id': perfil.pk, 'estado': 'Inactiva'}})
    return JsonResponse({'resultado': 'eliminada', 'id': cuenta_id})
