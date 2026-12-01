# Plan de migración EssAid a Supabase PostgreSQL

## Bases y servicios

| Proyecto Supabase | Base MariaDB local | Aplicación propietaria |
| --- | --- | --- |
| `essaid-central` | `bd_essaid_central` | `ESSAID-ADMIN` gestiona migraciones; Django móvil comparte los datos y añade su API clínica. |
| `essaid-hospital-loayza` | `hospital_nacional_arzobispo_loayza` | Spring Boot hospital 1 |
| `essaid-hospital-cayetano-heredia` | `hospital_nacional_cayetano_heredia` | Spring Boot hospital 2 |
| `essaid-hospital-dos-de-mayo` | `hospital_nacional_dos_de_mayo` | Spring Boot hospital 3 |

Las cuentas de Supabase están divididas entre dos organizaciones. Eso no cambia
el destino de cada servicio; cada aplicación debe recibir únicamente la
conexión privada de su base.

## Preparación ya incorporada

- Los dos proyectos Django aceptan `DB_ENGINE=postgresql` y requieren nombre,
  usuario, contraseña y host. PostgreSQL usa SSL requerido por defecto.
- Ambos backends incluyen `psycopg`; los tres proyectos Spring incluyen el
  controlador PostgreSQL y detectan el dialecto mediante JDBC.
- Las conexiones siguen siendo exclusivas del servidor. No se deben incluir en
  el bundle de Vercel, en variables `VITE_*`, ni en Android.
- `ESSAID-ADMIN` es propietario de las migraciones de perfiles compartidos.
  `usuarios.0012_mobile_shared_clinical_identity` agrega los campos clínicos
  móviles que falten y valida que las tablas compartidas tengan sus columnas.
  La migración no elimina tablas ni datos al revertirse.
- Para cada hospital hay una referencia `schema.postgresql.sql` y versiones
  PostgreSQL de las migraciones `20261124` y `20261126`. Son DDL de esquema,
  no copian registros ni se han ejecutado contra Supabase.

## Respaldo local creado

El respaldo lógico de las cuatro bases se creó en
`%USERPROFILE%\EssAid-backups\20261201-054448`. Tiene archivos SQL separados,
`manifest.json` con conteos por tabla y SHA-256, y el marcador `COMPLETE`.
Los cuatro hashes se verificaron contra el manifiesto. La carpeta está fuera
del repositorio y sus ACL se limitaron al usuario local, SYSTEM y
Administrators. Las rutinas y eventos no se incluyeron; los triggers sí.
Conserva esta copia sin subirla a Git, Vercel ni a servicios de archivos
compartidos: contiene datos personales y clínicos.

Para repetir el respaldo después de nuevos cambios locales:

```powershell
& .\.venv-qa314\Scripts\python.exe .\tools\backup_local_databases.py
```

El script pide la contraseña de MariaDB de forma oculta y genera otra carpeta
con fecha y hora.

## Importación inicial con pgloader

La herramienta conecta MariaDB directamente con PostgreSQL y convierte tanto
el esquema como los registros. No se sube el archivo SQL a una página web. La
guía de Supabase recomienda pgloader y la conexión Session Pooler para MySQL;
el importador de Supabase debe ejecutarse desde un equipo controlado porque
la fuente está en localhost.

1. Abre Docker Desktop y espera a que el motor indique que está funcionando.
   En este equipo Docker está instalado, pero el motor todavía no estaba
   iniciado al preparar esta guía.
2. En Supabase, abre el proyecto destino, pulsa **Connect** y copia la cadena
   de **Session pooler** (no la contraseña aquí). Para cada base usa el host,
   puerto, usuario y base que muestra el proyecto; agrega `sslmode=require`.
3. Crea una carpeta privada `%USERPROFILE%\EssAid-migration` y dentro un
   archivo `.load` por proyecto. Ejemplo para la base central:

```lisp
LOAD DATABASE
  FROM mysql://root:<MYSQL_PASSWORD_URL_ENCODED>@host.docker.internal:3307/bd_essaid_central
  INTO postgres://<SUPABASE_USER>:<SUPABASE_PASSWORD_URL_ENCODED>@<SESSION_POOLER_HOST>:5432/postgres?sslmode=require
  WITH include no drop, create tables, create indexes, reset sequences, foreign keys;

ALTER SCHEMA 'public' OWNER TO 'postgres';
```

   Reemplaza los marcadores usando los datos privados de cada proyecto. Si una
   contraseña tiene caracteres reservados de URL, codifícala antes de ponerla
   en la URI. No guardes estos archivos dentro del repo ni los compartas. Para
   los otros tres archivos cambia la base origen, el host/usuario/clave del
   proyecto de destino:

   - `hospital_nacional_arzobispo_loayza` → proyecto `essaid-hospital-loayza`.
   - `hospital_nacional_cayetano_heredia` → proyecto `essaid-hospital-cayetano-heredia`.
   - `hospital_nacional_dos_de_mayo` → proyecto `essaid-hospital-dos-de-mayo`.

