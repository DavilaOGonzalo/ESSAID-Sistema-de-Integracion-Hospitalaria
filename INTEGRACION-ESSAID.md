# Integración ESSAID: estado de las copias de trabajo

## Estado actual — 29/11/2026

- Admin y Móvil usan `bd_essaid_central`. Las tres APIs hospitalarias usan `hospital_nacional_arzobispo_loayza`, `hospital_nacional_cayetano_heredia` y `hospital_nacional_dos_de_mayo`; los esquemas genéricos anteriores ya no existen.
- Se retiraron filas demo y sus cargadores del entorno activo. Se archivó antes el volcado móvil legado; no debe importarse. La revisión de limpieza final encontró cero coincidencias en las cuatro bases activas y cero huérfanos.
- Se generaron 100 citas futuras confirmadas repartidas entre los 11 pacientes existentes: 34, 33 y 33 por hospital. Cada cita enlaza a paciente, servicio, médico y horario del mismo hospital. El panel integrado devuelve 100 y los filtros devuelven 34/33/33; inicio/cierre de sesión administrativa y persistencia de sesión se comprobaron por HTTP.
- Se generaron turnos semanales fijos para los 29 médicos durante 12 semanas (01/02/2027–25/04/2027), todos de 07:00 a 11:00 y en tres días asignados de lunes a sábado (por ejemplo, lunes/miércoles/viernes o martes/jueves/sábado). Son 1,044 bloques fechados (324/360/360) para que las APIs hospitalarias actuales los puedan ofrecer; el panel resume los días habituales y conserva el calendario por fecha. La normalización desactivó 396 filas centrales obsoletas y no cambió las 100 citas confirmadas, que terminan el 31/01/2027. No hay solapamientos entre disponibilidad nueva y citas.
- Se conservan además los 76 horarios previos (24/26/26). Los 29 médicos tienen disponibilidad visible; la doctora seleccionada en la captura tiene tres turnos previos y el nuevo patrón semanal.
- Se provisionaron 29 cuentas centrales para médicos formales (9/10/10), cada una con perfil Médico, hospital y especialidad vinculados. Quedan inactivas y con contraseña inutilizable hasta verificar el correo y aprobar el acceso. La sincronización Keycloak devolvió 401, así que todavía no hay login médico federado que probar.
- Se completaron los campos vacíos de esas 29 cuentas con datos sintéticos peruanos de aspecto realista: DNI de 8 dígitos, móvil de 9 dígitos, correo personalizado en el dominio reservado `example.com`, fechas/sexo plausibles y dirección laboral del hospital. Los campos CMP muestran `PENDIENTE-*` hasta verificar la colegiatura real; no se asignaron números CMP inventados. Se conserva la inactividad y la contraseña inutilizable. Respaldos: `.local-runtime/backup-upgrade/before-doctor-profile-fill.sql`, `after-doctor-profile-fill.sql` y `before-realistic-profile-refresh.sql`.
- Suite Django Móvil: 37/37; suite central: 20/20 (incluye creación idempotente de cuentas médicas y rechazo de entradas demo); cada API Java: 19/19; compilación final de React exitosa. `manage.py check` no reporta incidencias y no hay migraciones pendientes.
- Los puertos de las APIs hospitalarias responden (8081–8083). Las rutas de catálogo sin token contestan 401 como exige la seguridad. No se probó un login real de paciente ni la reserva autenticada porque no hay credencial de paciente autorizada disponible.
- Respaldo final previo y posterior a la sincronización central: `.local-runtime/backup-upgrade/final-after-central-sync.sql`. El archivo conserva datos archivados para recuperación; las bases activas no los contienen.
- El 29/11/2026 se cambió el patrón semanal a tres días elegidos de lunes a sábado, siempre 07:00–11:00. Respaldo previo: `.local-runtime/backup-upgrade/before-weekday-pattern-normalization.sql`; posterior (las cuatro bases): `.local-runtime/backup-upgrade/after-weekday-pattern-normalization.sql`.

## Unificación central — 27/11/2026 (histórico)

Las cuatro bases activas son `bd_essaid_central`, `hospital_nacional_arzobispo_loayza`, `hospital_nacional_cayetano_heredia` y `hospital_nacional_dos_de_mayo`. Admin y Móvil conectan a `bd_essaid_central`; Web usa REST. `mihospital_db` y `essaid_db` permanecen físicamente como legados sin conexión en el arranque integrado. El respaldo inmediato previo está en `recovery-points/central-cutover-20261127-145129/`.

La migración se ensayó en una base temporal: se comprobaron hashes, conteos y los dos historiales Django. Después se aplicó a la central; solo la base temporal se eliminó. Login técnico y lectura de citas por HTTP funcionaron desde Móvil y Web; los tres hospitales respondieron y la lectura de recursos FHIR propios devolvió siete registros. El login interactivo de Admin no se comprobó, pues no se utilizaron credenciales administrativas. No se ejecutaron suites completas.

## Ejecución verificada — 26/11/2026, 14:23 (Lima)

- Respaldo de las cinco bases existentes: `recovery-points/local-update-20261126-141433/`, con marcador `COMPLETE`. Se conservan cuentas y datos anteriores.
- Aplicadas `central_clinical.0008_source_owned_catalog_snapshots` y las tres migraciones `migration-20261126-visit-appointment.sql`; referencias verificadas dentro de cada base hospitalaria.
- Los tres hospitales se empaquetaron y arrancaron en 8081–8083. Django móvil 8001, central 8000, Keycloak 8080, worker y React 5173 activos. Login, perfil, catálogos, disponibilidad y federación comprobados mediante HTTP real: tres hospitales disponibles, seis recursos centrales visibles.
- Android con el nuevo diseño: `assembleDebug` completado, APK instalado mediante actualización y login técnico completado desde el emulador Pixel_8. Se corrigió la localización del SDK y se reutilizó la clave de depuración original para conservar la instalación y sus datos. No se ejecutaron suites de pruebas.
- APK: `ESSAID-MOVIL/app/build/outputs/apk/debug/app-debug.apk`. Logs y comprobaciones acotadas en `.local-runtime/`. Este resultado reemplaza los bloqueos de migración/compilación descritos más abajo; no acredita funcionalidades allí señaladas como todavía no implementadas.

## Estado comprobado — 26/11/2026 (histórico)

