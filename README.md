# ESSAID — Sistema de Integración Hospitalaria

ESSAID integra una aplicación web, un cliente Android, servicios Django y tres APIs hospitalarias independientes. El backend móvil coordina las solicitudes; las APIs de cada hospital mantienen sus propios datos y la API central recibe recursos clínicos FHIR autorizados.

## Componentes

| Componente | Ubicación | Función |
|---|---|---|
| Panel administrativo | `ESSAID-ADMIN/` | Gestión de cuentas, hospitales, servicios, profesionales, asignaciones y horarios. |
| Sitio web | `WEB_HU-16/frontend/` | Acceso web del usuario a registro, autenticación y consulta de citas. |
| Backend móvil e integración | `ESSAID-MOVIL/backend/` | API Django de identidad, coordinación, citas e integración hospitalaria/FHIR. |
| Aplicación Android | `ESSAID-MOVIL/app/` | Interfaz móvil para pacientes y profesionales según el perfil disponible. |
| APIs hospitalarias | `ESSAID-HOSPITALES/hospital-{1,2,3}/` | Servicios Spring Boot y datos aislados por hospital. |
| Despliegue | `deploy/oracle/` | Docker Compose, Caddy y Dockerfiles para servidor Linux. |

## Cómo se utiliza

1. El administrador inicia sesión en el panel y mantiene las cuentas y el catálogo hospitalario. Los profesionales, servicios y horarios se administran en el hospital correspondiente.
2. El usuario accede desde la web o Android, se autentica y consulta las funciones habilitadas por su perfil.
3. Las solicitudes móviles se envían al backend ESSAID. Este se comunica por API con los hospitales y con el servicio central, donde aplica la autorización correspondiente.
4. Las citas se consultan desde las agendas hospitalarias. Los datos clínicos federados se limitan al sujeto autenticado y a los permisos y consentimientos aplicables.

La disponibilidad de una función depende de que estén configurados los servicios, las cuentas y los permisos del entorno. El pago que aparece en el código es simulado; este repositorio no incorpora una pasarela financiera productiva. La autorización entre hospitales distintos y el inicio de sesión OIDC directo en Android tienen limitaciones documentadas que deben revisarse antes de ofrecer esos flujos como habilitados.

## Ejecución local en Windows

Requisitos: PowerShell, Python compatible con `.python-version`, Java 21/Maven, Node.js/npm, Android Studio/SDK y MySQL/MariaDB si se conectará a las bases existentes. Los servicios necesitan sus propias variables de entorno y bases; los scripts de inicio no sustituyen la configuración ni aplican automáticamente todas las migraciones.

Desde la carpeta raíz del proyecto, inicia los servicios locales:

```powershell
./start-local-hospitals.ps1
./start-local-essaid.ps1
```

Los hospitales usan los puertos 8081–8083; Django móvil, 8001; Django central, 8000. El panel web administrativo y el sitio del usuario se inician desde sus carpetas `frontend` con `npm ci` y `npm run dev` (los puertos de desarrollo se muestran en la salida de Vite). Para probar en un emulador Android, la aplicación debe apuntar a `http://10.0.2.2:8001`; un dispositivo físico requiere una dirección accesible en la red local. No uses HTTP local ni credenciales de desarrollo en un entorno público.

La autenticación federada requiere configurar Keycloak, realm, clientes, audiencias, roles y scopes; consulta [`KEYCLOAK-SETUP.md`](KEYCLOAK-SETUP.md). No se deben copiar secretos de desarrollo al cliente Android ni al repositorio.

## Despliegue en servidor

La configuración de referencia está en [`deploy/oracle/`](deploy/oracle/). Prepara una VM Linux x86_64 con Docker Engine y Docker Compose v2, al menos 8 GB de RAM recomendados, DNS para la API y el proveedor de identidad, y bases PostgreSQL accesibles con TLS. Publica únicamente los puertos 80/443 (y opcionalmente UDP 443 para HTTP/3); no expongas directamente las bases de datos ni las APIs internas.

1. Instala Docker y Compose en el servidor y coloca allí el repositorio.
2. En `deploy/oracle/`, copia `.env.example` como `.env`. Completa dominios, correo TLS, claves Django aleatorias e independientes, secretos de clientes OIDC y credenciales PostgreSQL. Genera y provisiona la clave de aserción requerida siguiendo la guía de Keycloak. Protege esos archivos; no los subas al control de versiones.
3. Configura la base central y las tres bases hospitalarias, usuarios de privilegios mínimos y conectividad SSL. Mantén separada la base PostgreSQL de Keycloak. Haz respaldos antes de inicializar o migrar datos.
4. Comprueba la configuración y construye/levanta los servicios:

   ```bash
   cd deploy/oracle
   docker compose config
   docker compose up -d --build
   docker compose ps
   docker compose logs -f keycloak central mobile admin hospital1 hospital2 hospital3
   ```

5. Aplica las migraciones Django que correspondan y crea el superusuario administrativo dentro del servicio admin. Inicializa cada esquema hospitalario con su contrato y revisa las migraciones disponibles antes de ejecutarlas sobre datos existentes.
6. Configura Keycloak conforme a [`KEYCLOAK-SETUP.md`](KEYCLOAK-SETUP.md): realm `essaid`, clientes, audiencias por API, roles, scopes e intercambio restringido de tokens. Define los emisores/JWKS públicos bajo HTTPS.
7. Crea las aplicaciones web para producción con sus URLs HTTPS y variables de API correctas. En Android configura la URL HTTPS de producción, compila una variante release y fírmala con una clave privada gestionada fuera del repositorio.
8. Valida TLS, login y cierre de sesión, roles, acceso denegado entre perfiles, conectividad de cada hospital, citas, sincronización autorizada, backups y restauración antes de habilitar el servicio.

La guía completa, variables requeridas, puertos internos, integración web/móvil y recomendaciones de operación están en [`deploy/GUIA-TECNICA-DESPLIEGUE-ESSAID.md`](deploy/GUIA-TECNICA-DESPLIEGUE-ESSAID.md) y en su [versión Word](deploy/GUIA-TECNICA-DESPLIEGUE-ESSAID.docx). La configuración Docker de producción está en [`deploy/oracle/compose.yml`](deploy/oracle/compose.yml).

## Documentación técnica

- [Guía técnica de despliegue](deploy/GUIA-TECNICA-DESPLIEGUE-ESSAID.md)
- [Configuración de Keycloak](KEYCLOAK-SETUP.md)
- [Integración ESSAID](INTEGRACION-ESSAID.md)
- [Documentación del panel administrativo](ESSAID-ADMIN/README.md)
- [Documentación Android y backend móvil](ESSAID-MOVIL/README.md)
- [Documentación de las APIs hospitalarias](ESSAID-HOSPITALES/README.md)
- [Documentación web](WEB_HU-16/README.md)

## Seguridad y datos

No almacenes secretos, claves privadas, respaldos con información personal ni credenciales en Git. Usa HTTPS fuera del desarrollo local, cuentas de base con privilegios mínimos, secretos por entorno, logs sin datos clínicos y copias de seguridad cifradas. El administrador de catálogo no recibe por ese solo rol permiso para leer expedientes clínicos.
