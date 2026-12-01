package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Auditable;
import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.dto.LoginRequest;
import com.tecsup.essaid.dto.LoginResponse;
import com.tecsup.essaid.dto.RegistroRequest;
import com.tecsup.essaid.dto.UsuarioResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.exception.ReglaNegocioException;
import com.tecsup.essaid.model.PerfilMedico;
import com.tecsup.essaid.model.Rol;
import com.tecsup.essaid.model.RolNombre;
import com.tecsup.essaid.model.Usuario;
import com.tecsup.essaid.repository.PerfilMedicoRepository;
import com.tecsup.essaid.repository.RolRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import com.tecsup.essaid.security.JwtService;
import com.tecsup.essaid.security.UsuarioPrincipal;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inyeccion de dependencias por CONSTRUCTOR: Spring entrega los repositorios y el
 * PasswordEncoder ya creados (IoC). Es la forma recomendada frente a @Autowired en atributos.
 */
@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final PerfilMedicoRepository perfilMedicoRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UsuarioRepository usuarioRepository,
                       RolRepository rolRepository,
                       PerfilMedicoRepository perfilMedicoRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.usuarioRepository = usuarioRepository;
        this.rolRepository = rolRepository;
        this.perfilMedicoRepository = perfilMedicoRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    /** HU-01 / CA-01: el paciente ingresa sus datos personales y se crea su cuenta. */
    @Transactional
    @Auditable(operacion = Operacion.REGISTRAR, entidad = "Usuario", detalle = "Registro de paciente")
    public UsuarioResponse registrarPaciente(RegistroRequest req) {
        String correo = req.correo().trim().toLowerCase();

        if (usuarioRepository.existsByDni(req.dni())) {
            throw new ReglaNegocioException("Ya existe una cuenta registrada con ese DNI");
        }
        if (usuarioRepository.existsByCorreo(correo)) {
            throw new ReglaNegocioException("Ya existe una cuenta registrada con ese correo");
        }

        Rol rolPaciente = rolRepository.findByNombre(RolNombre.PACIENTE)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el rol PACIENTE"));

        Usuario usuario = new Usuario();
        usuario.setNombres(req.nombres().trim());
        usuario.setApellidos(req.apellidos().trim());
        usuario.setDni(req.dni());
        usuario.setCorreo(correo);
        usuario.setPassword(passwordEncoder.encode(req.password()));
        usuario.setTelefono(vacioANull(req.telefono()));
        usuario.setFechaNacimiento(req.fechaNacimiento());
        usuario.setRol(rolPaciente);

        Usuario guardado = usuarioRepository.save(usuario);
        // Cada paciente nace con su perfil medico vacio (relacion 1 a 1)
        perfilMedicoRepository.save(new PerfilMedico(guardado));

        return UsuarioResponse.de(guardado);
    }

    /**
     * HU-02 / CA-02: el paciente ingresa con su correo de Tecsup y contrasena.
     * AuthenticationManager compara la contrasena con BCrypt y verifica que la cuenta este activa.
     * Si es incorrecta lanza BadCredentialsException (401); si esta desactivada, DisabledException (403).
     */
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest req) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(req.correo().trim().toLowerCase(), req.password()));

        UsuarioPrincipal principal = (UsuarioPrincipal) auth.getPrincipal();
        Usuario usuario = usuarioRepository.findById(principal.getId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));

        return new LoginResponse(jwtService.generarToken(principal), "Bearer",
                jwtService.getExpiracionMs(), UsuarioResponse.de(usuario));
    }

    private String vacioANull(String valor) {
        return (valor == null || valor.isBlank()) ? null : valor.trim();
    }
}