Esta sección recoge el estado previo a la actualización del 29/11/2026.

- Registro, login SimpleJWT y perfil propios se comprobaron desde el emulador con la cuenta técnica autorizada, conservada en `mihospital_db`. ADMIN consulta las mismas cuentas por REST; no copia contraseñas a la base clínica central.
- Keycloak 26.8.2 se instaló únicamente en `.local-runtime/keycloak`. Se configuró y comprobó la delegación real con audiencia hospitalaria. Las identidades Keycloak se vinculan explícitamente a la cuenta canónica; no contienen copias de sus contraseñas ni se vinculan automáticamente por email.
- El recorrido HTTP real ya guardó dos recursos FHIR R4B por hospital en MySQL central (seis recursos), con las tres vinculaciones verificadas. Evidencia local: `.local-runtime/patient-flow-result.json`. Esto no acredita todavía el recorrido completo de citas/pagos con los últimos cambios.
- Nuevos modelos de identidad: declaraciones del paciente separadas del registro profesional, vínculos hospitalarios con consentimiento, vínculo `issuer/sub` y permisos asistenciales por paciente. Migración `usuarios.0004` aplicada. Cola durable de sincronización `HospitalSyncTask`, migración `api.0002` aplicada.
- Hospitales: catálogos propios de sedes, consultorios, médicos y asignaciones; hechos clínicos inmutables con correcciones; agenda del médico asignado; transición de atención; expiración de reservas y pago simulado. Conservan nombres de tablas distintos. Los esquemas clínicos y de catálogo ya se aplicaron.
- Emisión de autorizaciones: admite `operationRef` UUID opcional, compara el contenido al reintentar y conserva el original. La revocación exige médico activo, permiso de escritura y relación asistencial. Los tres proyectos actuales compilaron con `javac --release 21`; no se ejecutaron suites.
- Central conserva versiones FHIR y un puntero al recurso vigente. Las lecturas comprueban consentimiento vigente por REST. Las indicaciones médicas nuevas se normalizan como `ServiceRequest`; se conserva compatibilidad de lectura con `Consent` histórico.
- React administra el catálogo y horarios del hospital mediante un proxy REST protegido. Las tablas centrales heredadas se conservan para lectura; sus mutaciones operativas están bloqueadas para evitar agendas paralelas. El catálogo central es una instantánea con procedencia y señal de obsolescencia. React compiló correctamente.
- Android usa servicios reales; los fixtures simulados quedaron exclusivamente en fuentes de pruebas. Incluye vinculación, consulta central autorizada, agenda médica, emisión clínica y reserva con profesional/horario/autorización. La sesión se cifra con Android Keystore y contempla rotación de refresh token. Estos últimos cambios de UI aún requieren un APK nuevo y comprobación visual.

Pendientes de aplicar: `central_clinical.0008_source_owned_catalog_snapshots` y `migration-20261126-visit-appointment.sql` de cada hospital. No iniciar los nuevos JAR sin esas columnas. El respaldo y estas migraciones no se ejecutaron: la revisión automática de aprobación agotó su cuota. Los cambios anteriores y respaldos existentes se conservaron.

Para continuar localmente con XAMPP activo, desde PowerShell 7 en esta carpeta:

```powershell
pwsh -File .\finish-local-integration.ps1 -InstallApk -VerifyFlow
```

El script verifica el historial antes de modificarlo, respalda las cinco bases existentes, aplica solo las migraciones revisadas, compila sin suites ni descargas, inicia los servicios e instala el APK en un único emulador abierto. `-VerifyFlow` utiliza solo las cuentas ficticias autorizadas y conserva sus registros. Configurar `DB_USER`/`DB_PASSWORD` si XAMPP utiliza otros valores. No se ha ejecutado este script completo; su sintaxis y la de su auxiliar Python se comprobaron.

La última compilación Android quedó bloqueada: primero por conexión al daemon y después, al ejecutar Gradle dentro del proceso, por rechazo del directorio como no escribible en el contexto restringido. El APK existente no incluye necesariamente los últimos cambios. No se alteraron ACL globales ni archivos internos de MySQL.

Siguen pendientes la aceptación segura de autorizaciones entre hospitales distintos, la reprogramación de citas, la emisión FHIR del catálogo completo y una pasarela sandbox con credenciales reales de prueba. El pago actual continúa exclusivamente simulado. No hubo commit ni push.

## Registro Android-Django (26-11-2026)

Android registra ahora con Retrofit mediante `POST /api/auth/register/`. Django valida email, contraseña, documento, fecha y consentimientos y crea la cuenta, `Usuario` y `Paciente` atómicamente en `mihospital_db`. El endpoint SimpleJWT valida la cuenta asociada al mismo perfil; se retiró la compatibilidad con alias de correo de demostración. La app solicita nombre y apellido para completar los modelos existentes.

Actualización verificada del 26/11: respaldo de tablas, datos y triggers en `recovery-points/mihospital_db-tables-20261126-103816.sql` (33 955 bytes); las rutinas no pudieron exportarse por incompatibilidad del catálogo interno MariaDB. No se alteraron archivos internos ni permisos globales. Tras comparar las columnas reales, se aplicaron `api.0001_initial`, `usuarios.0002_paciente_alergias_paciente_condiciones_cronicas_and_more` y `usuarios.0003_registration_identity_consent`, todas aditivas; se conservó el historial heredado hasta 0010. Los nombres distintos de 0002/0003 no colisionan porque Django identifica las migraciones por su nombre completo.

Registro real ejecutado desde el emulador con la cuenta técnica expresamente autorizada `essaid.verificacion.20261126@gmail.com`: cuenta 14, perfil 12 y paciente 6 persistidos en MySQL. Android mostró la confirmación del registro y abrió el portal tras iniciar sesión; HTTP de login y perfil propio: 200. Las siete cuentas preexistentes se conservaron (ocho en total después del registro). Se corrigió además `/api/patient/profile/` y el cliente Android que antes devolvía datos fijos; ahora deserializa datos reales. El paciente puede modificar solo sus contactos, sin cambiar identidad ni datos clínicos.

