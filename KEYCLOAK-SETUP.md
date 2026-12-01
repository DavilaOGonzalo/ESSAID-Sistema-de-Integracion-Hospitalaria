# Configuración de Keycloak para ESSAID

Keycloak 26.8.2 está instalado y configurado únicamente dentro de `.local-runtime/keycloak`, con realm `essaid` en `http://127.0.0.1:8080`. La delegación real hacia un hospital se verificó el 26/11/2026. El estado actual del proceso debe comprobarse al reiniciar; iniciar con `start-local-keycloak.ps1`.

`tools/setup-local-keycloak.py` configura de forma idempotente el realm propiedad de este workspace. No sustituye realms ajenos. La configuración y secretos locales están en `.local-runtime/federation-env.json`, excluido de Git y cargado por los scripts de inicio. La clave RSA privada y contraseña de bootstrap permanecen en esa misma carpeta privada; no deben copiarse al APK.

## Realm y URLs

Crear o utilizar el realm `essaid`. Configurar en los backends:

```text
KEYCLOAK_ISSUER_URI=https://<host-identidad>/realms/essaid
KEYCLOAK_JWK_SET_URI=https://<host-identidad>/realms/essaid/protocol/openid-connect/certs
```

Usar HTTPS fuera del entorno local. No colocar secretos en el repositorio, APK, documentación ni logs.

## Clientes y audiencias

| ID | Tipo | Función |
|---|---|---|
| `essaid-android` | Público, Authorization Code + PKCE, opcional | La app tiene el cliente OIDC preparado, pero el aprovisionamiento local actual utiliza SimpleJWT y el puente de identidad. No se verificó login OIDC directo desde Android. |
| `essaid-mobile-backend` | Confidencial, sin password grant ni service account | Puente JWT Authorization Grant y solicitante de token exchange. Su secreto vive solo en el backend. |
| `essaid-identity-provisioner` | Confidencial, service account administrativo separado | Aprovisiona representaciones de identidad; scope opcional exacto `kc-admin-api`, con roles de gestión de usuarios. No obtiene expedientes. |
| `essaid-mobile-api` | Audiencia | API Django móvil; el token de usuario aceptado debe incluirla y `azp=essaid-android`. |
| `hospital-1-api`, `hospital-2-api`, `hospital-3-api` | Audiencias | Cada resource server Spring Boot valida solo su propia audiencia. |
| `essaid-central-api` | Audiencia | API central Django que recibe/especifica el scope FHIR y consultas clínicas. |

Configurar el cliente Android con scopes OIDC `openid profile email` y los roles requeridos. El inicio de sesión Android obtiene un token de usuario; la app no debe guardar un secreto de cliente.

## Roles, scopes y mapeo de identidad

Los proyectos hospitalarios aceptan roles `PACIENTE`, `MEDICO`, `ADMIN` y `ADMIN_HOSPITAL` en `roles` o `realm_access.roles`. Los catálogos administrativos exigen `ADMIN_HOSPITAL`; ningún rol administrativo concede lectura clínica. El puente deriva los roles del perfil canónico activo. La cuenta superusuario recibe los roles operativos `ADMIN` y `ADMIN_HOSPITAL`, sin convertirse en médico ni paciente. Las identidades se vinculan por un registro explícito de cuenta, emisor y sujeto; nunca se enlazan automáticamente por coincidencia de email. `ADMIN_CENTRAL` y `FINANCIERO` todavía no son roles funcionales en todos los módulos.

Scopes delegados usados por código:

- `patient:read`: lectura de perfil y recursos del paciente en una API hospitalaria.
- `clinical:write`: escritura clínica por un médico registrado y con relación asistencial vigente.
- `fhir:write`: ingestión FHIR en la API central.
- `clinical:read`: lectura del expediente central para el mismo sujeto autenticado.
- `booking:reserve`: reservar o cancelar una cita propia; `booking:confirm`: confirmar operaciones autorizadas del coordinador móvil.
- `booking:operations:read`: lectura de proyección operacional central (hospital, servicio, fecha, estado y referencia seudonimizada), sin permisos clínicos.

El claim `sub` debe tener una vinculación estable con el paciente. El backend consulta `/api/pacientes/me` y verifica sujeto y documento antes de activar el consentimiento hospitalario. Los registros heredados `user-ana` y `user-luis` se conservaron; no se reasignaron a cuentas nuevas. La cuenta técnica autorizada tiene registros ficticios propios, vinculados con su sujeto Keycloak real.

## Token exchange/delegación

