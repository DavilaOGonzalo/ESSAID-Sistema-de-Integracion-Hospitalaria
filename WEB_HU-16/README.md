# ESSAID Web en la integración

La interfaz React conserva su diseño y se ejecuta en `http://127.0.0.1:5174` con `npm run dev` dentro de `frontend`. El proxy Vite envía `/api` al Django móvil en `http://127.0.0.1:8001`; `VITE_API_URL` permite cambiar el destino al desplegar. El navegador no abre conexiones MySQL.

Registro e inicio de sesión usan `bd_essaid_central` mediante `/api/auth/register/` y `/api/auth/token/`. Hospitales, servicios, disponibilidad, citas y pagos de prueba pasan por el backend móvil a la API del hospital dueño. La lista de citas lee las agendas hospitalarias; expedientes propios se consultan desde la copia FHIR autorizada en Django central. No se usa `essaid_db` para estos flujos.

El backend Spring Boot original se conserva en `backend` para revisar sus contratos, pero no se debe levantar como servicio integrado: mantiene modelos y rutas locales incompatibles con la fuente oficial. Su configuración copiada desactiva la carga demo, exige secreto externo y valida el esquema sin crearlo. Las pantallas médicas/administrativas del frontend que dependían de ese backend presentan un error explícito hasta migrar sus operaciones con permisos y contratos REST equivalentes. No migrar ni borrar `essaid_db` automáticamente.
