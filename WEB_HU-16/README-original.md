# EssAid — Módulo USER-WEB (GRUPO 4C)

Implementación de las **16 historias de usuario de la hoja USER-WEB** del backlog de EssAid
para la **Evaluación 02 (S8-C)** del curso *Desarrollo de Aplicaciones Web*.

| Carpeta | Tecnología |
|---|---|
| `backend/` | Java 17 · Spring Boot 3.5 · Spring Data JPA (Hibernate) · Spring Security + JWT · Spring AOP · MySQL |
| `frontend/` | React 18 · Vite · React Router |

---

## 1. Cómo ejecutarlo

### Requisitos
- JDK **17** o superior · IntelliJ IDEA
- **MySQL** corriendo en `localhost:3306` con usuario `root` sin contraseña (XAMPP o MySQL Workbench)
  - Si tu MySQL tiene contraseña, cámbiala en `backend/src/main/resources/application.properties`
- **Node.js 18+**

### Backend (IntelliJ)
1. `File > Open` → selecciona la carpeta `HU-04/backend` (IntelliJ detecta el `pom.xml`).
2. Espera a que Maven descargue las dependencias.
3. Ejecuta `EssAidApplication`.
4. La base de datos **`essaid_db` se crea sola** y se cargan datos de prueba (roles, usuarios, hospitales, servicios y horarios).

API disponible en `http://localhost:8080`.

### Frontend
```bash
cd HU-04/frontend
npm install
npm run dev
```
Abrir `http://localhost:5173`.

### Pruebas automáticas
```bash
cd HU-04/backend
./mvnw test        # Windows: mvnw.cmd test
```
26 pruebas (integración con MockMvc + H2 en memoria y unitarias con Mockito). No necesitan MySQL.

---

## 2. Usuarios de prueba (contraseña `123456`)

| Rol | Correo | Qué puede hacer |
|---|---|---|
| PACIENTE | `paciente@tecsup.edu.pe` | Mis datos, hospitales, reservar y cancelar citas |
| MEDICO | `medico@tecsup.edu.pe` | Buscar paciente por DNI, antecedentes, atenciones |
| PERSONAL_SALUD | `personal@tecsup.edu.pe` | Cambiar disponibilidad de servicios |
| ADMINISTRADOR | `admin@tecsup.edu.pe` | Bitácora de auditoría completa |
| RECEPCIONISTA | `recepcion@tecsup.edu.pe` | Consultar hospitales |

Paciente con historial cargado: **Juan Pérez García — DNI 70000001**.

---

## 3. Historias de usuario → endpoints

| HU | Descripción | Endpoint | Rol |
|---|---|---|---|
| HU-01 | Registrarse | `POST /api/auth/registro` | público |
| HU-02 | Iniciar sesión | `POST /api/auth/login` | público |
| HU-03 | Consultar mis datos | `GET /api/perfil` | autenticado |
| HU-04 | Actualizar mis datos | `PUT /api/perfil` | autenticado |
| HU-05 | Buscar paciente por DNI | `GET /api/pacientes/dni/{dni}` | MEDICO |
| HU-06 | Antecedentes médicos | `GET /api/pacientes/{id}/antecedentes` | MEDICO |
| HU-07 | Atenciones anteriores | `GET /api/pacientes/{id}/atenciones` | MEDICO |
| HU-08 | Registrar atención | `POST /api/atenciones` | MEDICO |
| HU-09 | Hospitales registrados | `GET /api/hospitales` | autenticado |
| HU-10 | Buscar por ubicación | `GET /api/hospitales?distrito=&ciudad=&texto=` | autenticado |
| HU-11 | Servicios del hospital | `GET /api/hospitales/{id}/servicios` | autenticado |
| HU-12 | Actualizar disponibilidad | `PATCH /api/servicios/{id}/disponibilidad` | PERSONAL_SALUD, ADMINISTRADOR |
| HU-13 | Horarios disponibles | `GET /api/horarios?servicioId=` | autenticado |
| HU-14 | Solicitar cita | `POST /api/citas` | PACIENTE |
| HU-15 | Mis citas | `GET /api/citas?vigentes=true` | PACIENTE |
| HU-16 | Cancelar cita | `PATCH /api/citas/{id}/cancelar` | PACIENTE |
| — | Mi actividad (auditoría propia) | `GET /api/auditoria/mia` | autenticado |
| — | Bitácora completa | `GET /api/auditoria?entidad=` | ADMINISTRADOR |

Para probar con Postman: hacer login, copiar el `token` y enviarlo en la cabecera
`Authorization: Bearer <token>`.

---

## 4. Modelo de datos (relaciones JPA)

```
roles 1 ──< usuarios              @OneToMany / @ManyToOne   (usuarios.rol_id)
usuarios 1 ── 1 perfiles_medicos  @OneToOne                 (perfiles_medicos.usuario_id UNIQUE)
usuarios 1 ──< atenciones         @ManyToOne x2             (paciente_id, medico_id)
hospitales 1 ──< servicios        @OneToMany / @ManyToOne   (servicios.hospital_id)
servicios >──< usuarios (medicos) @ManyToMany               (tabla servicio_medico)
servicios 1 ──< horarios          @ManyToOne                (horarios.servicio_id, medico_id)
horarios 1 ──< citas              @ManyToOne                (citas.horario_id, paciente_id)
auditoria                          bitácora llenada por AOP
```

## 5. Conceptos aplicados

- **IoC / DI**: todos los servicios reciben sus dependencias por constructor; Spring las crea e inyecta.
- **Arquitectura en capas**: `controller` → `service` → `repository` → `model`, con `dto` para entrada/salida.
- **Validaciones**: `@NotBlank`, `@Pattern`, `@Email`, `@Size`, `@Past` en los DTO + `@Valid`.
- **Manejo global de excepciones**: `GlobalExceptionHandler` (`@RestControllerAdvice`) → 400, 401, 403, 404, 409, 500 con un mismo formato JSON.
- **AOP**: la anotación `@Auditable` + `AuditoriaAspect` registran automáticamente quién, cuándo, qué operación, qué entidad y qué ID.
- **Spring Security**: JWT sin sesión, contraseñas con BCrypt, permisos por rol en `SecurityConfig` y redirección según el rol en el frontend.
