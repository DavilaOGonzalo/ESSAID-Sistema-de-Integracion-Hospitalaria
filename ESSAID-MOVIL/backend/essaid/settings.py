import os
import json
from pathlib import Path
from django.core.exceptions import ImproperlyConfigured

from datetime import timedelta

BASE_DIR = Path(__file__).resolve().parent.parent

# Reuse the provisioned local identity configuration when runserver is launched
# directly from the IDE, as well as through start-local-essaid.ps1.
_local_identity = BASE_DIR.parent.parent / '.local-runtime' / 'federation-env.json'
if os.getenv('DEBUG', 'true').lower() == 'true' and _local_identity.is_file():
    for _name, _value in json.loads(_local_identity.read_text(encoding='utf-8-sig')).items():
        if _name.startswith(('KEYCLOAK_', 'ESSAID_', 'HOSPITAL_')):
            os.environ.setdefault(_name, str(_value))

SECRET_KEY = os.getenv("SECRET_KEY", "django-insecure-local-development-only")
DEBUG = os.getenv("DEBUG", "true").lower() == "true"
if not DEBUG and (
    "SECRET_KEY" not in os.environ
    or SECRET_KEY == "django-insecure-local-development-only"
    or SECRET_KEY == "replace-with-a-long-random-secret"
):
    raise RuntimeError("Set a unique SECRET_KEY when DEBUG is false.")
_render_hostname = os.getenv("RENDER_EXTERNAL_HOSTNAME", "").strip()
_default_allowed_hosts = (
    "localhost,127.0.0.1,10.0.2.2,10.68.49.24,testserver"
    if DEBUG
    else (_render_hostname or "localhost,127.0.0.1")
)
ALLOWED_HOSTS = [
    host.strip()
    for host in os.getenv(
        "ALLOWED_HOSTS",
        _default_allowed_hosts,
    ).split(",")
    if host.strip()
]
if not DEBUG:
    SECURE_PROXY_SSL_HEADER = ("HTTP_X_FORWARDED_PROTO", "https")
    SECURE_SSL_REDIRECT = True
    SECURE_HSTS_SECONDS = int(os.getenv("SECURE_HSTS_SECONDS", "31536000"))
    SECURE_HSTS_INCLUDE_SUBDOMAINS = os.getenv(
        "SECURE_HSTS_INCLUDE_SUBDOMAINS", "false"
    ).lower() == "true"
    SECURE_HSTS_PRELOAD = os.getenv("SECURE_HSTS_PRELOAD", "false").lower() == "true"
    SESSION_COOKIE_SECURE = True
    CSRF_COOKIE_SECURE = True

INSTALLED_APPS = [
    "django.contrib.admin",
    "django.contrib.auth",
    "django.contrib.contenttypes",
    "django.contrib.sessions",
    "django.contrib.messages",
    "django.contrib.staticfiles",
    "rest_framework",
    "rest_framework_simplejwt.token_blacklist",
    "usuarios.apps.UsuariosConfig",
    "api.apps.ApiConfig",
]

MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware",
    "whitenoise.middleware.WhiteNoiseMiddleware",
    "django.contrib.sessions.middleware.SessionMiddleware",
    "django.middleware.common.CommonMiddleware",
    "django.middleware.csrf.CsrfViewMiddleware",
    "django.contrib.auth.middleware.AuthenticationMiddleware",
    "django.contrib.messages.middleware.MessageMiddleware",
    "django.middleware.clickjacking.XFrameOptionsMiddleware",
]

ROOT_URLCONF = "essaid.urls"

TEMPLATES = [
    {
        "BACKEND": "django.template.backends.django.DjangoTemplates",
        "DIRS": [],
        "APP_DIRS": True,
        "OPTIONS": {
            "context_processors": [
                "django.template.context_processors.request",
                "django.contrib.auth.context_processors.auth",
                "django.contrib.messages.context_processors.messages",
            ],
        },
    },
]

WSGI_APPLICATION = "essaid.wsgi.application"
ASGI_APPLICATION = "essaid.asgi.application"

