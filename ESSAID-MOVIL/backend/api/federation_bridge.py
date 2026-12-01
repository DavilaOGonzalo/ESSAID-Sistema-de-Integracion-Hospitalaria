"""RFC 7523 bridge: verify ESSAID locally, assert identity to Keycloak, then downscope per API."""
import json, time, uuid
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.parse import urlencode, quote
from urllib.error import HTTPError, URLError
import jwt
from django.conf import settings
from django.contrib.auth import get_user_model
from django.core.cache import cache
from django.db import transaction
from rest_framework.response import Response
from rest_framework.permissions import AllowAny
from rest_framework.views import APIView
from rest_framework.authentication import BaseAuthentication
from rest_framework.exceptions import AuthenticationFailed, APIException
from rest_framework_simplejwt.authentication import JWTAuthentication
from usuarios.models import FederatedIdentityBinding, Usuario


class FederationUnavailable(APIException):
    status_code=503
    default_detail='El proveedor de identidad federada no está disponible o no está configurado.'


def request_json(url, method='GET', payload=None, token=None, form=False):
    headers={'Accept':'application/json','Content-Type':'application/x-www-form-urlencoded' if form else 'application/json'}
    if token:headers['Authorization']='Bearer '+token
    body=(urlencode(payload).encode() if form else json.dumps(payload).encode()) if payload is not None else None
    try:
        with urlopen(Request(url,data=body,headers=headers,method=method),timeout=5) as r:
            content=r.read(2_000_000)
            return json.loads(content) if content else None
    except (HTTPError,URLError,TimeoutError,ValueError) as e:
        import logging
        logging.getLogger(__name__).warning('Federation request failed: HTTP %s',getattr(e,'code','unavailable'))
        raise FederationUnavailable() from e


def signing_key():
    path=getattr(settings,'ESSAID_ASSERTION_KEY_PATH','')
    if not path:raise FederationUnavailable()
    return Path(path).read_bytes()


class AssertionJWKS(APIView):
    authentication_classes=()
    permission_classes=(AllowAny,)
    def get(self, request):
        from cryptography.hazmat.primitives.serialization import load_pem_private_key
        try:key=load_pem_private_key(signing_key(),password=None)
        except (ValueError,OSError,FederationUnavailable):return Response({'keys':[]},status=503)
        public=json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(key.public_key()))
        public.update(kid='essaid-assertion-v1',use='sig',alg='RS256')
        return Response({'keys':[public]})


def ensure_binding(user):
    # Keep Keycloak user creation and the local binding row atomic per account.
    # This also serializes callers that are not going through federated_token().
    with transaction.atomic():
        locked_user=get_user_model().objects.select_for_update().filter(pk=user.pk,is_active=True).first()
        if not locked_user:raise AuthenticationFailed('La identidad clínica local no está activa.')
        return _ensure_binding_locked(locked_user)


def _ensure_binding_locked(user):
    profile=Usuario.objects.filter(cuenta=user).first()
    if not user.is_active or (not user.is_superuser and (not profile or profile.rol not in ('paciente','medico'))):
        raise AuthenticationFailed('La identidad clínica local no está activa.')
    issuer=settings.KEYCLOAK_ISSUER_URI.rstrip('/')
    if '/realms/' not in issuer or not issuer.rsplit('/',1)[-1]:raise FederationUnavailable()
    root=issuer.split('/realms/')[0]
    realm=issuer.rsplit('/',1)[1]
    client=settings.ESSAID_PROVISIONER_CLIENT_ID; secret=settings.ESSAID_PROVISIONER_CLIENT_SECRET
    if not all((issuer,client,secret)):raise FederationUnavailable()
    service=request_json(issuer+'/protocol/openid-connect/token','POST',{
        'grant_type':'client_credentials','client_id':client,'client_secret':secret,'scope':'kc-admin-api'},form=True)['access_token']
    base=root+'/admin/realms/'+quote(realm,safe='')
    binding=FederatedIdentityBinding.objects.filter(account=user,issuer=issuer).first()
    # Stable account identifier, never email matching. Keycloak holds no user password.
    username='essaid-account-'+str(user.pk)
    users=request_json(base+'/users?username='+quote(username)+'&exact=true',token=service)
    if len(users)>1:raise AuthenticationFailed('Vinculación federada ambigua.')
    if binding:
        representation=request_json(base+'/users/'+quote(binding.subject,safe=''),token=service)
        if representation.get('attributes',{}).get('essaidAccountId') != [str(user.pk)]:
            raise AuthenticationFailed('La vinculación federada no corresponde a la cuenta local.')
        subject=binding.subject
    else:
        if not users:
            request_json(base+'/users','POST',{'username':username,'enabled':True,
                'attributes':{'essaidAccountId':[str(user.pk)]},'credentials':[],
                'federatedIdentities':[{'identityProvider':'essaid-identity','userId':str(user.pk),'userName':username}]},service)
            users=request_json(base+'/users?username='+username+'&exact=true',token=service)
        if len(users)==1 and users[0].get('attributes',{}).get('essaidAccountId') is None:
            links=request_json(base+'/users/'+users[0]['id']+'/federated-identity',token=service)
            if any(x.get('identityProvider')=='essaid-identity' and x.get('userId')==str(user.pk) for x in links):
                request_json(base+'/users/'+users[0]['id'],'PUT',{'attributes':{'essaidAccountId':[str(user.pk)]}},service)
                users=request_json(base+'/users?username='+username+'&exact=true',token=service)
        if len(users)!=1 or users[0].get('attributes',{}).get('essaidAccountId') != [str(user.pk)]:
            raise AuthenticationFailed('Vinculación federada inválida.')
        subject=users[0]['id']
        binding,_=FederatedIdentityBinding.objects.get_or_create(account=user,issuer=issuer,
            defaults={'subject':subject,'verified_by':user,'verification_reference':'trusted-rfc7523-provisioning'})
        if binding.subject!=subject:raise AuthenticationFailed('Conflicto de identidad federada.')
    assigned=request_json(base+'/users/'+subject+'/role-mappings/realm',token=service)
    expected='ADMIN_HOSPITAL' if user.is_superuser else {'paciente':'PACIENTE','medico':'MEDICO'}[profile.rol]
    wanted={expected,'ADMIN'} if user.is_superuser else {expected}
    remove=[role for role in assigned if role['name'] in ('PACIENTE','MEDICO','ADMIN','ADMIN_HOSPITAL') and role['name'] not in wanted]
    if remove:request_json(base+'/users/'+subject+'/role-mappings/realm','DELETE',remove,service)
    for required in wanted - {x['name'] for x in assigned}:
        role=request_json(base+'/roles/'+required,token=service)
        request_json(base+'/users/'+subject+'/role-mappings/realm','POST',[role],service)
    return binding,expected