4. Con Docker ya iniciado, ejecuta **uno por vez** desde PowerShell:

```powershell
$folder = "$env:USERPROFILE\EssAid-migration"
docker run --rm --mount "type=bind,source=$folder,target=/work,readonly" `
  ghcr.io/dimitri/pgloader:latest pgloader /work/central.load
```

   Repite el comando para cada `.load`, cambiando el nombre final. No añadas
   `include drop`: pgloader puede eliminar tablas de destino si se reintenta.
   Cada proyecto debe estar vacío; si una ejecución falla, detente y revisa el
   informe antes de reintentar o limpiar cualquier destino.
5. Conserva el informe de pgloader y compara los conteos con `manifest.json`.
   Si hay tablas, columnas o filas omitidas, no conectes aún las aplicaciones.
   Primero resolver el historial Django compartido del proyecto central y
   validar cada esquema hospitalario en una copia. Solo después configurar los
   backends y probar lectura/autenticación.

## Orden obligatorio de migración

1. Hacer un respaldo verificable de MariaDB y detener temporalmente escrituras.
2. Hacer primero un ensayo desde una copia restaurable de `bd_essaid_central`.
   Inspeccionar el historial `django_migrations` y el esquema real; ambos
   backends comparten la app `usuarios`, por lo que no se debe importar ni
   marcar a ciegas un historial de migraciones distinto. Resolver cualquier
   divergencia antes de tocar el proyecto destino.
3. Migrar la copia al proyecto central con una herramienta MySQL→PostgreSQL
   ejecutada desde un equipo controlado. Conservar IDs, claves foráneas,
   restricciones, JSON y `django_migrations`. Comparar tablas y conteos con el
   origen. `usuarios.0012` completa objetos móviles faltantes solo cuando la
   estructura compartida está completa; una tabla parcialmente importada debe
   detenerse y corregirse antes de seguir.
4. Configurar ambos Django con la conexión central de Session Pooler. Ejecutar
   las migraciones de `ESSAID-ADMIN` primero y luego las de `ESSAID-MOVIL`.
   Confirmar login, perfiles, permisos, consentimientos, auditoría, citas y
   lectura del historial antes de habilitar escritura.
5. Repetir el ensayo, respaldo, importación y conteo para cada base hospitalaria,
   una por vez. Migrar esquema y datos desde la base propia de ese hospital; no
   mezclarlos en la central. Los archivos `schema.postgresql.sql` son DDL base
   para preparar un destino vacío. Las migraciones `20261124` y `20261126`
   tienen dependencias entre sí; validar su orden y compatibilidad con el
   esquema importado en un clon antes de aplicarlas. No aplicar DDL base sobre
   una importación que ya creó tablas sin revisar conflictos. Mantener Hibernate
   en `ddl-auto=validate`.
6. Cambiar en los servidores las variables privadas `DB_URL`/`DB_USERNAME`/
   `DB_PASSWORD` de Spring y `DB_ENGINE`/`DB_HOST`/`DB_PORT`/`DB_NAME`/
   `DB_USER`/`DB_PASSWORD` de Django. Vercel solo necesita las URLs públicas
   HTTPS de las APIs.
7. Verificar una copia funcional de cada servicio y conservar el respaldo
   local hasta cerrar la ventana de observación.

## No migrar hasta cumplir estos puntos

- Las capturas actuales no contienen contraseñas, y no hay credenciales de
  Supabase guardadas en este repositorio. No pegarlas en el chat ni en Git.
- La migración central depende de los estados compartidos de `django_migrations`.
  No se debe asumir que un `migrate` resuelve por sí solo historiales divergentes
  entre los dos proyectos Django. Se necesita preflight del historial y una
  estrategia de baseline respaldada por el esquema real.
- Los `schema.sql` originales de hospitales son MySQL (`AUTO_INCREMENT`,
  `USE`, `UNIQUE KEY`, índices inline y `DATETIME(6)`). Usar solamente las
  variantes PostgreSQL generadas tras revisarlas en una instancia de ensayo;
  el convertidor incluido cubre el DDL simple del repositorio y no es un
  cargador universal de datos ni sustituye una validación del esquema.
- Los datos ficticios de presentación (`Atencion.es_sintetica=true`) deben
  excluirse de cualquier carga clínica de producción.
- El backend de Django central necesita un host público HTTPS para las webs en
  Vercel; la base de datos no se conecta directamente desde Vercel ni desde el
  cliente Android.

El cambio queda preparado a nivel de configuración y compatibilidad de
perfiles. La carga real de datos y el corte de tráfico se hacen solo después de
tener las conexiones privadas y verificar respaldos, esquemas y conteos.
