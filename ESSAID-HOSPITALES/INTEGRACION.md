# Arquitectura de comunicación ESSAID

## Límites entre componentes

```mermaid
flowchart LR
  App[Android] -->|REST HTTPS JSON| Mobile[Backend móvil]
  Mobile -->|REST HTTPS JSON + token de servicio| H1[API Hospital 1]
  Mobile -->|REST HTTPS JSON + token de servicio| H2[API Hospital 2]
  Mobile -->|REST HTTPS JSON + token de servicio| H3[API Hospital 3]
  H1 --> DB1[(MySQL Hospital 1)]
  H2 --> DB2[(MySQL Hospital 2)]
  H3 --> DB3[(MySQL Hospital 3)]
  Mobile -->|REST HTTPS JSON / FHIR| Django[API central Django]
  Django --> DDB[(MySQL central ESSAID)]
```

Las flechas representan solicitudes HTTP/JSON. Cada API Spring Boot se conecta exclusivamente a su MySQL. No existen conexiones JDBC, repositorios ni llamadas hospital-a-hospital compartidas. Django no se conecta directamente a MySQL hospitalario. Android habla con su backend; no habla con las APIs hospitalarias ni con ninguna base de datos.

La carpeta de este proyecto contiene **solo las tres APIs hospitalarias**. No contiene el backend móvil Android/Django, la API central Django ni su base. Las responsabilidades siguientes son el contrato de integración requerido para esos componentes, no código ya desplegado aquí:

| Componente | Responsabilidad |
|---|---|
| Backend móvil | Consume por HTTP las tres APIs; autoriza paciente, hospital y campos; normaliza los datos en recursos HL7 FHIR; envía esos recursos por REST a Django. No conecta a MySQL. |
| API central Django | Expone endpoints REST para administración y recepción/almacenamiento de datos normalizados; persiste exclusivamente en la base central. |
| APIs hospitalarias | Expone endpoints REST equivalentes, traduce sus esquemas locales a JSON y consulta/escribe únicamente su propia base MySQL. No implementa la normalización FHIR. |

## Direcciones y audiencias

| Hospital | URL local | Audiencia requerida | Base exclusiva |
|---|---|---|---|
| 1 | `http://localhost:8081` | `hospital-1-api` | `hospital_nacional_arzobispo_loayza` |
| 2 | `http://localhost:8082` | `hospital-2-api` | `hospital_nacional_cayetano_heredia` |
| 3 | `http://localhost:8083` | `hospital-3-api` | `hospital_nacional_dos_de_mayo` |

En producción use HTTPS y nombres DNS internos. Los tres hospitales mantienen contratos funcionalmente equivalentes, pero conservan nombres de columnas y DTO adicionales propios. Una propiedad ausente significa “dato no disponible en este hospital”; no se rellena con datos de otro.

## Contrato JSON de los hospitales

Los endpoints se documentan con OpenAPI en `/swagger-ui.html`. Todos los recursos `/api/**` requieren un JWT válido. Un ejemplo de ficha de Hospital 1:

```json
{
  "sourceHospital": "HOSPITAL-1",
  "recordId": 1,
  "firstName": "Ana",
  "lastName": "Rojas",
  "document": "70000001",
  "birthDate": "1990-04-12",
  "phone": "900000001"
}
```

Hospital 2 puede devolver `address`; Hospital 3 puede devolver `bloodGroup`. Las atenciones incluyen `sourceHospital`, `recordId`, `patientRecordId`, `diagnosis`, `treatment` y `attendedAt`. No son recursos FHIR: la transformación pertenece al backend móvil.

Solicitud de nueva atención (solo médico con relación vigente):

```http
POST /api/atenciones
Authorization: Bearer <JWT para la audiencia del hospital>
Content-Type: application/json

{"patientId":1,"title":"Control","details":"Seguimiento","date":"2025-01-01"}
```

Errores de aplicación devuelven JSON con forma `{ "status": 400, "error": "Solicitud inválida", "message": "..." }`. Los rechazos de autenticación y rol también son JSON: `401` token ausente/inválido; `403` sin rol o scope; `404` no existe/no es accesible; `400` datos inválidos; `409` duplicado. No se incluyen SQL, secretos ni tokens en los errores.

## Flujo autenticado entre servicios

1. Android envía su solicitud al backend móvil por REST HTTPS con el mecanismo de sesión definido por ESSAID.
2. El backend móvil verifica identidad, consentimiento y permiso para el paciente, hospital destino y alcance solicitado.
3. Para cada API hospitalaria, el backend obtiene un token de servicio/delegación firmado por Keycloak y destinado exclusivamente a la audiencia de ese hospital. No retransmite automáticamente el token de Android.
4. Cada API valida firma mediante JWK, `iss`, `aud`, `exp`, `nbf` y el cliente (`azp` o `client_id`) contra `TRUSTED_CLIENT_ID`. El claim `sub` se asocia a `subject_id`; para MÉDICO además se exige un `care_grant` vigente para ese paciente. Un identificador en la URL o JSON nunca prueba autorización.
5. El móvil normaliza los resultados disponibles en HL7 FHIR y los envía como JSON por REST a la API central Django. Django valida y almacena los recursos centralmente; no consulta las bases hospitalarias.

Keycloak debe emitir roles `PACIENTE`, `MEDICO` o `ADMIN` en `roles` o `realm_access.roles`. El scope `clinical:read:all` más `ADMIN` permite el listado administrativo de atenciones; `ADMIN` solo no habilita datos clínicos. Configure en cada hospital `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `AUDIENCE` y `TRUSTED_CLIENT_ID`. La política productiva de token exchange/delegación y el mapa completo de scopes deben acordarse en el realm ESSAID.

## Fallos parciales, timeouts y reintentos

El backend móvil es quien llama a varios hospitales y, por tanto, debe aislar los fallos: aplicar timeout de conexión y respuesta por hospital (valores iniciales recomendados: 2 s y 5 s), límite de concurrencia, circuit breaker y trazas con `correlationId`. Una caída o timeout de un hospital no debe cancelar las respuestas válidas de los otros. Devuelva un resultado parcial por institución, por ejemplo `{ "sourceHospital":"HOSPITAL-2", "status":"UNAVAILABLE", "records":[], "errorCode":"UPSTREAM_TIMEOUT" }`; nunca invente datos para completar el resultado.

Reintente solo consultas GET idempotentes, con un único reintento acotado y backoff; no reintente POST/PUT automáticamente sin clave de idempotencia y soporte del destino. Al enviar FHIR a Django, use idempotencia para impedir duplicados. Estos timeouts, circuit breakers y agregación parcial pertenecen al backend móvil y todavía no se implementan en estos proyectos hospitalarios porque son APIs servidoras, no agregadores.

## Propiedad de datos

`schema.sql` y `seed.sql` de cada hospital crean/cargan una base separada. Las tablas clínicas y los DTO no se comparten. Django tendrá su propia base central y su propio esquema. No configure JDBC de un componente apuntando a la base de otro. Esta arquitectura no implica que FHIR ya esté implementado: la normalización móvil y la API FHIR de Django quedan fuera de esta carpeta.
