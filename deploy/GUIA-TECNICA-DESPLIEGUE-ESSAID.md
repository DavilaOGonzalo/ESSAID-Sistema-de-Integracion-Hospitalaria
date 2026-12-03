# Guía técnica de despliegue ESSAID

## Alcance
La referencia desplegable es `deploy/oracle/compose.yml`: Keycloak 26.8.2 con PostgreSQL propio, backend Django central, backend Django de identidad/móvil, Django administrativo, tres APIs Spring Boot, sync worker y Caddy. Cada hospital y el núcleo usan bases distintas. La configuración usa TLS y secretos por variable.

## Requisitos
- VM Linux x86_64 con Docker Engine y Compose v2. DNS para dominios de API e identidad. Exponer solo TCP 80/443 y opcional UDP 443 para HTTP/3. Compose asigna hasta 2 GB a Keycloak, 768 MB por Django y 1 GB por API hospitalaria; reservar al menos 8 GB de RAM y almacenamiento persistente respaldado.
- PostgreSQL central y tres bases hospitalarias accesibles desde la VM por TLS. Keycloak usa su PostgreSQL del compose.
- Para compilar localmente: Python según `.python-version`; `ESSAID-ADMIN/requirements.txt`, `ESSAID-MOVIL/backend/requirements.txt`; JDK 21 y Maven 3.9+; Node y npm; Android Studio y Gradle.

## Bases de datos
1. Crear bases y usuarios con privilegios mínimos. Mantener la base central, Loayza, Cayetano Heredia y Dos de Mayo aisladas.
2. Configurar `CENTRAL_DB_HOST/USER/PASSWORD`, `LOAYZA_DB_HOST/USER/PASSWORD`, `CAYETANO_DB_HOST/USER/PASSWORD` y `DOSDEMAYO_DB_HOST/USER/PASSWORD`. Puerto PostgreSQL 5432 y `DB_SSLMODE=require`.
3. Aplicar migraciones Django en los servicios central y móvil/admin según `ESSAID-ADMIN/README.md` y `ESSAID-MOVIL/backend/README.md`. Inicializar el esquema de cada hospital según sus entidades JPA. Respaldar antes de cargar datos.
4. No compartir PostgreSQL de Keycloak con datos clínicos.

## Variables y secretos
Copiar `deploy/oracle/.env.example` a `deploy/oracle/.env` en el servidor y completar `API_DOMAIN`, `AUTH_DOMAIN`, `ADMIN_FRONTEND_ORIGIN`, `ACME_EMAIL`, tres secretos Django distintos, cuatro pares host/usuario/contraseña PostgreSQL, secreto y usuario bootstrap de Keycloak, IDs y secretos OIDC para cliente móvil/provisioner. Generar `identity-assertion.pem` siguiendo `KEYCLOAK-SETUP.md`. Restringir permisos de archivos y nunca publicar secretos ni agregarlos a imágenes.

## Puertos
Públicos por Caddy: 80/tcp, 443/tcp, 443/udp. Dentro de la red Compose: Keycloak 8080 (health 9000), central 8000, móvil 8001, administración 8004, hospitales 8081, 8082 y 8083. No publicar internamente APIs ni bases directamente a Internet. Desarrollo documentado: Vite 5174, Django 8000/8001, Keycloak 8080.

## Backend y APIs
Desde la copia del repositorio en el servidor, revisar dominios y `deploy/oracle/Caddyfile`, preparar `.env` y `identity-assertion.pem` y ejecutar:

```powershell
cd deploy/oracle
docker compose config
docker compose up -d --build
docker compose ps
docker compose logs -f keycloak central mobile admin hospital1 hospital2 hospital3
```

Aplicar migraciones en el servicio Django correspondiente: `docker compose exec central python manage.py migrate` y, cuando aplique, repetir en `mobile`/`admin`. Crear el superusuario con el comando de gestión del contenedor admin. Validar certificados, conectividad y salud antes de publicar.

## Autenticación y autorización
Seguir `KEYCLOAK-SETUP.md` para crear realm `essaid`, clientes, roles y audiences. Configurar issuer y URI JWK, audiences centrales y hospitalarias (`hospital-1-api`, `hospital-2-api`, `hospital-3-api`), cliente confiable y claims de roles. Las APIs validan firma, `iss`, `aud`, expiración y contexto. Confirmar roles `PACIENTE`, `MEDICO`, `ADMIN_HOSPITAL` contra reglas del servicio. El identificador enviado por el cliente no sustituye autorización. Usar HTTPS y no registrar datos clínicos sensibles en logs.

## Aplicación web
En `WEB_HU-16/frontend`, definir `VITE_API_URL` con endpoint HTTPS, instalar con `npm ci` y construir con `npm run build`. Publicar `dist/` como sitio estático con HTTPS, CORS limitado al dominio permitido y proxy de API según el contrato. El flujo web de pago observado en código es simulado, no una pasarela financiera.

## Aplicación Android
En `ESSAID-MOVIL/app/build.gradle.kts`, definir `essaid.apiBaseUrl`. Para emulador local el backend puede responder en `http://10.0.2.2:8001`; para release usar HTTPS. Sincronizar Gradle, validar `assembleDebug`, configurar firma privada fuera del repositorio y generar APK/AAB release. Probar autenticación y endpoints contra ambiente de pruebas. No incluir secretos del backend en BuildConfig.

## Operación
Validar DNS, TLS, login OIDC, expiración JWT, roles, denegación de acceso cruzado, APIs hospitalarias, agregación central y permisos de escritura. Activar backups cifrados, retención, rotación de secretos, monitoreo de disco/RAM y recuperación probada. Antes de producción, revisión institucional de privacidad, consentimiento, retención y respuesta a incidentes.

## Archivos de referencia
`deploy/oracle/compose.yml`, `.env.example`, `Caddyfile`, `Dockerfile.*`, `KEYCLOAK-SETUP.md`, `SUPABASE-MIGRATION.md`, `INTEGRACION-ESSAID.md`, y los README de administración, hospitales, móvil y web.
