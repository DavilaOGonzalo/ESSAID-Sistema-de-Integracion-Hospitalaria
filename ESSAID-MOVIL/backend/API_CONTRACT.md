# Registro de paciente

Perfil propio: `GET /api/patient/profile/` devuelve objetos `personal` y `medical` reales; `PUT` permite únicamente `celular`, `contacto_emergencia_nombre` y `contacto_emergencia_telefono`. El paciente se obtiene de la cuenta autenticada, sin aceptar un identificador de paciente en la petición. Otros campos se rechazan con 403.

Gestión de identidad para el panel: `POST /api/identity/admin/login/` recibe `usuario` y `contrasena`; solo emite un token exclusivo de administración para un superusuario activo. `GET /api/identity/admin/me/` valida el token y el estado actual de la cuenta. `/api/identity/admin/accounts/` (GET/POST) y `/api/identity/admin/accounts/{id}/` (GET/PATCH) usan ese token y las validaciones del gestor de cuentas existente; DELETE devuelve 405 para preservar datos. No aceptan un token de paciente. El panel central consume estas rutas desde su servidor con timeout, sin exponer el token a React ni duplicar usuarios.

`POST /api/auth/register/` recibe `nombre`, `apellido`, `email`, `password1`, `password2`, `tipo_documento` (`DNI` o `CE`), `numero_documento`, `caracter_verificador` (DNI), `fecha_nacimiento` (AAAA-MM-DD), `celular`, `terminos_aceptados` y `tratamiento_datos_autorizado`.

Respuesta `201`: `{ "message": "...", "user": { "id": 1, "email": "...", "nombre": "...", "apellido": "...", "role": "paciente", "patient_id": 1 } }`. Errores: `400` con errores de validación y `409` por duplicado. Cuenta y perfiles se escriben atómicamente. No se devuelve éxito antes de confirmar las tres escrituras.

# EssAid medical API contract

Base path: `/api/`. JSON is UTF-8. All listed routes except token issue/refresh
require an active authenticated user. Mobile requests use JWT:

```http
Authorization: Bearer <access>
Accept: application/json
```

JWT access tokens expire after 10 minutes; refresh tokens expire after one
day. Django session authentication is also enabled. The API does not expose a
mobile registration endpoint.
The current Android session stores the access token in memory; until automatic
refresh is wired into the client, the user must sign in again after access
token expiration.

## Consulta federada del expediente propio

### `GET /api/paciente/expediente-hospitales/`

Esta ruta requiere un access token de usuario de Keycloak (issuer y audience
`ESSAID_MOBILE_AUDIENCE`, `azp=ESSAID_ANDROID_CLIENT_ID`, rol `PACIENTE`). No
acepta el JWT local de SimpleJWT. El backend intercambia el token con el cliente
confidencial `ESSAID_MOBILE_CLIENT_ID` por tokens con audiencia exclusiva para
cada hospital y la central; no reenvía automáticamente el token del usuario.
No acepta IDs de paciente en URL, query ni body: consulta solo `/api/pacientes/me`
en cada hospital. Cada hospital vuelve a validar el sujeto y su autorización.

El backend consulta `GET /api/pacientes/me`, `GET
/api/pacientes/{recordId}/antecedentes` y `GET
/api/pacientes/{recordId}/atenciones`. Normaliza Patient, antecedentes como
DocumentReference y atenciones como Encounter; grupo sanguíneo disponible se
conserva como Observation. Cada recurso se valida con `fhir.resources` R4B y se
envía al endpoint central con `sourceSubject` igual al `sub` autenticado y clave
de idempotencia.

El resultado incluye estado general (`AVAILABLE`, `PARTIAL` o `UNAVAILABLE`)
y `hospitals[]`, con estado por origen (`AVAILABLE`, `STALE_AVAILABLE`,
`NOT_LINKED`, `DENIED` o `UNAVAILABLE`), registros centrales y código de error
sin detalles internos. Ante fallo de red/timeout de un hospital, el backend
intenta leer recursos ya almacenados desde `/api/central/fhir/me/?hospital=...`;
la API central filtra por el sujeto autenticado.

La integración requiere variables `KEYCLOAK_*`, `ESSAID_*_CLIENT_*`,
`ESSAID_CENTRAL_API_URL`, `HOSPITAL_{1,2,3}_API_URL` y timeouts listados en
`.env.example`. Android todavía debe completar el inicio de sesión Keycloak;
sus pantallas actuales mantienen la autenticación local SimpleJWT.

## Obtain and refresh mobile token

### `POST /api/auth/token/`