Identidad local única: `mihospital_db` conserva cuentas, hashes y perfiles. ESSAID-ADMIN gestiona estas cuentas mediante HTTP hacia `ESSAID_IDENTITY_API_URL` (local: 8001), usando tokens exclusivos de administración con firma, expiración de 30 minutos, emisor, audiencia y comprobación en vivo de cuenta activa/superusuario. El token queda en la sesión de servidor central, no en React. La base `bd_essaid_central` conserva sus datos clínicos/operativos y registros heredados sin recibir copias de cuentas. Login central requiere un superusuario existente en `mihospital_db`; los pacientes no reciben acceso administrativo. El principal remoto solo tiene permiso operativo de citas, sin permiso clínico. CSRF sigue activo y las cookies del central son distintas de las del móvil. El proxy usa timeout de 5 segundos y exige HTTPS fuera de loopback.

Verificaciones HTTP reales de identidad/me y cuentas móviles: 200; rechazo del token paciente como administrador: 401; consulta central → API móvil del mismo listado: 200 mediante una sesión técnica temporal cerrada al finalizar. No se verificó la contraseña personal del administrador ni se cambió: la comprobación del proxy utilizó un token temporal emitido desde el servicio para el superusuario existente. Keycloak y la delegación hospitalaria siguen siendo un flujo independiente: los JWT SimpleJWT locales no se reenvían a hospitales. No se ejecutaron suites.

Arranque local: `./start-local-essaid.ps1` inicia móvil en 8001 y central en 8000 con sus propias bases y claves persistentes en `.local-runtime` (ignorado por Git). Usa `DB_USER` y `DB_PASSWORD` del entorno; el valor de usuario por defecto es el root local de XAMPP ya existente. No aplica migraciones automáticamente. Las instancias duplicadas de esta copia que competían por 8001 se detuvieron antes de dejar una sola instancia.

APK final recompilado con `assembleDebug`, instalado mediante `adb install -r` y comprobado de nuevo en el emulador: el portal muestra el perfil persistido, sin los valores fijos previos. React iniciado en 5173 después de restaurar dependencias locales con `npm ci`. Últimos HTTP: React 200, login paciente 200, perfil propio 200, listado centralizado de cuentas 200 y acceso clínico desde sesión administrativa remota 403. Ambos Django permanecen iniciados. Credenciales de la cuenta técnica conservadas en `.local-runtime/cuenta-verificacion.txt`; las contraseñas personales no se cambiaron.

Este documento describe el estado comprobado de los proyectos copiados en este workspace. Los originales encontrados fuera del workspace permanecen intactos.

## Límites de comunicación

```mermaid
flowchart LR
  Android[App Android] -->|REST JSON| Mobile[Backend móvil Django]
  Mobile -->|REST JSON + token por audiencia| H1[API Hospital 1]
  Mobile -->|REST JSON + token por audiencia| H2[API Hospital 2]
  Mobile -->|REST JSON + token por audiencia| H3[API Hospital 3]
  H1 --> DB1[(MySQL Hospital 1)]
  H2 --> DB2[(MySQL Hospital 2)]
  H3 --> DB3[(MySQL Hospital 3)]
  Mobile -->|REST JSON, FHIR R4B| Central[API central Django]
  Central --> DDB[(MySQL ESSAID central)]
```

Las tres APIs Spring Boot mantienen conexiones exclusivas a sus propias bases heterogéneas. Android solo utiliza el backend móvil. Django central no accede a ninguna base hospitalaria. Toda integración entre servidores debe usar HTTPS, JSON, autenticación de servicio y autorización por usuario, paciente, institución y operación.

## Estado actual

| Componente | Estado en la copia | Pendiente para integración desplegable |
|---|---|---|
| APIs hospitalarias | Tres Spring Boot independientes. Reservas, autorizaciones de origen, horarios, pagos simulados y REST disponibles; última suite 19/19 por hospital (57 en total) con H2. | MySQL y Keycloak reales no disponibles; la aceptación de Consent originado en otro hospital y su uso/revocación transversal aún requieren ledger/contrato seguro. |
| Admin/API central | Ingesta FHIR, idempotencia y auditoría; proyección de citas operativas de solo lectura con permiso separado. 18 pruebas pasan. | Migración 0005 y datos reales aún no aplicados a MySQL. |
| Backend móvil Django | Fan-out REST, intercambio/delegación Keycloak, FHIR R4B, central sync, disponibilidad, reservas, cancelación y pago simulado implementados; 30 pruebas pasan; el directorio y catálogos Android consumen REST de cada hospital. | Keycloak, hospitales y MySQL reales aún no disponibles para E2E. |
| Android | AppAuth y repositorio MVVM HTTP para horarios, reservas, pago simulado, citas y cancelación implementados; 66 pruebas pasan y APK debug actualizado. | No se instaló en dispositivo ni probó el flujo OIDC real contra servicios activos. |

No hay transferencia automática de tokens entre sistemas. Los JWT locales del backend móvil no deben reenviarse a los hospitales. La política de Keycloak debe emitir tokens de servicio/delegación con audiencia individual, `sub` del usuario cuando aplique, cliente autorizado y scopes explícitos (`fhir:write`, `clinical:read`). El token central y los tokens hospitalarios son destinos distintos. No se incluyeron secretos.

## Recepción central FHIR implementada

Base API: `POST /api/central/fhir/resources/`. Acepta solo los tipos FHIR R4B configurados: Patient, Condition, Observation, Encounter, MedicationRequest, AllergyIntolerance, Appointment y Consent. Requiere JWT Keycloak verificado por JWKS y claims de emisor, audiencia, expiración, `sub`, cliente autorizado y scope `fhir:write`.

```json
{
  "sourceHospital": "HOSPITAL-1",
  "sourcePatientId": "id-local-paciente",
  "sourceRecordId": "id-local-recurso",
  "sourceVersionId": "1",
  "sourceRecordedAt": "2026-11-24T12:00:00Z",
  "resource": { "resourceType": "Encounter", "id": "enc-123", "status": "finished" },
  "sourceData": { "recordId": "enc-123" }
}
```

Enviar `Idempotency-Key` (8–160 caracteres seguros). El destino devuelve `201` al guardar, `200` para repetición idéntica, `400` para JSON/fecha/FHIR inválidos, `401` sin JWT válido, `403` sin autorización, `409` para colisión con otro contenido y `503` si el validador FHIR no está instalado. Respuesta exitosa:

