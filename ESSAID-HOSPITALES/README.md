# ESSAID-HOSPITALES

Actualización 26/11/2026: los tres servidores ya arrancaron contra sus respectivas
bases MariaDB con validación JPA y autenticación Keycloak reales. Los últimos
cambios Java compilaron con Java 21, sin ejecutar suites. Antes de desplegarlos,
aplicar `migration-20261126-visit-appointment.sql` de cada hospital con respaldo;
el script superior `finish-local-integration.ps1` prepara esa actualización.
Se añadieron catálogos locales, hechos clínicos inmutables, agenda del médico,
vínculo explícito de atención/cita, caducidad de reservas y pago simulado.
`POST /api/autorizaciones` admite un `operationRef` UUID opcional: repetir el mismo
contenido devuelve el original; reutilizarlo con otro contenido produce 409.
La autorización entre hospitales distintos aún no está implementada.

Tres APIs Spring Boot independientes: `hospital-1` (8081), `hospital-2` (8082) y `hospital-3` (8083). Cada una conecta únicamente con su MySQL, tiene sus propias entidades/repositorios/configuración y mantiene el esquema heterogéneo descrito en su `schema.sql`. No hay backend central, base compartida ni afirmación de compatibilidad FHIR.

## Componentes y datos

| Proyecto | Base | Tablas de paciente / historial / atención | Dato de paciente adicional |
|---|---|---|---|
| Hospital 1 | `hospital_nacional_arzobispo_loayza` | `pacientes` / `antecedentes` / `atenciones` | teléfono |
| Hospital 2 | `hospital_nacional_cayetano_heredia` | `pacientes_h2` / `historial_clinico` / `consultas_medicas` | dirección |
| Hospital 3 | `hospital_nacional_dos_de_mayo` | `registro_paciente` / `historial_paciente` / `registro_atencion` | grupo sanguíneo |

Ejecute `schema.sql` y `seed.sql` en cada base local independiente. Los registros son ficticios; algunos mismos sujetos/DNI aparecen en más de un hospital. `subject_id` relaciona el paciente local con el `sub` del token. `care_grant` representa la relación médica local con vencimiento. No use estas filas fuera del entorno de prueba.

## Ejecución