DB_ENGINE = os.getenv("DB_ENGINE", "sqlite").lower()
if DB_ENGINE in {"postgres", "postgresql"}:
    DATABASES = {
        "default": {
            "ENGINE": "django.db.backends.postgresql",
            "NAME": os.getenv("DB_NAME", "postgres"),
            "USER": os.getenv("DB_USER", ""),
            "PASSWORD": os.getenv("DB_PASSWORD", ""),
            "HOST": os.getenv("DB_HOST", ""),
            "PORT": os.getenv("DB_PORT", "5432"),
            "CONN_MAX_AGE": int(os.getenv("DB_CONN_MAX_AGE", "60")),
            "OPTIONS": {"sslmode": os.getenv("DB_SSLMODE", "require")},
        }
    }
    if not all(DATABASES["default"][key] for key in ("NAME", "USER", "PASSWORD", "HOST")):
        raise ImproperlyConfigured("PostgreSQL requires DB_NAME, DB_USER, DB_PASSWORD and DB_HOST.")
elif DB_ENGINE in {"mysql", "mariadb"}:
    DATABASES = {
        "default": {
            "ENGINE": "django.db.backends.mysql",
            "NAME": os.getenv("DB_NAME", "bd_essaid_central"),
            "USER": os.getenv("DB_USER", ""),
            "PASSWORD": os.getenv("DB_PASSWORD", ""),
            "HOST": os.getenv("DB_HOST", "127.0.0.1"),
            "PORT": os.getenv("DB_PORT", "3306"),
            "OPTIONS": {"charset": "utf8mb4"},
        }
    }
elif DB_ENGINE == "sqlite":
    DATABASES = {
        "default": {
            "ENGINE": "django.db.backends.sqlite3",
            "NAME": os.getenv("DB_NAME", str(BASE_DIR / "db.sqlite3")),
        }
    }
else:
    raise ImproperlyConfigured(f"Unsupported DB_ENGINE: {DB_ENGINE!r}. Use sqlite, mysql or postgresql.")

AUTH_PASSWORD_VALIDATORS = [
    {"NAME": "django.contrib.auth.password_validation.UserAttributeSimilarityValidator"},
    {"NAME": "django.contrib.auth.password_validation.MinimumLengthValidator"},
    {"NAME": "django.contrib.auth.password_validation.CommonPasswordValidator"},
    {"NAME": "django.contrib.auth.password_validation.NumericPasswordValidator"},
]

LANGUAGE_CODE = "es-pe"
TIME_ZONE = "America/Lima"
USE_I18N = True
USE_TZ = True
STATIC_URL = "static/"
STATIC_ROOT = BASE_DIR / "staticfiles"
STORAGES = {
    "default": {"BACKEND": "django.core.files.storage.FileSystemStorage"},
    "staticfiles": {
        "BACKEND": "whitenoise.storage.CompressedManifestStaticFilesStorage"
    },
}
DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"

# ── Validación de arranque: parámetros críticos de federación ─────────────────────
FEDERATION_REQUIRED = {
    "KEYCLOAK_ISSUER_URI": "URL del emisor Keycloak (ej: http://localhost:8080/realms/essaid)",
    "KEYCLOAK_JWK_SET_URI": "URI JWK Set de Keycloak (ej: http://localhost:8080/realms/essaid/protocol/openid-connect/certs)",
    "ESSAID_MOBILE_CLIENT_ID": "Client ID de la app móvil (ej: essaid-android)",
    "ESSAID_MOBILE_CLIENT_SECRET": "Client Secret de la app móvil",
    "ESSAID_CENTRAL_API_URL": "URL de la API central (ej: http://127.0.0.1:8000)",
    "ESSAID_IDENTITY_API_URL": "URL de la API de identidad (ej: http://127.0.0.1:8001)",
    "ESSAID_PROVISIONER_CLIENT_ID": "Client ID del provisioner (local-runtime/federation-env.json)",
    "ESSAID_PROVISIONER_CLIENT_SECRET": "Client Secret del provisioner (local-runtime/federation-env.json)",
}
if not DEBUG:
    missing = [key for key, desc in FEDERATION_REQUIRED.items() if not os.getenv(key)]
    if missing:
        names = ", ".join(FEDERATION_REQUIRED[key] for key in missing)
        raise RuntimeError(
            "Federación no configurada para modo producción. Faltan variables de entorno: " + names +
            "\nEstas variables son obligatorias cuando DEBUG=false."
        )
