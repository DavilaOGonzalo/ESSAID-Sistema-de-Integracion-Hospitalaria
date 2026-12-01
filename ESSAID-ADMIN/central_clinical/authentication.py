from dataclasses import dataclass
from functools import lru_cache

try:
    import jwt
except ImportError:  # Keep the existing admin UI importable before optional service auth is installed.
    jwt = None
from django.conf import settings
from rest_framework.authentication import BaseAuthentication, get_authorization_header
from rest_framework.exceptions import AuthenticationFailed


@dataclass
class ServicePrincipal:
    subject: str
    client_id: str
    is_authenticated: bool = True
    is_anonymous: bool = False

    @property
    def is_staff(self):
        return False


class KeycloakServiceAuthentication(BaseAuthentication):
    def authenticate(self, request):
        parts = get_authorization_header(request).split()
        if not parts:
            return None
        if len(parts) != 2 or parts[0].lower() != b"bearer":
            raise AuthenticationFailed("Credenciales de servicio inválidas.")

        issuer = getattr(settings, "KEYCLOAK_ISSUER_URI", "")
        jwks_url = getattr(settings, "KEYCLOAK_JWK_SET_URI", "")
        audience = getattr(settings, "ESSAID_CENTRAL_AUDIENCE", "")
        allowed_client = getattr(settings, "ESSAID_MOBILE_CLIENT_ID", "")
        if jwt is None or not all((issuer, jwks_url, audience, allowed_client)):
            raise AuthenticationFailed("La autenticación de servicios no está configurada.")

        try:
            key = _jwks_client(jwks_url).get_signing_key_from_jwt(parts[1].decode("ascii"))
            claims = jwt.decode(
                parts[1], key.key, algorithms=["RS256"], issuer=issuer, audience=audience,
                options={"require": ["exp", "iss", "sub", "aud"]},
            )
        except (jwt.PyJWTError, UnicodeDecodeError, ValueError) as error:
            raise AuthenticationFailed("Token de servicio inválido o vencido.") from error

        client_id = claims.get("azp") or claims.get("client_id")
        if client_id != allowed_client:
            raise AuthenticationFailed("Cliente de servicio no permitido.")
        principal = ServicePrincipal(subject=str(claims["sub"]), client_id=client_id)
        return principal, claims

    def authenticate_header(self, request):
        return "Bearer"


@lru_cache(maxsize=4)
def _jwks_client(url):
    return jwt.PyJWKClient(url, cache_keys=True, lifespan=300)
