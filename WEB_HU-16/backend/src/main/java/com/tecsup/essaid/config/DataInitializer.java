package com.tecsup.essaid.config;

import com.tecsup.essaid.model.*;
import com.tecsup.essaid.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Carga los datos iniciales al arrancar la aplicacion (solo si no existen):
 * - Roles del sistema
 * - Usuarios de prueba (uno por rol)    -> contrasena: 123456
 * - Hospitales, servicios y medicos asignados (los registra el ADMIN en la otra hoja del backlog)
 * - Horarios para los proximos 7 dias habiles
 */
@Component
@ConditionalOnProperty(name = "essaid.demo.seed", havingValue = "true")
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String PASSWORD_DEMO = "123456";

    private final RolRepository rolRepository;
    private final UsuarioRepository usuarioRepository;
    private final PerfilMedicoRepository perfilMedicoRepository;
    private final AtencionRepository atencionRepository;
    private final HospitalRepository hospitalRepository;
    private final ServicioRepository servicioRepository;
    private final HorarioRepository horarioRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(RolRepository rolRepository,
                           UsuarioRepository usuarioRepository,
                           PerfilMedicoRepository perfilMedicoRepository,
                           AtencionRepository atencionRepository,
                           HospitalRepository hospitalRepository,
                           ServicioRepository servicioRepository,
                           HorarioRepository horarioRepository,
                           PasswordEncoder passwordEncoder) {
        this.rolRepository = rolRepository;
        this.usuarioRepository = usuarioRepository;
        this.perfilMedicoRepository = perfilMedicoRepository;
        this.atencionRepository = atencionRepository;
        this.hospitalRepository = hospitalRepository;
        this.servicioRepository = servicioRepository;
        this.horarioRepository = horarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        crearRoles();

        if (usuarioRepository.count() == 0) {
            crearUsuariosYHospitales();
            log.info("==> Datos de prueba cargados. Contrasena de todos los usuarios demo: {}", PASSWORD_DEMO);
        }

        if (!horarioRepository.existsByFechaGreaterThanEqual(LocalDate.now())) {
            crearHorariosProximosDias();
        }
    }

    // ------------------------------------------------------------------ roles

    private void crearRoles() {
        crearRol(RolNombre.ADMINISTRADOR, "Gestiona usuarios, roles y módulos del sistema");
        crearRol(RolNombre.MEDICO, "Consulta pacientes e historias clínicas");
        crearRol(RolNombre.RECEPCIONISTA, "Gestiona pacientes y citas");
        crearRol(RolNombre.PERSONAL_SALUD, "Actualiza la disponibilidad de los servicios");
        crearRol(RolNombre.PACIENTE, "Consulta su información médica y gestiona sus citas");
    }

    private void crearRol(String nombre, String descripcion) {
        if (rolRepository.findByNombre(nombre).isEmpty()) {
            rolRepository.save(new Rol(nombre, descripcion));
        }
    }

    // ---------------------------------------------------------------- usuarios

    private void crearUsuariosYHospitales() {
        usuario("Ana", "Mendoza Ríos", "45000001", "admin@tecsup.edu.pe", RolNombre.ADMINISTRADOR, null);
        usuario("María", "López Salas", "45000002", "recepcion@tecsup.edu.pe", RolNombre.RECEPCIONISTA, null);
        usuario("Rosa", "Quispe Huaman", "45000003", "personal@tecsup.edu.pe", RolNombre.PERSONAL_SALUD, null);

        Usuario cardiologo = usuario("Carlos", "Ramírez Soto", "41000001", "medico@tecsup.edu.pe",
                RolNombre.MEDICO, "Cardiología");
        Usuario pediatra = usuario("Lucía", "Torres Paredes", "41000002", "lucia.torres@tecsup.edu.pe",
                RolNombre.MEDICO, "Pediatría");
        Usuario general = usuario("Jorge", "Vega Campos", "41000003", "jorge.vega@tecsup.edu.pe",
                RolNombre.MEDICO, "Medicina General");

        Usuario juan = usuario("Juan", "Pérez García", "70000001", "paciente@tecsup.edu.pe",
                RolNombre.PACIENTE, null);
        juan.setTelefono("987654321");
        juan.setFechaNacimiento(LocalDate.of(2003, 5, 14));

        PerfilMedico perfilJuan = new PerfilMedico(juan);
        perfilJuan.setGrupoSanguineo("O+");
        perfilJuan.setAlergias("Penicilina");
        perfilJuan.setCirugias("Apendicectomía (2018)");
        perfilJuan.setHospitalizaciones("Neumonía - 4 días (2020)");
        perfilJuan.setMedicamentosActuales("Ninguno");
        perfilJuan.setAntecedentesFamiliares("Padre con hipertensión arterial");
        perfilJuan.setVacunas("COVID-19 (3 dosis), Influenza 2026, Hepatitis B");
        perfilMedicoRepository.save(perfilJuan);

        Usuario sofia = usuario("Sofía", "Castro Díaz", "70000002", "sofia.castro@tecsup.edu.pe",
                RolNombre.PACIENTE, null);
        perfilMedicoRepository.save(new PerfilMedico(sofia));

        atencion(juan, general, 40, "Dolor de garganta y fiebre", "Faringitis aguda",
                "Ibuprofeno 400 mg cada 8 h por 3 días");
        atencion(juan, cardiologo, 12, "Control de presión arterial", "Presión arterial normal",
                "Control anual; mantener actividad física");

        crearHospitales(cardiologo, pediatra, general);
    }

    private Usuario usuario(String nombres, String apellidos, String dni, String correo,
                            String rolNombre, String especialidad) {
        Usuario u = new Usuario();
        u.setNombres(nombres);
        u.setApellidos(apellidos);
        u.setDni(dni);
        u.setCorreo(correo);
        u.setPassword(passwordEncoder.encode(PASSWORD_DEMO));
        u.setEspecialidad(especialidad);
        u.setRol(rolRepository.findByNombre(rolNombre).orElseThrow());
        return usuarioRepository.save(u);
    }

    private void atencion(Usuario paciente, Usuario medico, int diasAtras,
                          String motivo, String diagnostico, String tratamiento) {
        Atencion a = new Atencion();
        a.setPaciente(paciente);
        a.setMedico(medico);
        a.setFecha(LocalDateTime.now().minusDays(diasAtras).withHour(10).withMinute(0).withSecond(0).withNano(0));
        a.setMotivo(motivo);
        a.setDiagnostico(diagnostico);
        a.setTratamiento(tratamiento);
        atencionRepository.save(a);
    }

    // -------------------------------------------------------------- hospitales

    private void crearHospitales(Usuario cardiologo, Usuario pediatra, Usuario general) {
        Hospital h1 = new Hospital("Hospital Central EssAid", "Av. Cascanueces 2221",
                "Santa Anita", "Lima", "014567890");
        h1.agregarServicio(servicio("Medicina General", "Consulta médica general", general));
        h1.agregarServicio(servicio("Cardiología", "Evaluación y control del corazón", cardiologo));
        h1.agregarServicio(servicio("Pediatría", "Atención de niños y adolescentes", pediatra));

        Hospital h2 = new Hospital("Clínica San Gabriel", "Av. La Molina 1150",
                "La Molina", "Lima", "013456789");
        h2.agregarServicio(servicio("Medicina General", "Consulta médica general", general));
        Servicio trauma = servicio("Traumatología", "Lesiones de huesos y articulaciones", general);
        trauma.setDisponible(false);   // para demostrar HU-12
        h2.agregarServicio(trauma);

        Hospital h3 = new Hospital("Hospital Regional del Sur", "Av. Ejercito 710",
                "Yanahuara", "Arequipa", "054223344");
        h3.agregarServicio(servicio("Pediatría", "Atención de niños y adolescentes", pediatra));
        h3.agregarServicio(servicio("Cardiología", "Evaluación y control del corazón", cardiologo));

        Hospital h4 = new Hospital("Policlínico Vida Sana", "Jr. Huallaga 455",
                "Cercado de Lima", "Lima", "014112233");
        h4.agregarServicio(servicio("Medicina General", "Consulta médica general", general));

        hospitalRepository.saveAll(List.of(h1, h2, h3, h4));
    }

    private Servicio servicio(String nombre, String descripcion, Usuario medico) {
        Servicio s = new Servicio(nombre, descripcion);
        s.getMedicos().add(medico);
        return s;
    }

    // ---------------------------------------------------------------- horarios

    /** Genera 3 horarios por dia (L-V) para cada servicio y su medico, durante 7 dias habiles. */
    private void crearHorariosProximosDias() {
        List<LocalTime> horas = List.of(LocalTime.of(9, 0), LocalTime.of(11, 0), LocalTime.of(15, 0));
        List<Servicio> servicios = servicioRepository.findAll();
        List<Horario> nuevos = new ArrayList<>();
        // evita que un medico tenga dos horarios a la misma hora (restriccion UNIQUE)
        Set<String> ocupados = new HashSet<>();

        LocalDate dia = LocalDate.now().plusDays(1);
        int diasHabiles = 0;
        while (diasHabiles < 7) {
            if (dia.getDayOfWeek() != DayOfWeek.SATURDAY && dia.getDayOfWeek() != DayOfWeek.SUNDAY) {
                for (Servicio s : servicios) {
                    for (Usuario medico : s.getMedicos()) {
                        for (LocalTime hora : horas) {
                            LocalTime inicio = hora;
                            while (!ocupados.add(medico.getId() + "|" + dia + "|" + inicio)) {
                                inicio = inicio.plusMinutes(30);
                            }
                            nuevos.add(new Horario(s, medico, dia, inicio, inicio.plusMinutes(30)));
                        }
                    }
                }
                diasHabiles++;
            }
            dia = dia.plusDays(1);
        }
        horarioRepository.saveAll(nuevos);
        log.info("==> {} horarios generados para los proximos 7 dias habiles", nuevos.size());
    }
}
