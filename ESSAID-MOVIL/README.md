# EssAid — Aplicación Android EssAid (HU-01 a MED-HU-06)

`GET /api/paciente/citas/` consulta las citas propias mediante
`/api/pacientes/me/citas` de cada hospital, con JWT delegado por audiencia.
Devuelve `{status, hospitals:[{sourceHospital,status,appointments}]}` y señala
disponibilidad parcial. La agenda hospitalaria es la fuente de verdad; esta
consulta operativa no depende de la sincronización FHIR del expediente clínico
ni concede acceso a diagnósticos. Android actualiza la lista tras reservar y
al pulsar “Mis citas”.

## Celular físico y emulador (red local)

Django móvil se inicia con `start-local-essaid.ps1` desde la carpeta superior y
escucha en `0.0.0.0:8001`. Admite `localhost`, `127.0.0.1`, `10.0.2.2` y la IP
actual de la laptop `10.68.49.24`. Si esta IP cambia, establece
`ESSAID_ALLOWED_HOSTS` antes de iniciar el script. La central permanece en
`127.0.0.1:8000`; el celular solo consulta el backend móvil.

La URL del APK se elige al compilar con `-Pessaid.apiBaseUrl=...`, sin editar
Kotlin. `essaid-emulador.apk` usa `http://10.0.2.2:8001` y
`essaid-celular-10.68.49.24.apk` usa `http://10.68.49.24:8001`.
Ambos son APK debug con HTTP para una red local confiable. El celular y la laptop
deben estar en la misma red, sin aislamiento entre dispositivos. Para otro equipo
o red se necesita un servicio HTTPS y su URL correspondiente.

El firewall de Windows está activo con perfil público. Desde una consola PowerShell
**Ejecutar como administrador**, crea la regla restringida a la subred actual:

```powershell
netsh advfirewall firewall add rule name="ESSAID móvil 8001 LAN" dir=in action=allow protocol=TCP localip=10.68.49.24 localport=8001 remoteip=10.68.49.0/24 profile=public enable=yes
```

La política de red puede impedir reglas locales; si ocurre, el administrador de
esa red debe permitir el puerto. Para comprobar el acceso desde el teléfono,
abre `http://10.68.49.24:8001/api/auth/token/` en su navegador: una respuesta
HTTP de Django (por ejemplo 405 para GET) confirma que llega al servidor.

El registro utiliza Retrofit con `POST /api/auth/register/`; la URL por defecto en emulador es `http://10.0.2.2:8001`. El backend guarda la cuenta y los perfiles en una sola transacción; el login SimpleJWT usa esa cuenta.

Aplicación Android desarrollada en Kotlin y Jetpack Compose para registro,
autenticación, perfil de paciente y flujos del profesional médico. El apartado
que se muestra depende del rol devuelto por el backend: médicos acceden a
búsqueda de pacientes y consulta de antecedentes; pacientes, a su propio perfil.

## Estado de integración

Actualizado el 26/11/2026: la aplicación usa exclusivamente los servicios reales;
los mocks se conservan como fixtures bajo `app/src/test`, fuera del APK.
El emulador consulta `http://10.0.2.2:8001`. Desde la carpeta superior,
`tools/setup-python-environment.ps1` prepara el entorno soportado por FHIR/Pydantic.
`start-local-essaid.ps1` conecta el backend a `bd_essaid_central` y levanta el worker
de sincronización. Las cuentas existentes se conservan; no se debe importar el
dump sobre una base activa para habilitar el login.

El login SimpleJWT local es la entrada de las cuentas canónicas. Para consultar
hospitales, el backend obtiene una identidad Keycloak vinculada y cambia el token
por una audiencia específica; nunca envía el JWT local directamente al hospital.
ADMIN administra esas mismas cuentas por REST. Consulta `../KEYCLOAK-SETUP.md`.

La app incluye consentimiento/vinculación, expediente FHIR, servicios, horarios,
reservas y pagos simulados; el médico dispone de agenda y escritura clínica en
el hospital responsable. Las declaraciones del paciente quedan separadas de los
hechos profesionales. La sesión se cifra mediante Android Keystore.
Registro/login/perfil se comprobaron desde el emulador. El 26/11/2026 se compiló
e instaló el APK con el nuevo diseño y se completó el login técnico desde Pixel_8.
La actualización reutiliza la clave debug original, sin desinstalar ni borrar datos.
Para repetir el inicio y actualización local, véase `../finish-local-integration.ps1`.

## Ejecutar pruebas y app

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

