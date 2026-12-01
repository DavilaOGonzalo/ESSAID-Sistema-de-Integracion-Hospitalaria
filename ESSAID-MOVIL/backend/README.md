# EssAid backend

## Registro de pacientes

Android registra mediante `POST /api/auth/register/` (JSON). Django crea en una sola transacción en `bd_essaid_central` la cuenta (`auth_user`), el perfil ESSAID (`usuarios_usuario`) y el perfil paciente (`usuarios_paciente`). El endpoint devuelve `201` solo tras confirmar la transacción, `400` por validación y `409` por duplicados. Desde el emulador se usa `http://10.0.2.2:8001/api/auth/register/`. El login SimpleJWT (`POST /api/auth/token/`) autentica esa misma cuenta.

La cuenta y ambos perfiles aparecen en Django Admin de esta API. `ESSAID-ADMIN` comparte `bd_essaid_central` y gestiona las cuentas por la API protegida `/api/identity/admin/`. El panel requiere un superusuario activo. La federación hospitalaria continúa requiriendo Keycloak y tokens delegados apropiados para cada hospital.

La migración aditiva `usuarios.0003_registration_identity_consent` añade campos opcionales de documento y aceptación de consentimientos y conserva los datos existentes. Se aplicó tras respaldar y comparar las tablas. No importes copias SQL archivadas sobre la base activa.

Backend Django REST Framework for the medical mobile workflows. It provides
JWT authentication for mobile clients and keeps Django session authentication
enabled for browser/admin workflows.

## Local setup

Use Python 3.14.4 for the FHIR/Pydantic wheels. From the project root, prepare
the shared environment with:

```powershell
.\tools\setup-python-environment.ps1
..\.venv-qa314\Scripts\python.exe manage.py test
```

To run the mobile API against the existing XAMPP database, use the local
launcher. It asks for the MySQL username and masked password, checks the
connection without changing the schema, then starts Django on loopback port
8001 for Android emulator access:

```powershell
.\run-local-mysql.ps1
```

By default, local development and tests use SQLite. For MariaDB, copy
`.env.example` values into the process environment and set `DB_ENGINE=mysql`,
`DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_HOST`, and `DB_PORT`. Install/import
the SQL dump into that database before applying the new medical-record
migration. Never use the example secret or `DEBUG=true` in production.
For the Supabase/PostgreSQL deployment, set `DB_ENGINE=postgresql` and provide
the project Session Pooler host, port, username, database, and password as
private server environment variables. `DB_SSLMODE=require` is the default. Do
not expose these values through `VITE_*` variables or Android BuildConfig.
`ESSAID-ADMIN` owns shared profile-schema migrations; apply its migrations first,
then apply the mobile `api` migrations. The shared profile migration is
additive and checks existing columns/tables so the MySQL-to-PostgreSQL data
conversion can preserve the original records.
The settings module does not automatically load a `.env` file: exporting these
variables in the same PowerShell session that starts Django is required. For
the Android Studio emulator, the debug default accepts the host alias
`10.0.2.2`; the app's default backend URL is `http://10.0.2.2:8001`. Set
`ALLOWED_HOSTS` explicitly if the backend uses another local hostname, and keep
the server bound to loopback for local development. Port 8000 is occupied in
this workspace by the central Django application, so the mobile API uses 8001.
The launcher does not run migrations or create users. Use a MySQL account that
already has the required access; do not put its password in source or shell
history.
The deployment check also recommends HSTS for subdomains/preload; set those
options to `true` only when every affected hostname is served exclusively over
HTTPS.

The integrated local environment uses `bd_essaid_central`; the three hospital
APIs use their own official hospital databases. The obsolete SQL fixture with
fictional accounts and patient profiles has been removed from the application
source. The original file is kept only in the local recovery backup created
before removal. Do not import that archived fixture into an active database.

Tests use isolated Django test databases and generated test fixtures. Never
use fictional clinical facts as patient history.

## Authentication and authorization