else:
    # En modo desarrollo, solo advertimos si faltan las críticas
    missing = [key for key, desc in FEDERATION_REQUIRED.items() if not os.getenv(key)]
    if missing:
        import warnings
        names = ", ".join(FEDERATION_REQUIRED[key] for key in missing)
        warnings.warn(
            "Federación con variables de entorno incompletas (" + names + "). "
            "Algunos flujos OIDC/Keycloak pueden no funcionar hasta configurarlas en "
            ".local-runtime/federation-env.json o el entorno del sistema.",
            stacklevel=2,
        )

REST_FRAMEWORK = {
    "DEFAULT_AUTHENTICATION_CLASSES": [
        "api.keycloak_authentication.HybridMobileAuthentication",
        "rest_framework_simplejwt.authentication.JWTAuthentication",
        "rest_framework.authentication.SessionAuthentication",
    ],
    "DEFAULT_PERMISSION_CLASSES": [
        "rest_framework.permissions.IsAuthenticated",
    ],
    "DEFAULT_PAGINATION_CLASS": "rest_framework.pagination.PageNumberPagination",
    "PAGE_SIZE": 20,
}

SIMPLE_JWT = {
    "ACCESS_TOKEN_LIFETIME": timedelta(minutes=10),
    "REFRESH_TOKEN_LIFETIME": timedelta(days=1),
    "AUTH_HEADER_TYPES": ("Bearer",),
    "ROTATE_REFRESH_TOKENS": True,
    "BLACKLIST_AFTER_ROTATION": True,
}

# REST integration through per-audience Keycloak token exchange.
KEYCLOAK_ISSUER_URI = os.getenv("KEYCLOAK_ISSUER_URI", "")
KEYCLOAK_JWK_SET_URI = os.getenv("KEYCLOAK_JWK_SET_URI", "")
ESSAID_MOBILE_AUDIENCE = os.getenv("ESSAID_MOBILE_AUDIENCE", "")
ESSAID_ANDROID_CLIENT_ID = os.getenv("ESSAID_ANDROID_CLIENT_ID", "")
ESSAID_MOBILE_CLIENT_ID = os.getenv("ESSAID_MOBILE_CLIENT_ID", "")
ESSAID_MOBILE_CLIENT_SECRET = os.getenv("ESSAID_MOBILE_CLIENT_SECRET", "")
ESSAID_PROVISIONER_CLIENT_ID = os.getenv('ESSAID_PROVISIONER_CLIENT_ID','essaid-identity-provisioner')
ESSAID_PROVISIONER_CLIENT_SECRET = os.getenv('ESSAID_PROVISIONER_CLIENT_SECRET','')
ESSAID_ASSERTION_KEY_PATH = os.getenv('ESSAID_ASSERTION_KEY_PATH','')
ESSAID_ASSERTION_ISSUER = os.getenv('ESSAID_ASSERTION_ISSUER','http://127.0.0.1:8001/identity')
ESSAID_CENTRAL_AUDIENCE = os.getenv("ESSAID_CENTRAL_AUDIENCE", "essaid-central-api")
ESSAID_CENTRAL_API_URL = os.getenv("ESSAID_CENTRAL_API_URL", "")
HOSPITAL_1_API_URL = os.getenv("HOSPITAL_1_API_URL", "")
HOSPITAL_2_API_URL = os.getenv("HOSPITAL_2_API_URL", "")
HOSPITAL_3_API_URL = os.getenv("HOSPITAL_3_API_URL", "")
HOSPITAL_CONNECT_TIMEOUT = float(os.getenv("HOSPITAL_CONNECT_TIMEOUT", "2"))
HOSPITAL_READ_TIMEOUT = float(os.getenv("HOSPITAL_READ_TIMEOUT", "30"))
