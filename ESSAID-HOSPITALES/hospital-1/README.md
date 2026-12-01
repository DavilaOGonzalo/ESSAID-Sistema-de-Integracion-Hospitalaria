# Hospital 1 API

Actualización 26/11/2026: fuente exclusiva de su catálogo, agenda y hechos clínicos.
Los últimos fuentes compilaron con Java 21; aún falta empaquetar/reiniciar esta
versión después de aplicar `migration-20261126-visit-appointment.sql` con respaldo.
`POST /api/autorizaciones` admite `operationRef` UUID para reintentos idempotentes;
la revocación comprueba médico activo, escritura clínica y relación asistencial.
Los pagos siguen siendo simulados. Las autorizaciones de otro hospital todavía
no se importan como permisos locales. Consulte el script superior
`../../finish-local-integration.ps1` para completar la actualización pendiente.

API Spring Boot 3.5 / Java 21, Maven, Spring Web, Data JPA, MySQL/PostgreSQL, Resource Server JWT, Validation y springdoc. Puerto 8081; base independiente `hospital_nacional_arzobispo_loayza`. Las capas actuales están en `org.essaid.h1`: controller, service, repositories, entities, security y solicitudes validadas.

## Esquema y datos

Tablas `pacientes`, `antecedentes`, `atenciones`, `care_grant` y `audit_event`; ver `schema.sql`. El esquema conserva `id_paciente`, `fecha_nacimiento`, `telefono`, `id_antecedente` e `id_atencion`. `seed.sql` aporta registros completamente ficticios.

## Configuración