- `POST /api/auth/token/` accepts an email and password and returns access and
  refresh JWTs.
- `POST /api/auth/token/refresh/` exchanges a refresh token for a new access
  token.
- Mobile API requests use `Authorization: Bearer <access>`.
- Django session authentication remains enabled.
- Patient reads require an active Django account, linked `rol="medico"` profile,
  linked `Medico` row, and `paciente.leer`.
- Creating an attention requires the same active medical profile and
  `paciente.editar`. The authenticated medical profile is assigned server-side.

See [API_CONTRACT.md](API_CONTRACT.md) for request/response details.

## Reservas hospitalarias mediante delegación Keycloak

El paciente puede consultar disponibilidad en `GET /api/paciente/hospitales/{HOSPITAL-1|HOSPITAL-2|HOSPITAL-3}/servicios/{serviceCode}/disponibilidad/?desde=YYYY-MM-DD&hasta=YYYY-MM-DD`, reservar en `POST /api/paciente/hospitales/{hospital}/citas/reservas/` y cancelar en `POST /api/paciente/hospitales/{hospital}/citas/{appointmentId}/cancelar/`. Estas rutas requieren JWT Keycloak (no el JWT local SimpleJWT), rol PACIENTE y token exchange hacia la audiencia hospitalaria con scopes `patient:read` o `booking:reserve`. El cuerpo de reserva admite `scheduleId`, `serviceCode`, `startAt`, `operationRef` y `authorizationId` opcional; la API hospitalaria vuelve a validar la identidad y el derecho clínico.

La reserva ejecuta un POST REST al hospital seleccionado y sincroniza Patient y Appointment validados como FHIR R4B a Django central cuando la central está disponible. Respuesta de ejemplo: `{"sourceHospital":"HOSPITAL-1","status":"RESERVED","appointment":{"id":12,"status":"RESERVADA_TEMPORALMENTE"},"centralSync":"STORED"}`. Si el hospital devuelve timeout/no disponibilidad, la API responde estado 503 con código seguro; si el hospital reservó pero central no está disponible, indica `centralSync: PENDING` sin ocultar que la reserva hospitalaria sí ocurrió. La consulta federada posterior intenta leer y sincronizar el expediente completo.

La API de cancelación valida la pertenencia a la cita en el hospital. El listado de citas para Android se obtiene de los recursos Appointment almacenados por `GET /api/paciente/expediente-hospitales/`, sujeto a identidad; si un hospital no responde se pueden devolver registros centrales previos para ese mismo usuario. Para modalidad UPFRONT, el backend ofrece `POST /api/paciente/hospitales/{hospital}/citas/{appointmentId}/pagos/simular/` con `operationRef`; la API hospitalaria fija monto y moneda desde su servicio y confirma solo el pago simulado aprobado. No captura tarjetas ni contacta una pasarela real.

Esta fase añadió validación real con `fhir.resources` para Appointment y Consent. La suite móvil ejecutó 30 pruebas en la verificación más reciente; las llamadas a servicios externos se validan mediante pruebas del cliente y no equivalen a un entorno real Keycloak/hospital.

## Catálogo y directorio hospitalario en Android

`GET /api/paciente/hospitales/` devuelve los tres códigos configurados y disponibilidad según una consulta REST actual al catálogo de cada hospital. `GET /api/paciente/hospitales/{hospital}/servicios/` obtiene el catálogo propio de ese hospital usando una delegación Keycloak `patient:read`. Las respuestas no inventan direcciones, teléfonos ni nombres institucionales ausentes; los errores parciales se muestran como indisponibilidad. Ambas rutas requieren identidad Keycloak de paciente o médico.

Las modalidades están separadas: `UPFRONT` usa pago simulado; `IN_PERSON` y `POST_SERVICE` se confirman mediante `booking:confirm` delegado y el pago queda fuera del flujo de reserva; `INSURANCE` permanece pendiente de revisión de cobertura. No hay gateway sandbox ni integración con aseguradoras implementados.