Requiere JDK 21, Maven 3.9+ y MySQL 8/MariaDB compatible. En la carpeta del proyecto deseado configure `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `TRUSTED_CLIENT_ID` y `AUDIENCE` y ejecute `mvn spring-boot:run`. Los valores de audiencia por defecto son `hospital-1-api`, `hospital-2-api` y `hospital-3-api`; el token debe incluir la audiencia del servicio llamado. El proveedor debe emitir el claim `roles` o `realm_access.roles`, incluyendo `PACIENTE`, `MEDICO` y `ADMIN_HOSPITAL` según la operación. El antiguo `ADMIN` conserva las tareas administrativas demográficas existentes y no puede gestionar el catálogo de servicios. No hay secretos incluidos. OpenAPI está en `/swagger-ui.html`.

Las pruebas usan perfil `test` con H2 en memoria por proyecto y se ejecutan desde cada subcarpeta con `mvn test`; no necesitan MySQL ni Keycloak. Los tokens de prueba se simulan con Spring Security Test y no son credenciales reales.

## Contrato de API actual

Todos los recursos bajo `/api/**` requieren JWT salvo que una ruta indique otra cosa. Las respuestas son JSON y los registros identifican el hospital de origen. El DTO varía por hospital para respetar los datos disponibles.

| Método | Ruta | Permiso y función |
|---|---|---|
| GET | `/api/pacientes/me` | Paciente asociado al `sub` autenticado |
| GET | `/api/pacientes/{id}` | Propio expediente o médico con grant vigente |
| GET | `/api/pacientes/{id}/antecedentes` | Mismo control de acceso al paciente |
| POST | `/api/antecedentes` | Médico con grant vigente; historial de solo anexado |
| GET | `/api/pacientes/{id}/atenciones` | Mismo control de acceso al paciente |
| GET | `/api/atenciones/{id}` | Dueño o médico con grant vigente |
| POST / PUT / DELETE | `/api/atenciones[/{id}]` | Médico con grant vigente para el paciente |
| GET / POST / PUT | `/api/admin/pacientes[/{id}]` | ADMIN; listado/gestión de datos demográficos |
| GET | `/api/admin/atenciones` | Requiere ADMIN **y** scope `clinical:read:all` explícito |
| GET | `/api/servicios` | JWT válido; lista solo servicios locales activos |
| GET | `/api/servicios/{id}` | JWT válido; detalle local activo; 404 si no existe o está inactivo |
| POST | `/api/admin/servicios` | ADMIN del proyecto hospitalario; crea servicio local; 409 si repite código |
| PUT | `/api/admin/servicios/{id}` | ADMIN del proyecto hospitalario; reemplaza configuración del servicio local; 404 inexistente, 409 código duplicado |

El contrato de servicio es común aunque las tablas son distintas. Ejemplo de alta administrativa:

```json
{"code":"CARD-01","name":"Consulta cardiológica","description":"Control ambulatorio","specialty":"Cardiología","site":"Sede principal","price":90.00,"active":true,"accessType":"RESTRICTED","authorizationRequired":true,"paymentMode":"UPFRONT","conditions":"Autorización vigente requerida"}
```

La respuesta contiene estos mismos campos, `currency: "PEN"` y `sourceHospital`. Los valores admitidos son `DIRECT` / `RESTRICTED` y `UPFRONT` / `IN_PERSON` / `POST_SERVICE` / `INSURANCE`. La tarifa se almacena como decimal monetario y la configuración del servicio no confirma una reserva ni un pago. Los archivos `migration-20261124-services.sql` crean de forma aditiva la tabla local correspondiente; el `schema.sql` describe la instalación desde cero.

El listado clínico administrativo solo se habilita con scope separado `clinical:read:all` además del rol ADMIN; el rol solo no concede acceso. Los antecedentes se modelan como eventos clínicos anexables, sin edición o borrado. Para ocultar la existencia de expedientes ajenos, una consulta IDOR devuelve 404. El scope debe emitirse únicamente por una política explícita de ESSAID.

Ejemplo de solicitud médica:

```http
POST /api/atenciones
Authorization: Bearer <JWT con audiencia del hospital y rol MEDICO>
Content-Type: application/json

{"patientId":1,"title":"Control","details":"Seguimiento","date":"2025-01-01"}
```

Ejemplo de respuesta de Hospital 1 (`GET /api/pacientes/me`; los otros hospitales usan su propiedad adicional propia):

```json
{"sourceHospital":"HOSPITAL-1","recordId":1,"firstName":"Ana","lastName":"Rojas","document":"70000001","birthDate":"1990-04-12","phone":"900000001"}
```

Relaciones locales en las tres bases:

```mermaid
erDiagram
  PACIENTE ||--o{ ANTECEDENTE : historial
  PACIENTE ||--o{ ATENCION : consulta
  PACIENTE ||--o{ CARE_GRANT : autorizacion_medica
  PACIENTE ||--o{ AUDIT_EVENT : acceso_auditado
```

Las fechas futuras se rechazan. Paciente y médico no prueban autorización enviando `patientId`: el servicio comprueba `sub` o grant local. `401` token ausente/inválido; `403` falta de rol para una ruta; `404` recurso inexistente o ajeno; `400` entrada inválida; `409` duplicado/conflicto. Los errores no devuelven mensajes de base de datos.

## Seguridad, auditoría e integración

Spring Resource Server valida firma mediante JWK, `iss`, `aud` propia, `exp`, `nbf` y cliente (`azp` o `client_id`) contra `TRUSTED_CLIENT_ID`. Se aceptan roles en `roles` y `realm_access.roles`; el control por recurso ocurre además en servicio. La auditoría almacena `sub`, roles, hospital implícito por base, recurso/paciente, operación, resultado y hora; nunca almacena tokens. Cada aplicación valida audiencia propia.

La comunicación de los backends con hospitales, Django y Android es REST sobre HTTP(S) con JSON. El backend móvil consulta las APIs hospitalarias; Android no las consulta directamente. La normalización FHIR y la carga a Django son responsabilidad móvil, y Django almacena solo en su base central. Esta carpeta no contiene esos dos backends. Cada hospital valida `azp` (o `client_id`) contra `TRUSTED_CLIENT_ID` y requiere su audiencia exclusiva. Consulte [INTEGRACION.md](INTEGRACION.md) para el flujo, contratos JSON, autenticación, timeouts y comportamiento ante caída parcial.

## Estado y limitaciones

Se implementaron rutas de lectura de expedientes, operaciones de atención, anexado de antecedentes, gestión demográfica y filtros de autorización por rol/recurso. En Fase 2 se añadió un catálogo local de servicios con el contrato común descrito arriba y almacenamiento heterogéneo por hospital. En esta revisión los tres proyectos compilaron tanto fuentes principales como fuentes de prueba con Maven 3.9.16 y JDK 24; las suites se iniciaron sobre H2, pero el proceso no terminó ni produjo reporte nuevo y fue interrumpido, por lo que el resultado de regresión queda pendiente. No se comprobó MySQL real en esta sesión. Keycloak no está disponible en ejecución; se requiere su realm/clientes para probar delegación real.