La entrada local es el login SimpleJWT contra las cuentas existentes de `bd_essaid_central`. Antes de federar, Django verifica esa cuenta activa y firma una aserción RSA de corta duración, con `jti` de un solo uso, para el Identity Provider `essaid-identity` de Keycloak. JWT Authorization Grant obtiene la identidad vinculada sin enviar ni copiar la contraseña. Luego el backend solicita un token delegado por destino con `subject_token`, `audience` y scopes mínimos. La central y los hospitales no aceptan directamente el JWT local.

Habilitar el estándar token exchange V2 para el cliente confidencial y permitirle intercambiar tokens únicamente hacia los tres clientes de API hospitalaria y `essaid-central-api`. Configurar los permisos/policies de intercambio para restringir sujeto, cliente solicitante, audiencias y scopes. El token resultante tiene que conservar el `sub` del usuario, llevar la audiencia destino y `azp=essaid-mobile-backend`; para el hospital debe incluir `patient:read`, y para la central `fhir:write clinical:read`; para reservar debe incluir `booking:reserve` y, cuando la modalidad lo permita, `booking:confirm`. No otorgar scopes globales ni audiencias de todos los servicios a todos los clientes.

Los resource servers hospitalarios y central verifican independientemente emisor, firma, expiración, audiencia, cliente confiable y scopes. Además, las consultas clínicas limitan resultados al sujeto del JWT y el API hospitalario comprueba el propio paciente; administrador o médico no adquieren acceso clínico solo por su rol.

## Variables de entorno

Backend móvil Django (guardar en un `.env` local excluido de Git):

```text
KEYCLOAK_ISSUER_URI=https://<host-identidad>/realms/essaid
KEYCLOAK_JWK_SET_URI=https://<host-identidad>/realms/essaid/protocol/openid-connect/certs
ESSAID_MOBILE_AUDIENCE=essaid-mobile-api
ESSAID_ANDROID_CLIENT_ID=essaid-android
ESSAID_MOBILE_CLIENT_ID=essaid-mobile-backend
ESSAID_MOBILE_CLIENT_SECRET=<secreto-provisionado-fuera-del-repositorio>
ESSAID_CENTRAL_AUDIENCE=essaid-central-api
ESSAID_CENTRAL_API_URL=https://<host-central>
HOSPITAL_1_API_URL=https://<host-hospital-1>
HOSPITAL_2_API_URL=https://<host-hospital-2>
HOSPITAL_3_API_URL=https://<host-hospital-3>
HOSPITAL_CONNECT_TIMEOUT=2
HOSPITAL_READ_TIMEOUT=5
```

Aplicar issuer, JWK set URI y audiencia propia en cada proyecto hospitalario y central. Cada hospital configura `AUDIENCE=hospital-N-api` y `TRUSTED_CLIENT_ID=essaid-mobile-backend`. La central configura audiencia `essaid-central-api` y cliente permitido `essaid-mobile-backend`.

Android define propiedades Gradle locales/no versionadas:

```properties
essaid.apiBaseUrl=https://<host-backend-movil>
essaid.keycloakIssuer=https://<host-identidad>/realms/essaid
essaid.keycloakClientId=essaid-android
essaid.keycloakRedirectUri=com.essaid.user:/oauth2redirect
```

El redirect URI debe registrarse de forma exacta en Keycloak. El build debug permite HTTP local; el build release exige HTTPS.

## Prueba de configuración

1. Verificar discovery OIDC y JWKS del realm desde cada backend.
2. Iniciar sesión desde Android y comprobar que el access token tenga `iss`, `exp`, `sub`, audiencia `essaid-mobile-api` y `azp=essaid-android`.
3. Probar token exchange hacia una sola audiencia. Verificar firma, issuer, `sub` idéntico, `aud` destino, `azp=essaid-mobile-backend` y scopes mínimos.
4. Llamar `/api/pacientes/me` del hospital con ese token y confirmar que otro paciente no puede seleccionarse por URL.
5. Confirmar que la API central rechaza el token hospitalario y acepta únicamente el token para `essaid-central-api` con `fhir:write` o `clinical:read` según operación.
6. Probar tokens expirados, audiencia incorrecta, rol ausente y sujeto sin relación; deben rechazarse.

Ya se verificaron el puente de identidad, token exchange, tres vinculaciones y persistencia FHIR por REST en el entorno local. El recorrido completo de citas/pagos con los últimos cambios sigue pendiente. HTTP se limita al desarrollo local; configurar HTTPS, emisores accesibles desde cada servicio y secretos externos para desplegar fuera de este equipo. El Keycloak local usa su almacenamiento interno únicamente para identidad y configuración, sin convertirse en base médica.
# Keycloak local escucha en http://127.0.0.1:8180. El puerto 8080 puede estar
# reservado por Oracle TNS Listener en este equipo. setup-local-keycloak.py usa
# ESSAID_KEYCLOAK_BASE_URL si se requiere otro puerto.