Para compilar contra el backend móvil y realm configurados, define valores
locales de Gradle (no guardes secretos en el proyecto):

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug `
  -Pessaid.useMockApi=false `
  -Pessaid.apiBaseUrl=https://backend-movil `
  -Pessaid.keycloakIssuer=https://identidad/realms/essaid `
  -Pessaid.keycloakClientId=essaid-android `
  -Pessaid.keycloakRedirectUri=com.essaid.user:/oauth2redirect
```

Las contraseñas no se guardan en preferencias ni bases de datos locales. La
sesión de autenticación permanece en memoria y el hash de contraseñas es
responsabilidad del backend.
# Base central unificada — 27/11/2026

El backend móvil se conecta a `bd_essaid_central`, compartida con Django Admin. Android y Web acceden por REST; las tres APIs hospitalarias usan `hospital_nacional_arzobispo_loayza`, `hospital_nacional_cayetano_heredia` y `hospital_nacional_dos_de_mayo`.

---

## Variables de entorno de federación (P1)

Para que los flujos Keycloak/OIDC y la federación funcionen correctamente, estas variables deben estar disponibles:

| Variable | Descripción | Origen |
|---|---|---|
| `KEYCLOAK_ISSUER_URI` | URL del emisor Keycloak (ej: `http://localhost:8080/realms/essaid`) | `.local-runtime/federation-env.json` o entorno del sistema |
| `KEYCLOAK_JWK_SET_URI` | URI del conjunto de claves JWK de Keycloak (ej: `http://localhost:8080/realms/essaid/protocol/openid-connect/certs`) | `.local-runtime/federation-env.json` |
| `ESSAID_MOBILE_CLIENT_ID` | Client ID de la app móvil (ej: `essaid-android`) | `.local-runtime/federation-env.json` |
| `ESSAID_MOBILE_CLIENT_SECRET` | Client Secret de la app móvil | `.local-runtime/federation-env.json` |
| `ESSAID_CENTRAL_API_URL` | URL de la API central (ej: `http://127.0.0.1:8000`) | `.local-runtime/federation-env.json` |
| `ESSAID_IDENTITY_API_URL` | URL de la API de identidad (ej: `http://127.0.0.1:8001`) | `.local-runtime/federation-env.json` |
| `ESSAID_PROVISIONER_CLIENT_ID` | Client ID del provisioner | `.local-runtime/federation-env.json` |
| `ESSAID_PROVISIONER_CLIENT_SECRET` | Client Secret del provisioner | `.local-runtime/federation-env.json` |

### Archivo de entorno local

Se recomienda crear `.local-runtime/federation-env.json` con el siguiente formato:

```json
{
  "KEYCLOAK_ISSUER_URI": "http://localhost:8080/realms/essaid",
  "KEYCLOAK_JWK_SET_URI": "http://localhost:8080/realms/essaid/protocol/openid-connect/certs",
  "ESSAID_MOBILE_CLIENT_ID": "essaid-android",
  "ESSAID_MOBILE_CLIENT_SECRET": "tu-client-secret-aqui",
  "ESSAID_CENTRAL_API_URL": "http://127.0.0.1:8000",
  "ESSAID_IDENTITY_API_URL": "http://127.0.0.1:8001",
  "ESSAID_PROVISIONER_CLIENT_ID": "essaid-provisioner",
  "ESSAID_PROVISIONER_CLIENT_SECRET": "tu-secret-provisioner"
}
```

El script `start-local-essaid.ps1` ya lee este archivo y carga las variables automáticamente.

---

Flujo de autenticación vigente:

1. **Login SimpleJWT local** (`POST /api/auth/token/`): Credenciales propias, tokens `access`/`refresh` de 10 min / 1 día.
2. **Login Keycloak opcional** (`/api/auth/identity/`): Valida token OIDC de Keycloak, verifica vinculación previa y emite par de tokens SimpleJWT para sesión nativa.
3. **Cambio obligatorio de contraseña temporal** (`POST /api/auth/medical-password/change/`): Responde `409` en login si `requires_change=true`, muestra modal en Android para rotar la clave y auto-loguea con la nueva contraseña.
4. **Refresh de sesión** (`/api/auth/token/refresh/`): SimpleJWT; `SessionVault.validToken()` renueva el `access_token` cada 30 s antes de expirar.
5. **Logout completo**: Cierra sesión en Keycloak (`End Session Endpoint`), limpia `SessionVault` (Keystore) y la sesión local; también revoca el refresh token de SimpleJWT.

Para entornos de producción (`DEBUG=false`), estas variables son obligatorias; en modo desarrollo se advierte si faltan.