Request:

```json
{"email":"doctor@example.test","password":"<account password>"}
```

Successful response (`200`):

```json
{
  "refresh": "<refresh-jwt>",
  "access": "<access-jwt>",
  "user": {"id": 12, "nombre": "Nombre", "apellido": "Apellido", "rol": "medico"}
}
```

Invalid credentials or unlinked accounts return `401`; an inactive account
returns `403`.

### `POST /api/auth/token/refresh/`

Request: `{"refresh":"<refresh-jwt>"}`. Success (`200`) returns a new `access`
token; invalid or expired refresh tokens return `401`.

## Search patients

### `GET /api/medico/pacientes/?q=<query>&page=<number>`

`q` es opcional: al omitirlo se devuelve el directorio central de pacientes.
La búsqueda filtra por DNI exacto o nombre/apellido. Solo médicos activos con
`paciente.leer` pueden consultarlo. Devuelve identidad básica y cada búsqueda
queda auditada; esto no concede acceso al expediente clínico. Para leer
antecedentes o atenciones sigue siendo obligatorio un `MedicalAccessGrant`
vigente para ese médico y paciente.

Requires active medical role and `paciente.leer`. `q` is either an exact
8-digit DNI or a case-insensitive partial match of first name or surname
(minimum two characters). Results are limited to rows that have a
`usuarios_paciente` profile. The page size is 20 and follows DRF pagination.
The response contains only `id`, `nombre`, `apellido`, `dni`,
`fecha_nacimiento`, and `sexo`. It includes `acceso_clinico_autorizado`; clinical
fields are added only for patients with an active grant for the requesting
doctor.

Successful response (`200`):

```json
{
  "count": 1,
  "next": null,
  "previous": null,
  "results": [{
    "id": 42,
    "nombre": "Nombre",
    "apellido": "Apellido",
    "dni": "12345678",
    "fecha_nacimiento": "2000-01-01",
    "sexo": "no especificado"
  }]
}
```

Values above illustrate the schema and are fictitious. Optional/missing DNI and
birth date are serialized as `null`. No results returns `200` with an empty
`results` array. Empty, overly long, too-short, or partial numeric DNI queries
return `400`.

## Patient detail

### `GET /api/medico/pacientes/{paciente_id}/`

Requires `paciente.leer` and an active patient-specific `MedicalAccessGrant`.
Returns clinical profile fields only after authorization; an unknown or
unauthorized patient returns `404`.

## Patient antecedentes

### `GET /api/medico/pacientes/{paciente_id}/antecedentes/`

Requires `paciente.leer`. Returns all five type groups, including empty arrays:

```json
{
  "alergia": [],
  "patologia": [],
  "cirugia": [],
  "familiar": [],
  "medicamento": []
}
```

Each item contains `id`, `tipo`, `descripcion`, `fecha_aproximada`, `activo`,
`registrado_por` (doctor id/name or `null`), and `creado_en`. An unknown
patient profile returns `404`.

## Patient atenciones

### `GET /api/medico/pacientes/{paciente_id}/atenciones/?desde=YYYY-MM-DD&hasta=YYYY-MM-DD&page=1`

Requires `paciente.leer` and an active patient-specific grant. Returns newest
`fecha_atencion` first, paginated at 20 items per page; the mobile client loads
every page before rendering the timeline. Successful reads are recorded in the
clinical access audit. Each item includes `es_sintetica`; when true, the mobile
UI labels the entry as fictitious presentation data. `desde` and `hasta` are
optional and inclusive. Invalid
dates or `desde > hasta` return `400`; an unknown patient profile returns
`404`.

### `POST /api/medico/pacientes/{paciente_id}/atenciones/`

Requires active medical role and `paciente.editar`. Required non-empty text
fields are `motivo_consulta`, `diagnostico`, and `tratamiento`. Accepted
optional fields: `fecha_atencion`, `presion_arterial`, `frecuencia_cardiaca`,
`temperatura`, `saturacion_o2`, `peso_kg`, `talla_cm`, `codigo_cie10`, and
`notas`.

The server ignores caller-supplied patient/doctor identifiers and gets the
patient from the URL and doctor from the authenticated account. Success returns
`201` with the created record; validation failures return `400`.

Input bounds are defensive API validation limits, not clinical advice:

| Field | Accepted format/range |
| --- | --- |
| `presion_arterial` | `systolic/diastolic`; systolic 50–260, diastolic 30–160, systolic greater than diastolic |
| `frecuencia_cardiaca` | 20–250 bpm |
| `temperatura` | 25–45 °C |
| `saturacion_o2` | 0–100% |
| `peso_kg` | 0.1–500 kg |
| `talla_cm` | 20–250 cm |