Variables: `SERVER_PORT` (8081), `DB_URL` (MySQL local por defecto; Supabase PostgreSQL se configura con `jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require`), `DB_USERNAME`, `DB_PASSWORD`, `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `TRUSTED_CLIENT_ID` y `AUDIENCE` (predeterminada `hospital-1-api`). No añada secretos al repositorio. El proyecto incluye los drivers MySQL y PostgreSQL; Hibernate detecta el dialecto desde el driver. El esquema debe migrarse y validarse antes de iniciar con PostgreSQL. No use `ddl-auto=update` en producción.

## Rutas

- `GET /api/pacientes/me`, `GET /api/pacientes/{id}`
- `GET /api/pacientes/{id}/antecedentes`, `POST /api/antecedentes`
- `GET /api/pacientes/{id}/atenciones`, `GET /api/atenciones/{id}`
- `POST /api/atenciones`, `PUT /api/atenciones/{id}`, `DELETE /api/atenciones/{id}`
- `GET /api/admin/pacientes`, `POST /api/admin/pacientes`, `PUT /api/admin/pacientes/{id}`
- `GET /api/admin/atenciones` requires both `ROLE_ADMIN` and `SCOPE_clinical:read:all`

Paciente consulta solo su expediente asociado por JWT `sub`; médico necesita una fila `care_grant` vigente para cada paciente. ADMIN gestiona nombres/documento/contacto, pero no obtiene acceso clínico sin el scope separado `clinical:read:all`; el listado de atenciones requiere ambas autoridades. Atenciones reciben `{ "patientId":1,"title":"Control","details":"Seguimiento","date":"2025-01-01" }`; paciente nuevo requiere `firstName`, `lastName`, `document`, `subjectId`, y acepta `birthDate`, `contact`. `subjectId` no se cambia con el PUT demográfico. Antecedentes son de solo anexado. `401/403/404/400/409` se usan para autenticación/rol/recurso/validación/conflicto.

## Seguridad y pruebas

JWT valida firma JWK, emisor, audiencia, expiración y cliente (`azp` o `client_id`) contra `TRUSTED_CLIENT_ID`; roles aceptados en `roles` o `realm_access.roles`. Auditoría registra sujeto, roles, paciente, acción, resultado y hora, sin token. Swagger: `/swagger-ui.html`. Pruebas H2 aisladas: `mvn test` usa el perfil `test`; fixture en `src/test/resources/data.sql`. Revise también [documentación general](../README.md) e [integración](../INTEGRACION.md).

Pendiente: acordar y configurar scopes adicionales de operación del cliente ESSAID. Las pruebas aún deben ejecutarse en un entorno JDK/Maven disponible.

## Horarios, autorizaciones y reservas REST

Tablas locales y heterogéneas: H1 `medico_horario`, `autorizacion_medica`, `citas_medicas`; H2 `doctor_calendar`, `permisos_medicos`, `citas_h2`; H3 `practitioner_schedules`, `clinical_authorizations`, `medical_appointments`. Ejecuta primero `migration-20261124-schedules.sql`, después `migration-20261124-authorizations.sql` y finalmente `migration-20261124-appointments.sql`, o usa el `schema.sql` completo en una base nueva. Las migraciones no fueron ejecutadas en el MySQL actual porque MariaDB no está disponible.

- `GET /api/admin/horarios`, `POST /api/admin/horarios`, `PUT /api/admin/horarios/{id}`: requieren `ADMIN_HOSPITAL`; DTO: `doctorSubject`, `serviceCode`, `date`, `startTime`, `endTime`, `slotMinutes`, `active`.
- `GET /api/servicios/{code}/disponibilidad?desde=YYYY-MM-DD&hasta=YYYY-MM-DD`: consulta hasta 90 días y no muestra espacios con reserva temporal vigente o confirmada.
- `POST /api/autorizaciones`: solo médico con relación asistencial vigente; JSON requiere `patientId`, `historyId`, `serviceCode`, `justification`, `allowedUses`, `scope`; admite `validUntil` y `permittedHospitals` opcionales.
- `PUT /api/autorizaciones/{id}`, `POST /api/autorizaciones/{id}/revocar`: solo el médico emisor con relación asistencial vigente.
- `GET /api/pacientes/{id}/autorizaciones`: solo el paciente autenticado o un médico con grant vigente.
- `GET /api/autorizaciones/validar?serviceCode=...`: valida la identidad vinculada al JWT, autorización y hospital destino.
- `POST /api/citas/reservas`: paciente del JWT; JSON: `scheduleId`, `serviceCode`, `startAt` ISO local y `operationRef` única (8–100 caracteres); `authorizationId` se requiere en servicios restringidos. Se usa el precio/modo de pago guardado en el catálogo; reserva temporal por 10 minutos.
- `GET /api/pacientes/me/citas`, `POST /api/citas/{id}/cancelar`: propias del paciente. `POST /api/citas/{id}/confirmar` requiere `SCOPE_booking:confirm` emitido para el backend coordinador.
- POST /api/citas/{id}/pagos/simular: solo el titular de la cita; requiere operationRef, registra el importe y moneda tomados de la tarifa hospitalaria, devuelve resultado idempotente y confirma una modalidad prepaga si se aprueba. No recibe datos de tarjetas ni llama a una pasarela.

Ejemplo de reserva: `{"scheduleId":12,"serviceCode":"CONS-GEN","startAt":"2026-12-20T09:00:00","operationRef":"booking-unique-0001"}`. El servidor deriva el paciente del JWT; no recibe `patientId`. Respuestas incluyen `sourceHospital`, estado, inicio/fin, tarifa, modalidad y vencimiento de la reserva. La clave de operación repetida para el mismo paciente devuelve la reserva existente; otra persona no puede reutilizarla.

Estas rutas REST están implementadas y la última suite `mvn test` pasó 19/19 con perfil H2. Incluye pagos simulados idempotentes y bloqueo de confirmación prepaga hasta su aprobación local. Esto verifica la capa de aplicación, no MySQL/Keycloak reales. La integración E2E y una pasarela de pago real siguen pendientes; el endpoint de pago de esta fase es explícitamente una simulación.