```json
{ "duplicate": false, "record": { "id": 1, "source_hospital": "HOSPITAL-1", "resource_type": "Encounter", "normalized_resource": { "resourceType": "Encounter", "id": "enc-123" } } }
```

La idempotencia está limitada al mismo hospital, paciente, registro y versión; un conflicto no sobrescribe el recurso. Se guardan tanto el JSON FHIR normalizado como los datos fuente disponibles, sin completar campos ausentes. No se afirma conformidad a un perfil nacional FHIR.

Lectura central: `GET /api/central/fhir/patients/{hospital}/{patientId}/?resourceType=Encounter&page=1&page_size=20` y detalle `GET /api/central/fhir/resources/{id}/`. Requieren scope `clinical:read` o el permiso Django `central_clinical.view_clinicalresource`; `is_staff` por sí solo no concede acceso clínico. Cada lectura permitida y cada intento de ingestión registrado genera auditoría sin almacenar tokens.

## Configuración

Admin central: copiar `ESSAID-ADMIN/.env.example` a una configuración local no versionada. Ajustar `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_HOST`, `SECRET_KEY`, `ALLOWED_HOSTS`, `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `ESSAID_CENTRAL_AUDIENCE` y `ESSAID_MOBILE_CLIENT_ID`. `ESSAID_TEST_SQLITE=true` habilita la base SQLite en memoria solo para pruebas.

Cada hospital conserva sus propias variables `DB_*`, `KEYCLOAK_*`, audiencia y cliente confiable documentados en su README. Para desarrollo local, cada MySQL debe inicializarse con el `schema.sql` y `seed.sql` de su hospital. No compartir usuarios JDBC, repositorios ni esquema entre hospitales.

Las semillas preservan esquemas heterogéneos y contienen el mismo paciente ficticio `user-ana` en los tres hospitales, expresado con columnas distintas. En una ejecución anterior se consultaron las cuatro bases locales y se verificó un paciente `user-ana` en cada base hospitalaria, tres historiales y tres atenciones en H3, y cero recursos clínicos centrales al momento de esa consulta. En esta sesión MariaDB no estaba escuchando en 3306. Se intentó iniciar el servicio existente de XAMPP sin cambiar su configuración; `mysqld` falló porque Windows denegó escritura sobre `C:\xampp\mysql\data\ibdata1`. No se modificaron tablas internas ni permisos del datadir.

## Trabajo de esta iteración — catálogos hospitalarios

Se añadieron modelos JPA y APIs equivalentes de servicios médicos a los tres proyectos. Cada respuesta comparte los campos `id`, `code`, `name`, `description`, `specialty`, `site`, `price`, `currency`, `active`, `accessType`, `authorizationRequired`, `paymentMode`, `conditions` y `sourceHospital`, omitiendo valores opcionales ausentes. Los hospitales conservan almacenamiento distinto: Hospital 1 usa `servicio_medico`, Hospital 2 `prestaciones`, Hospital 3 `medical_services`. Los cambios son aditivos y cada hospital incluye `migration-20261124-services.sql` con `CREATE TABLE IF NOT EXISTS`; las bases existentes no fueron alteradas.

Rutas nuevas (JWT válido para la audiencia propia de la API):

- `GET /api/servicios`: lista servicios activos del hospital local.
- `GET /api/servicios/{id}`: detalle local activo; devuelve 404 si no está disponible.
- `POST /api/admin/servicios`: requiere rol `ADMIN_HOSPITAL`; crea un servicio local y audita la acción. `ADMIN` central no concede este permiso.
- `PUT /api/admin/servicios/{id}`: requiere rol `ADMIN_HOSPITAL`; actualiza la configuración local existente y audita la acción.

Contrato de ejemplo: `{"code":"CARD-01","name":"Consulta cardiológica","description":"Control ambulatorio","specialty":"Cardiología","site":"Sede principal","price":90.00,"active":true,"accessType":"RESTRICTED","authorizationRequired":true,"paymentMode":"UPFRONT","conditions":"Autorización vigente requerida"}`. `price` se valida como decimal no negativo con dos decimales. También se rechazan combinaciones incoherentes: `DIRECT` exige `authorizationRequired:false`; `RESTRICTED` exige `true`. No se acepta el precio desde un cliente como autoridad financiera; la reserva y el pago simulado se implementan en la fase siguiente descrita abajo.

**Estado de esta fase:** Catálogo y contrato — IMPLEMENTADOS. Compilación Maven de los tres módulos y compilación de sus fuentes de prueba — PROBADAS (`-DskipTests test-compile`, JDK 24, Spring Boot 3.5.3). Suite de regresión H2 — PENDIENTE: los procesos se iniciaron, pero no finalizaron ni actualizaron reportes; se interrumpieron y no se cuentan como aprobados. Migraciones de servicio en las tres bases hospitalarias — PENDIENTES de ejecución MySQL. Horarios, autorizaciones clínicas, citas, coordinación, pagos, UI React y Android — PENDIENTES. Keycloak y flujo E2E — BLOQUEADOS hasta que el servicio y realm estén disponibles.

## Actualización de verificación — 24/11/2026

- Django central: `manage.py test central_clinical` ejecutó 14 pruebas y aprobó 14/14 con SQLite de prueba y validador FHIR instalado.
- Backend móvil: la suite ejecutó 21 pruebas. La primera ejecución detectó una prueba de filtros que enviaba la fecha UTC a un API configurado para fecha local de Lima. Se corrigió el test para usar `timezone.localtime()`; la repetición aprobó 21/21.
- Spring Boot: compilación Maven de los tres proyectos aprobada. `mvn test` llegó a inicializar cada contexto H2, pero no produjo reportes de la ejecución actual y fue interrumpido tras quedarse detenido después del aviso de auto-adjuntar Mockito. Por tanto, la regresión hospitalaria de este cambio no está aprobada.
- MariaDB local: no estaba escuchando en 3306. El intento de arranque de XAMPP terminó con “ibdata1 must be writable”; no se cambió ACL ni se tocaron tablas internas. Las cuatro bases estuvieron presentes en una inspección previa documentada, pero no se pudieron volver a leer ahora.
- Keycloak: no disponible para autenticación real en la presente verificación; no se pudo comprobar realm ni token exchange.

**Intervención requerida para repetir integración real:** iniciar MariaDB desde el panel XAMPP con una cuenta de Windows que ya tenga escritura sobre `C:\xampp\mysql\data`; si continúa el error, revisar el acceso al directorio con el administrador local, sin recrear `ibdata1` ni reparar tablas internas. Para Keycloak, iniciar una instancia existente con realm `essaid`, o proporcionar su URL local y clientes/audiencias/scopes configurados conforme a `KEYCLOAK-SETUP.md`; no colocar secretos en el repositorio.

## Cómo completar el flujo

1. Provisionar el realm ESSAID y los clientes/audiencias/scopes según `KEYCLOAK-SETUP.md`; el token de usuario debe tener `sub` correspondiente al sujeto enlazado en cada hospital y autorizar el token exchange. Mantener secretos solo en variables de entorno.
2. Con MariaDB iniciado, volver a verificar las cuatro bases existentes e inyectar variables de conexión independientes. No recrear ni borrar bases; una inspección previa encontró los cuatro nombres esperados y se guardaron dumps de recuperación.
3. Ejecutar los servicios y validar el flujo del cliente OIDC Android, backend móvil, tres APIs, ingestión FHIR central y posterior lectura Android con MySQL y Keycloak activos.

## Verificación realizada en este workspace

- `ESSAID-MOVIL/backend`: `manage.py check` y suite completa: 21 pruebas pasan; incluye normalización/validación con `fhir.resources==8.3.0` (FHIR R4B), fallo de token incompatible, disponibilidad parcial y lectura de caché autorizada.
- `ESSAID-ADMIN`: `manage.py check`, migraciones y `makemigrations --check --dry-run` ejecutados con backend SQLite de pruebas; 14 pruebas de `central_clinical` pasan con los modelos reales de `fhir.resources==8.3.0`, sin simular el validador.
- Las migraciones centrales se probaron solo en SQLite en memoria. Esto no prueba el dialecto ni la persistencia MySQL.
- Antes del catálogo, las pruebas hospitalarias pasaron (13 por proyecto) con JDK 24 y H2. En esta iteración compilaron las fuentes actualizadas y sus tests (`test-compile`); la ejecución de regresión actual no se completó y está pendiente. H2 verifica la capa de aplicación, no MySQL.
- Android: `testDebugUnitTest assembleDebug` terminó exitosamente con Gradle 9.4.1, JDK 24 y Android SDK instalado; 62 pruebas pasaron, incluidas pruebas de parser de expedientes, sin fallas. APK generado en `ESSAID-MOVIL/app/build/outputs/apk/debug/app-debug.apk`. La primera pasada reveló un placeholder de AppAuth faltante; se vinculó el scheme al redirect URI en Gradle y se repitió exitosamente.
- Existe MariaDB 13.0.2 de XAMPP en `C:\xampp\mysql\bin`. En una verificación previa las cuatro bases objetivo sí fueron consultadas. En la verificación actual `mysqld` no inicia porque no puede escribir `C:\xampp\mysql\data\ibdata1`; por ello no se confirmó el estado actual de los esquemas ni las advertencias anteriores de `mysql.event`, modo SQL estricto y restricciones `LOWER()` de Django. No se alteraron tablas internas ni configuración global. Keycloak tampoco está disponible para autenticación real.
- No se verificó el extremo a extremo ni deben considerarse listas las cuatro conexiones reales hasta iniciar/configurar MySQL y Keycloak y repetir las pruebas integradas.

## Endpoints del flujo implementado

- Hospitales: el backend móvil consume las rutas existentes `GET /api/pacientes/me`, `GET /api/pacientes/{id}/antecedentes` y `GET /api/pacientes/{id}/atenciones`, con sujeto autenticado y token de audiencia delegada por hospital.
- Backend móvil: `GET /api/paciente/expediente-hospitales/` inicia consulta federada, normaliza recursos y devuelve estado por hospital y registros centrales; `GET /api/auth/identity/` resuelve identidad OIDC para Android.
- Central Django: `POST /api/central/fhir/resources/`, `GET /api/central/fhir/me/?hospital=...` y `GET /api/central/fhir/resources/{id}/`.
- La autorización central y móvil se limita al sujeto del token verificado. Una denegación explícita no sirve datos de caché; la caché solo se usa ante fallo de disponibilidad y para el mismo sujeto autorizado.

## Avances siguientes — horarios, autorizaciones y reservas (24/11/2026)

Esta sección reemplaza los estados anteriores marcados como pendientes para horarios y autorizaciones. No se alteraron las bases de datos físicamente: los cambios de tablas están en `schema.sql` y en migraciones SQL aditivas para ejecución explícita cuando MariaDB vuelva a estar disponible.

### Hospitales Spring Boot

- Cada hospital mantiene entidades y nombres propios para agendas: `medico_horario`, `doctor_calendar`, `practitioner_schedules`; autorización: `autorizacion_medica`, `permisos_medicos`, `clinical_authorizations`; citas: `citas_medicas`, `citas_h2`, `medical_appointments`.
- Horarios: `GET /api/admin/horarios`, `POST /api/admin/horarios`, `PUT /api/admin/horarios/{id}` requieren `ADMIN_HOSPITAL`; `GET /api/servicios/{code}/disponibilidad?desde=YYYY-MM-DD&hasta=YYYY-MM-DD` devuelve espacios locales ocupados/expuestos, con límite de 90 días.
- Autorizaciones: `POST /api/autorizaciones`, `PUT /api/autorizaciones/{id}`, `POST /api/autorizaciones/{id}/revocar`, `GET /api/pacientes/{id}/autorizaciones`, `GET /api/autorizaciones/validar?serviceCode=...`. La emisión/modificación/revocación exige rol médico, relación asistencial vigente y vínculo a antecedente/paciente/servicio locales; la reserva exige autorización vigente y hospital destino permitido para servicios restringidos.
- Citas: `POST /api/citas/reservas` vincula el JWT del propio paciente y no admite un ID de paciente desde el cliente. `operationRef` hace idempotente la repetición; se bloquea la fila de horario para competir por el último espacio; la reserva expira a los 10 minutos. `GET /api/pacientes/me/citas`, `POST /api/citas/{id}/cancelar` y `POST /api/citas/{id}/confirmar` muestran, cancelan y confirman; confirmar requiere `SCOPE_booking:confirm`. Disponibilidad excluye reservas vigentes y confirmadas. Acciones de cita quedan auditadas.
- El precio y modo de pago se toman del servicio local al reservar y se guardan como snapshot. El cobro simulado y la confirmación vinculada al resultado de pago siguen pendientes; los estados de reserva no deben interpretarse como pago aprobado.
- Cada esquema tiene `migration-20261124-schedules.sql`, `migration-20261124-authorizations.sql` y `migration-20261124-appointments.sql`. Se añadió `CREATE TABLE IF NOT EXISTS` a `schema.sql`; no se ejecutaron migraciones sobre los MySQL existentes.

### Delegación REST, FHIR y central

- El backend móvil puede consultar disponibilidad mediante `GET /api/paciente/hospitales/{HOSPITAL-n}/servicios/{serviceCode}/disponibilidad/?desde=...&hasta=...`, reservar mediante `POST /api/paciente/hospitales/{HOSPITAL-n}/citas/reservas/` y cancelar mediante `POST /api/paciente/hospitales/{HOSPITAL-n}/citas/{appointmentId}/cancelar/`. Estas rutas requieren JWT de usuario Keycloak con rol `PACIENTE`; el backend cambia el token por un token delegado con audiencia y scope del hospital. El hospital vuelve a comprobar propiedad/autorización.
- La consulta federada del expediente ahora solicita autorizaciones y citas propias, las normaliza con modelos reales `fhir.resources.R4B.Consent` y `Appointment`, y envía cada recurso a Django central por HTTP JSON. El validador central permite esos tipos FHIR R4B; migración `central_clinical.0004_appointment_consent_fhir_types`.
- `POST /api/central/fhir/resources/` recibe `idempotencyKey` dentro del envelope y mantiene deduplicación. La reserva responde aunque la sincronización central quede pendiente; la respuesta indica `centralSync` y un código de error seguro. El siguiente ciclo de expediente puede reintentar la sincronización. No hay transacción distribuida entre hospitales y central.

### Pruebas reales de esta iteración

- Hospital 1, 2 y 3: `mvn test`, cada uno con H2 de perfil test y proceso fork con javaagent explícito de Mockito: **18/18**, **18/18** y **18/18**, cero fallos y errores. Incluyen crear/consultar reserva, idempotencia y rechazo de doble reserva. Los primeros intentos del test recién agregado encontraron un 500 en la repetición idempotente; se corrigió comparando IDs locales ya vinculados al usuario. No se declara MySQL probado con H2.
- Backend móvil: `manage.py test api`: **25 pruebas aprobadas** en SQLite local de Django de pruebas, con normalización R4B real, delegación REST simulada a nivel de cliente HTTP y manejo parcial. Esto no prueba una instancia real Keycloak ni llamadas hospitalarias activas.
- Central Django: `ESSAID_TEST_SQLITE=true manage.py test central_clinical`: **15/15** aprobadas, incluyendo validación real R4B de Appointment y Consent. Una ejecución previa contra MySQL no pudo conectar a `127.0.0.1:3306` (Windows 10013); SQLite es exclusivamente una regresión del código.
- No se han actualizado ni probado en esta fase los paneles React ni Android. Android ya tiene AppAuth/Keycloak, pero su flujo de citas todavía utilizaba un datasource simulado al comenzar esta fase; la conexión real de UI sigue pendiente.

### Bloqueos y trabajo restante

- MariaDB actual: el puerto 3306 no acepta conexión y el intento anterior de iniciar XAMPP falló por acceso de escritura denegado a `C:\xampp\mysql\data\ibdata1`. No se alteraron archivos internos de MySQL, permisos, bases ni credenciales. Las cuatro conexiones siguen sin poder verificarse ahora.
- Keycloak no escucha actualmente en 8080. Sin el servidor/realm no se puede probar firma, token exchange, audiencias, scopes, clientes o roles reales; no se deshabilitó seguridad.
- Pendiente: pagos simulados ligados a modalidad del servicio; integración visual React con citas hospitalarias; validación de pago antes de confirmar; cerrar el flujo Android con disponibilidad/reserva/cancelación real y caché central autorizada; migrar MySQL con controles de duplicado; sincronización real y prueba E2E. La administración React actual usa su módulo Django de agenda y todavía no gestiona reservas locales hospitalarias.
- No se efectuó commit ni push. El punto de recuperación previo permanece en `recovery-points/essaid-pre-features-20261124.zip`.

## Actualización de avance — 25/11/2026

Se cerró la implementación local de citas, disponibilidad, autorizaciones y pagos simulados en los tres hospitales. Cada proyecto conserva su modelo y tablas propias; la reserva mantiene bloqueo de cupo e idempotencia, y los servicios UPFRONT/ONLINE requieren un pago simulado local antes de confirmar. La pasarela de pago real no forma parte de esta simulación. El backend móvil expone disponibilidad, reserva, cancelación y pago delegado por REST, valida Appointment/Consent mediante `fhir.resources` R4B y sincroniza best-effort con Django central. Android ahora usa un datasource HTTP hacia el backend, dentro de MVVM/Repository, para consultar horarios, reservar, cancelar y listar las citas FHIR almacenadas.

### Pruebas terminadas en esta actualización

- Hospitales Spring Boot: los tres `mvn test` terminaron con `BUILD SUCCESS`; 19/19 pruebas por hospital (57 en total), con H2. Incluyen reserva temporal, idempotencia, rechazo de doble reserva y pago simulado idempotente. No es una prueba MySQL.
- Backend móvil: `manage.py test api` ejecutó 26 pruebas y pasó 26/26 en base temporal de pruebas. Los hospitales/Keycloak se sustituyen por cliente HTTP de prueba, por lo que no verifican conectividad real.
- Django central: `manage.py test central_clinical` pasó 15/15 con SQLite de pruebas y el validador real `fhir.resources`; `makemigrations --check --dry-run` informó `No changes detected`. No se probó persistencia MySQL.
- Android: `gradlew --no-daemon testDebugUnitTest assembleDebug` terminó `BUILD SUCCESSFUL`; 66 pruebas, cero fallas/errores, APK debug generado. No se instaló en un dispositivo ni se ejecutó contra servicios reales.

### Servicios, panel y límites de integración

En la comprobación final, los puertos locales 3306 (MariaDB) y 8080 (Keycloak) no estaban escuchando. Las migraciones hospitalarias nuevas y las migraciones centrales no se aplicaron a MySQL en esta sesión. El intento previo de inicio de MariaDB terminó por denegación de escritura sobre `ibdata1`; no se modificaron archivos internos, ACL ni configuración global. Sin MariaDB y Keycloak no se puede acreditar login/token exchange, conexión de las cuatro bases, persistencia central real, disponibilidad parcial real ni recorrido E2E.

El panel React sigue administrando la agenda que pertenece a Django central. No añadí las reservas hospitalarias al panel de administración: el backend no presenta un endpoint agregado de administración para esas reservas y exponer recursos clínicos al rol ADMIN violaría el límite de permisos (ADMIN no implica acceso clínico). Es necesario definir un rol/alcance clínico de agenda y un contrato agregado seguro antes de conectar esa vista. Android sí usa el datasource HTTP implementado, pero su recorrido real espera servicios activos y token delegado Keycloak.

Sin cambios en la independencia de las cuatro bases. No se instalaron programas; no hubo commit ni push. El punto de recuperación anterior sigue disponible en `recovery-points/essaid-pre-features-20261124.zip`.

## Avance de integración y pantallas — 25/11/2026 (última revisión)

La disponibilidad continúa bloqueada: no hay listeners en 3306 (MariaDB), 8080 (Keycloak), 8081–8083 (hospitales), 8000/8001 (Django) ni 5173 (Vite). El Service Control Manager tampoco permite enumerar servicios desde este proceso. El binario MariaDB de XAMPP existe, pero el intento previo no pudo escribir `C:\xampp\mysql\data\ibdata1`; no se tocaron archivos internos ni ACL. Por esta razón no se ejecutaron migraciones MySQL, no se arrancaron los servicios y no hay resultado E2E real ni validación de token exchange.

### Funcionalidades nuevas y regresión

- Mobile backend: el directorio y los catálogos hospitalarios ahora consultan REST por hospital con delegación `patient:read`; la respuesta no inventa dirección/teléfono. Reserva `IN_PERSON` y `POST_SERVICE` confirma mediante scope `booking:confirm`; `UPFRONT` queda sujeto al pago simulado. `INSURANCE` se deja explícitamente como hold pendiente de revisión de cobertura.
- Normalización Consent R4B: la copia incluye código de servicio, alcance, médico emisor y periodo cuando están disponibles, junto con los datos fuente originales en la central. Android incluye consulta solo lectura de autorizaciones y presenta hospital/estado/última sincronización; no permite que el paciente las modifique.
- Android: directorio y catálogo salen del backend real cuando `essaid.useMockApi=false`; la pantalla de citas permite elegir hospital y servicio reales. Mantiene componentes Jetpack Compose Material 3. En `UPFRONT` el pago simulado aún ocurre desde el datasource de reserva; no hay pantalla de pasarela ni sandbox real. La selección de servicios restringidos se bloquea en la app hasta que exista importación/aceptación interhospitalaria segura.
- Django central y React: `GET /api/central/operations/appointments/` presenta solo datos operativos de los recursos Appointment ya sincronizados, con referencia de paciente seudonimizada y permiso separado `central_clinical.view_appointment_operations` o scope `booking:operations:read`. No incluye diagnóstico/justificación y la vista React es de solo lectura. Es una proyección central, no consulta en vivo ni fuente de verdad; la edición antigua de agendas centrales dejó de usarse desde la pantalla de citas React, pero sus endpoints legado permanecen para compatibilidad.
- Pruebas actuales: hospitales 19/19 cada uno; backend móvil 30/30; Django central 18/18; Android 66/66 y `assembleDebug` exitoso. Total actual: 171 pruebas aprobadas (las 164 anteriores se conservaron y se añadieron 7 casos). Django central/móvil usan SQLite de prueba y el validador FHIR R4B real; los tres hospitales usan H2. Ninguna de estas pruebas sustituye MySQL/Keycloak.
- Android APK debug actualizado: `ESSAID-MOVIL/app/build/outputs/apk/debug/app-debug.apk`. La compilación conserva advertencias deprecadas de `Modifier.menuAnchor`; no impidieron el build.
- React: la dependencia `frontend/node_modules` no existe y el `package.json` no define build/test; no se instalaron dependencias. El código React no se pudo compilar ni verificar con navegador.

### Brecha de autorización entre hospitales

El médico emisor conserva su autorización original y la consulta federada puede almacenar su copia Consent en Django central. La API receptora todavía no importa ese Consent firmado como autorización local ni consume un ledger central de usos. Hoy cada hospital solo acepta autorizaciones de su tabla local. Por tanto, no es correcto afirmar que una autorización emitida en H1 ya autoriza una reserva en H2/H3. Para hacerlo con seguridad falta implementar la transferencia desde la copia central autenticada, validación de emisor, destino/servicio/estado y expiración, sincronización de revocación y un control atómico de usos compartido para impedir sobreutilización entre hospitales. Mientras falte ese contrato, las reservas restringidas interhospitalarias quedan pendientes y la app no las presenta como disponibles.

### Pagos y preparación sandbox

Se conservan pagos simulados idempotentes solo para `UPFRONT`. `IN_PERSON` y `POST_SERVICE` no se cobran al reservar. `INSURANCE` necesita validación externa de cobertura y permanece pendiente. No hay SDK/contrato/adaptador de sandbox ni credenciales de comercio; no se realizaron cobros reales. El ambiente sandbox queda pendiente de definir pasarela, URL sandbox, cliente/secretos en variables de entorno y callbacks verificables.

### Intervención para continuar integración real

1. Abre **XAMPP Control Panel** con una cuenta de Windows que ya tenga permiso sobre el directorio de datos y pulsa **Start** en MySQL. No borres/recrees `ibdata1` ni bases. Si vuelve a aparecer `ibdata1 must be writable`, pide al administrador del equipo revisar el acceso de la cuenta de servicio a `C:\xampp\mysql\data`; no hace falta cambiar permisos globales.
2. Inicia la instancia Keycloak ya existente en `http://localhost:8080`, realm `essaid`, con los clientes/scopes descritos en `KEYCLOAK-SETUP.md`. Mantén el secreto `ESSAID_MOBILE_CLIENT_SECRET` solo en el entorno local excluido de Git.
3. Cuando ambos servicios estén disponibles, se verifican primero las bases `hospital_nacional_arzobispo_loayza`, `hospital_nacional_cayetano_heredia`, `hospital_nacional_dos_de_mayo`, `bd_essaid_central`; después se aplican las migraciones SQL/Flyway pendientes, se levantan APIs y se repite E2E. No se deben recrear las bases ni mezclar conexiones.