## Common errors and access controls

- `401`: missing, invalid, expired credentials.
- `403`: account is inactive, not a medical user, has no medical profile, or
  lacks the permission required for that operation.
- `404`: requested patient detail/antecedentes resource does not exist.
- `400`: invalid query/date/attention payload; response body gives field errors.

All authorization is enforced server-side from the linked Django account,
`usuarios_usuario.rol`, `usuarios_usuario.permisos`, and presence of a
`usuarios_medico` row. Do not rely on mobile-side permission checks.

## Endpoints still pending

The following legacy mobile profile endpoints are not implemented by this
backend and remain pending integration:

- `GET /api/patient/profile/` — HU-03, current patient's personal/medical
  profile.
- `PUT /api/patient/profile/` — HU-04, updates to the current patient's
  permitted profile fields.

They are deliberately not aliases for the medical patient-detail route; their
authorization and response contracts are different.

## Reservas hospitalarias mediante delegación Keycloak

El paciente puede consultar disponibilidad en `GET /api/paciente/hospitales/{HOSPITAL-1|HOSPITAL-2|HOSPITAL-3}/servicios/{serviceCode}/disponibilidad/?desde=YYYY-MM-DD&hasta=YYYY-MM-DD`, reservar en `POST /api/paciente/hospitales/{hospital}/citas/reservas/` y cancelar en `POST /api/paciente/hospitales/{hospital}/citas/{appointmentId}/cancelar/`. Estas rutas requieren JWT Keycloak (no el JWT local SimpleJWT), rol PACIENTE y token exchange hacia la audiencia hospitalaria con scopes `patient:read` o `booking:reserve`. El cuerpo de reserva admite `scheduleId`, `serviceCode`, `startAt`, `operationRef` y `authorizationId` opcional; la API hospitalaria vuelve a validar la identidad y el derecho clínico.

La reserva ejecuta un POST REST al hospital seleccionado y sincroniza Patient y Appointment validados como FHIR R4B a Django central cuando la central está disponible. Respuesta de ejemplo: `{"sourceHospital":"HOSPITAL-1","status":"RESERVED","appointment":{"id":12,"status":"RESERVADA_TEMPORALMENTE"},"centralSync":"STORED"}`. Si el hospital devuelve timeout/no disponibilidad, la API responde estado 503 con código seguro; si el hospital reservó pero central no está disponible, indica `centralSync: PENDING` sin ocultar que la reserva hospitalaria sí ocurrió. La consulta federada posterior intenta leer y sincronizar el expediente completo.

La API de cancelación valida la pertenencia a la cita en el hospital. El listado de citas para Android se obtiene de los recursos Appointment almacenados por `GET /api/paciente/expediente-hospitales/`, sujeto a identidad; si un hospital no responde se pueden devolver registros centrales previos para ese mismo usuario. Para modalidad UPFRONT se expone `POST /api/paciente/hospitales/{hospital}/citas/{appointmentId}/pagos/simular/` con `{ "operationRef": "<uuid>" }`; monto y moneda se determinan en el hospital. Devuelve el estado del pago y la sincronización central. Es una simulación sin tarjeta ni pasarela externa, y no se puede confirmar la cita sin el pago local aprobado.

Esta fase añadió validación real con `fhir.resources` para Appointment y Consent. La suite móvil ejecutó 30 pruebas en la verificación más reciente; las llamadas a servicios externos se validan mediante pruebas del cliente y no equivalen a un entorno real Keycloak/hospital.

### Directorio y servicios reales para Android

- `GET /api/paciente/hospitales/`: paciente/médico autenticado. Responde `{"hospitals":[{"id":"HOSPITAL-1","name":"HOSPITAL-1","status":"AVAILABLE","servicesCount":3}]}`; los estados son `AVAILABLE`, `UNAVAILABLE` o `UNCONFIGURED`. Solo usa datos obtenidos/configurados, sin dirección ficticia.
- `GET /api/paciente/hospitales/{hospital}/servicios/`: consulta la API del hospital seleccionado con token delegado de scope `patient:read`; devuelve el contrato de catálogo hospitalario (`code`, `name`, `price`, `accessType`, `authorizationRequired`, `paymentMode`, `sourceHospital`).
- Para `IN_PERSON` y `POST_SERVICE`, la coordinación requiere scope `booking:confirm`; para `INSURANCE` no se simula aprobación de aseguradora y el hold queda pendiente.
