from dataclasses import dataclass
from functools import lru_cache

import jwt
from django.conf import settings
from django.contrib.auth import get_user_model
from rest_framework.authentication import BaseAuthentication, get_authorization_header
from rest_framework.exceptions import AuthenticationFailed
from usuarios.models import FederatedIdentityBinding


@dataclass
class KeycloakUser:
    subject: str
    claims: dict
    is_authenticated: bool = True
    is_anonymous: bool = False

    @property
    def username(self):
        return self.subject


class KeycloakUserAuthentication(BaseAuthentication):
    """Authenticate user access tokens issued by ESSAID Keycloak."""

    def authenticate(self, request):
        parts = get_authorization_header(request).split()
        if not parts:
            return None
        if len(parts) != 2 or parts[0].lower() != b"bearer":
            raise AuthenticationFailed("Token Bearer inválido.")

        issuer = getattr(settings, "KEYCLOAK_ISSUER_URI", "")
        jwks_url = getattr(settings, "KEYCLOAK_JWK_SET_URI", "")
        audience = getattr(settings, "ESSAID_MOBILE_AUDIENCE", "")
        android_client = getattr(settings, "ESSAID_ANDROID_CLIENT_ID", "")
        backend_client = getattr(settings, "ESSAID_MOBILE_CLIENT_ID", "")
        if not all((issuer, jwks_url, audience, android_client, backend_client)):
            raise AuthenticationFailed("La autenticación centralizada no está configurada.")
        try:
            token = parts[1].decode("ascii")
            key = _jwks_client(jwks_url).get_signing_key_from_jwt(token)
            claims = jwt.decode(
                token,
                key.key,
                algorithms=["RS256"],
                issuer=issuer,
                audience=audience,
                options={"require": ["exp", "iss", "sub", "aud"]},
            )
        except (jwt.PyJWTError, UnicodeDecodeError, ValueError) as error:
            raise AuthenticationFailed("Token de usuario inválido o vencido.") from error

        client = claims.get("azp") or claims.get("client_id")
        if client != android_client:
            raise AuthenticationFailed("Cliente móvil no permitido.")
        audiences = claims.get("aud", [])
        audiences = {audiences} if isinstance(audiences, str) else set(audiences)
        if audience not in audiences or backend_client not in audiences:
            raise AuthenticationFailed("El token no está dirigido al backend móvil.")
        binding = FederatedIdentityBinding.objects.select_related('account').filter(issuer=issuer, subject=claims['sub']).first()
        user = binding.account if binding else None
        if not user or not user.is_active:
            raise AuthenticationFailed("La identidad no tiene una vinculación verificada con una cuenta ESSAID activa.")
        try:
            profile = user.perfil_essaid
        except Exception as error:
            raise AuthenticationFailed("La cuenta móvil no tiene un perfil ESSAID vinculado.") from error
        claim_roles = claims.get("roles", [])
        roles = {str(role).upper() for role in claim_roles} if isinstance(claim_roles, list) else set()
        realm_access = claims.get("realm_access", {})
        if isinstance(realm_access, dict) and isinstance(realm_access.get("roles"), list):
            roles.update(str(role).upper() for role in realm_access["roles"])
        expected_role = {"paciente": "PACIENTE", "medico": "MEDICO", "admin": "ADMIN"}.get(profile.rol.lower())
        if not expected_role or expected_role not in roles:
            raise AuthenticationFailed("El rol de Keycloak no coincide con el perfil ESSAID.")
        return user, claims

    def authenticate_header(self, request):
        return "Bearer"


@lru_cache(maxsize=4)
def _jwks_client(url):
    return jwt.PyJWKClient(url, cache_keys=True, lifespan=300)


class HybridMobileAuthentication(BaseAuthentication):
    """Route Keycloak JWTs to strict OIDC validation, preserving local SimpleJWT."""

    def authenticate(self, request):
        parts = get_authorization_header(request).split()
        if len(parts) != 2 or parts[0].lower() != b"bearer":
            return None
        try:
            unverified = jwt.decode(parts[1], options={"verify_signature": False, "verify_aud": False})
        except (jwt.PyJWTError, ValueError):
            return None
        issuer = getattr(settings, "KEYCLOAK_ISSUER_URI", "")
        if not issuer or unverified.get("iss") != issuer:
            return None
        return KeycloakUserAuthentication().authenticate(request)