No se realizaron commits ni push. El punto de recuperación anterior permanece en `recovery-points/essaid-pre-features-20261124.zip`.

### Revalidación local adicional — 25/11/2026

- Se repitieron `manage.py test api --verbosity 1` en `ESSAID-MOVIL/backend` y `manage.py test central_clinical --verbosity 1` en `ESSAID-ADMIN`: **30/30** y **18/18**, respectivamente; ambos procesos terminaron con código 0 y sin errores de system check.
- Se consultaron nuevamente los listeners: 3306, 8080, 8081–8083, 8000, 8001 y 5173 siguen sin escuchar. Esto confirma que no se pudo avanzar a migraciones MySQL ni a la prueba entre servicios en esta revalidación.
- El frontend React está en `ESSAID-ADMIN/frontend`; `node_modules` no está presente y no se instalaron dependencias, por lo que continúa sin compilación verificada.

## Diagnóstico del login Android y MySQL — 25/11/2026

- La conexión TCP a MariaDB/XAMPP respondió como MariaDB 13.0.2 y las consultas `SELECT` de solo lectura confirmaron que existen `mihospital_db` y `bd_essaid_central`. En `mihospital_db` hay 6 cuentas Django activas y 5 perfiles ESSAID vinculados (3 pacientes y 2 médicos); todos los perfiles tienen correo y rol, y los correos coinciden con las cuentas vinculadas. Hay una cuenta activa sin perfil ESSAID, que no puede iniciar sesión por el contrato móvil. La cuenta ficticia publicada como demo en el README no está en la base viva; no se modificaron usuarios ni se importó el dump.
- `bd_essaid_central` tiene 0 cuentas y 0 perfiles. Esto no impide la autenticación móvil: el endpoint de contraseña se valida contra `mihospital_db`; la central de ESSAID es otra base. No se deben copiar usuarios entre bases para resolver este login.
- Se comprobó la configuración efectiva de Django al iniciar sin variables: `DB_ENGINE` cae a SQLite y el nombre es `ESSAID-MOVIL/backend/db.sqlite3`. El archivo `.env.example` no se carga automáticamente y no hay `.env` local. Por ello una ejecución normal de `runserver` puede no autenticar a los usuarios de MySQL.
- El servidor que ocupa 8000 es otro Django (`ESSAID.wsgi.application`, central). `POST /api/auth/token/` allí devolvió 404. Desde el Pixel 8 (Android 15), el alias `10.0.2.2:8000` sí era alcanzable, pero Django respondió 400 `DisallowedHost` porque el alias no estaba permitido.
- Corrección local: el backend móvil ahora permite `10.0.2.2` solo en el `ALLOWED_HOSTS` de desarrollo; el APK debug apunta a `http://10.0.2.2:8001` y el backend móvil se inicia en `127.0.0.1:8001`. Se añadió `backend/run-local-mysql.ps1`, que solicita el usuario y contraseña MySQL de forma interactiva, verifica conexión sin migrar ni escribir y luego inicia Django. No guarda el secreto.
- Android ya no descarta una sesión válida cuando el selector inicial estaba en el rol distinto al devuelto por Django; al elegir el apartado que corresponde conserva la sesión y el rol del backend sigue siendo la autoridad.
- Se verificó en el emulador la instalación y apertura de EssAid en la pantalla de login. Una petición HTTP desde el mismo Android a `10.0.2.2:8001` llegó a la ruta Django y obtuvo respuesta JSON 400 para un cuerpo vacío, ya sin `DisallowedHost`. El POST real con la cuenta demo ausente devolvió 401 al consultar `mihospital_db`, respuesta esperada para credenciales que no existen. No se ingresó ni se almacenó contraseña de ningún usuario real.
- La app usa `DjangoJwtLoginHttpClient` (HTTP JSON, `POST /api/auth/token/`, campos `email`/`password`) y no Retrofit. La respuesta esperada es `{access, refresh, user:{id,nombre,apellido,rol}}`, que el cliente consume. Tiene permiso `INTERNET`; HTTP sin TLS queda habilitado solo en build debug. El login local SimpleJWT es independiente del botón Keycloak OIDC; Keycloak no intercepta el endpoint de contraseña. Keycloak no respondió en `localhost:8080`, así que no se verificó login centralizado. El flujo OIDC requiere que exista la identidad en Keycloak y que su correo/rol coincida con una cuenta activa y perfil ESSAID.
- Suite móvil Django repetida: **30/30**. Android `testDebugUnitTest assembleDebug`: **66 pruebas**, cero fallos; build exitoso y APK actualizado instalado en el emulador. El cambio de `ALLOWED_HOSTS` no usa migraciones.
- El log de MariaDB contiene advertencias de definición incompatible en tablas internas (`mysql.event` y `mysql.column_stats`), aunque las consultas de las tablas de aplicación sí respondieron. Un intento de lanzar una segunda instancia sobre el mismo datadir falló con `ibdata1 must be writable`; no se modificaron archivos internos, permisos, cuentas ni esquemas.
- Para validar la ruta HTTP sin alterar datos se levantó brevemente Django enlazado a loopback y se apagó tras la prueba. Las variables temporales de conexión no se guardaron en archivos ni en el código. La herramienta de inicio entregada solicita la cuenta MySQL existente y evita dejar esa configuración temporal.
- Limitación restante: el usuario no proporcionó credenciales para probar su cuenta real y no ingresé contraseñas por él. La pantalla de login queda abierta en el emulador. Inicia `ESSAID-MOVIL/backend/run-local-mysql.ps1`, introduce el usuario y contraseña de la cuenta MySQL que ya utilizas en XAMPP y luego prueba en el emulador el correo/contraseña existentes en `mihospital_db`. Si sus contraseñas están almacenadas como hashes Django y el perfil está vinculado, no es necesario recrear la cuenta ni copiarla a Keycloak para el login local.
