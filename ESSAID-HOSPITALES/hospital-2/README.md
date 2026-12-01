# Hospital 2 API

Actualización 26/11/2026: fuente exclusiva de su catálogo, agenda y hechos clínicos.
Los últimos fuentes compilaron con Java 21; aún falta empaquetar/reiniciar esta
versión después de aplicar `migration-20261126-visit-appointment.sql` con respaldo.
`POST /api/autorizaciones` admite `operationRef` UUID para reintentos idempotentes;
la revocación comprueba médico activo, escritura clínica y relación asistencial.
Los pagos siguen siendo simulados. Las autorizaciones de otro hospital todavía
no se importan como permisos locales. Consulte el script superior
`../../finish-local-integration.ps1` para completar la actualización pendiente.

API independiente Spring Boot 3.5 / Java 21, Maven, Spring Web, Data JPA, MySQL/PostgreSQL, Resource Server JWT, Validation y springdoc. Puerto 8082; base `hospital_nacional_cayetano_heredia`. El código pertenece a `org.essaid.h2` y no comparte conexión ni repositorios con otros hospitales.

## Esquema y ejecución

Usa `pacientes_h2`, `historial_clinico`, `consultas_medicas`, `care_grant` y `audit_event`; ver `schema.sql`. Conserva `paciente_id`, `Nombre`, `documento`, `nacimiento` y `direccion`. `seed.sql` contiene datos ficticios.

Configure `SERVER_PORT` (8082), `DB_URL` (MySQL local por defecto; Supabase PostgreSQL usa `jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require`), `DB_USERNAME`, `DB_PASSWORD`, `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `TRUSTED_CLIENT_ID` y `AUDIENCE` (predeterminada `hospital-2-api`). El proyecto incluye los controladores MySQL y PostgreSQL y Hibernate detecta el dialecto. Migre y valide el esquema antes de cambiar el servicio; no use `ddl-auto=update` en producción. Mantenga secretos fuera del repositorio.

## Rutas equivalentes

`GET /api/pacientes/me`; `GET /api/pacientes/{id}`; `GET /api/pacientes/{id}/antecedentes`; `POST /api/antecedentes`; `GET /api/pacientes/{id}/atenciones`; `GET /api/atenciones/{id}`; `POST/PUT/DELETE /api/atenciones[/{id}]`; `GET/POST /api/admin/pacientes`; `PUT /api/admin/pacientes/{id}`; `GET /api/admin/atenciones` (ADMIN más scope `clinical:read:all`).

Paciente se asocia por claim `sub`; el médico requiere grant vigente en `care_grant`. ADMIN administra datos demográficos; para listar atenciones requiere además el scope explícito `clinical:read:all`. Los DTO incluyen `sourceHospital` y solo devuelven datos locales disponibles; aquí el dato adicional es dirección. Solicitudes inválidas devuelven 400, acceso clínico ajeno 404, falta de rol 403 y conflictos 409.

## JWT, auditoría y pruebas

Resource Server valida firma JWK, issuer, audiencia `hospital-2-api` y expiración; roles desde `roles` o `realm_access.roles`. Auditoría local guarda sujeto, roles, operación, resultado y hora, nunca bearer tokens. Swagger: `/swagger-ui.html`. Ejecutar pruebas H2 con `mvn test` (perfil `test`, fixtures en `src/test/resources/data.sql`). La guía completa está en [README general](../README.md) e [integración](../INTEGRACION.md).

Pendiente: acordar y configurar scopes adicionales de operación del cliente ESSAID. No declarar compilación o pruebas verificadas hasta ejecutarlas.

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