def federated_token(user):
    # Cache only short-lived provider tokens; caller authentication and local account state are always revalidated.
    profile=Usuario.objects.filter(cuenta=user).first()
    if not user.is_active or (not profile and not user.is_superuser):raise AuthenticationFailed('Cuenta no activa.')
    key='fed-user:'+str(user.pk)+':'+('hospital-admin' if user.is_superuser else profile.rol)
    cached=cache.get(key)
    if cached:return cached
    # Several API calls may miss the short-lived token cache together. The
    # ensure_binding() row lock prevents duplicate first-time Keycloak creation.
    binding,role=ensure_binding(user)
    now=int(time.time())
    issuer=settings.KEYCLOAK_ISSUER_URI.rstrip('/')
    assertion=jwt.encode({'iss':settings.ESSAID_ASSERTION_ISSUER,'sub':str(user.pk),
        'aud':issuer,'iat':now,'nbf':now,'exp':now+120,'jti':str(uuid.uuid4())},signing_key(),algorithm='RS256',headers={'kid':'essaid-assertion-v1'})
    result=request_json(issuer+'/protocol/openid-connect/token','POST',{
        'client_id':settings.ESSAID_MOBILE_CLIENT_ID,'client_secret':settings.ESSAID_MOBILE_CLIENT_SECRET,
        'grant_type':'urn:ietf:params:oauth:grant-type:jwt-bearer','assertion':assertion,
        'scope':'openid profile roles'},form=True)
    token=result.get('access_token')
    try:
        signing=jwt.PyJWKClient(settings.KEYCLOAK_JWK_SET_URI).get_signing_key_from_jwt(token)
        claims=jwt.decode(token,signing.key,algorithms=['RS256'],issuer=issuer,audience=settings.ESSAID_MOBILE_AUDIENCE,
            options={'require':['exp','iss','aud','sub']})
        if claims['sub']!=binding.subject or claims.get('azp')!=settings.ESSAID_MOBILE_CLIENT_ID or role not in claims.get('realm_access',{}).get('roles',[]):
            raise ValueError()
    except (ValueError,jwt.PyJWTError) as e:raise AuthenticationFailed('Respuesta federada inválida.') from e
    cache.set(key,(token,claims),min(60,max(1,claims['exp']-int(time.time())-10)))
    return token,claims


class IntegratedUserAuthentication(BaseAuthentication):
    def authenticate(self, request):
        from .keycloak_authentication import HybridMobileAuthentication
        oidc=HybridMobileAuthentication().authenticate(request)
        if oidc:return oidc
        local=JWTAuthentication().authenticate(request)
        if local is None:return None
        user,_=local
        _,claims=federated_token(user)
        return user,claims

    def authenticate_header(self, request):return 'Bearer'


def exchange_subject_token(raw,subject):
    # Raw local JWTs are never sent to hospital APIs or blindly forwarded to Keycloak.
    try:
        from rest_framework_simplejwt.tokens import AccessToken
        from django.contrib.auth import get_user_model
        local=AccessToken(raw)
        user=get_user_model().objects.get(pk=local['user_id'],is_active=True)
    except Exception:
        return raw
    token,claims=federated_token(user)
    if claims['sub']!=subject:raise AuthenticationFailed('Sujeto federado no coincide.')
    return token
