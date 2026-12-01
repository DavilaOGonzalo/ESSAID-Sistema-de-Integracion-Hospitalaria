# Desplegar Keycloak en Render con PostgreSQL de Supabase

Esta instancia publica el realm `essaid` por HTTPS y persiste usuarios/clientes en PostgreSQL. No uses `start-dev`, H2 ni un archivo local: el filesystem de Render Free es efímero.

## Servicio de Render

Crear un **Web Service** desde el repositorio `PedroJrSuarez/INTEGRADOR-H3`:

- Runtime: **Docker**
- Branch: `main`
- Dockerfile path: `ESSAID-MOVIL/keycloak/Dockerfile`
- Docker context directory: `ESSAID-MOVIL/keycloak`
- Plan: Free (puede suspenderse por inactividad; el primer acceso tarda en reactivarse)
- Health Check Path: `/realms/master/.well-known/openid-configuration`

El script toma el hostname HTTPS público que Render asigna automáticamente. No fijes una URL local como `localhost` o `127.0.0.1`.

## Persistencia PostgreSQL

Usa un proyecto Supabase para identidad (puede ser el proyecto central, siempre que el administrador acepte compartir la misma instancia y mantener Keycloak aislado en su esquema). En Supabase abre **SQL Editor** y ejecuta una vez:

```sql
CREATE SCHEMA IF NOT EXISTS keycloak AUTHORIZATION postgres;
```

En **Connect**, selecciona **Session pooler** y copia host, puerto, usuario y contraseña. En Render > servicio Keycloak > **Environment**, crea estas variables:

| Key | Value |
|---|---|
| `KC_DB_URL` | `jdbc:postgresql://<HOST-SESSION-POOLER>:5432/postgres?sslmode=require` |
| `KC_DB_USERNAME` | El usuario que muestra Session pooler (normalmente `postgres.<project-ref>`) |
| `KC_DB_PASSWORD` | La contraseña vigente de la base Supabase; solo en Render, nunca en Git |
| `KC_BOOTSTRAP_ADMIN_USERNAME` | Un nombre de administrador nuevo para Keycloak |
| `KC_BOOTSTRAP_ADMIN_PASSWORD` | Una contraseña nueva, larga y exclusiva para ese administrador |

No incluyas las llaves angulares al reemplazar `<HOST-SESSION-POOLER>`. Usa la conexión de **Session pooler**, no la conexión Direct. No uses la contraseña del administrador de Keycloak como contraseña de PostgreSQL.

Al guardar las variables, Render volverá a desplegar el servicio. Confirma que el deploy esté **Live** y abre:

```text
https://<hostname-render>/realms/master/.well-known/openid-configuration
```

Debe devolver JSON. Después abre `https://<hostname-render>/admin/` e inicia sesión con las credenciales bootstrap.

## Siguiente etapa: configurar realm y apps

Cuando Keycloak esté Live, aprovisionar el realm `essaid` y reemplazar los endpoints locales de identidad por el hostname HTTPS de Render. Luego configurar en Render el backend Django, la API central, las tres APIs hospitalarias y las apps Vercel/Android con ese issuer. No apuntes aún clientes productivos al Keycloak local.

## Límites del plan gratuito

Render Free puede suspender el servicio después de inactividad; no es una instancia 24/7. La base Supabase persiste el realm, pero la aplicación puede tardar en despertar. Para una autenticación sanitaria disponible continuamente se necesitará un servicio siempre activo y una política de copias de seguridad.
