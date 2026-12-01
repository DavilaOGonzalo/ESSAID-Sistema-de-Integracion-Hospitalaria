package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Auditable;
import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.dto.ActualizarPerfilRequest;
import com.tecsup.essaid.dto.MiPerfilResponse;
import com.tecsup.essaid.dto.PerfilMedicoResponse;
import com.tecsup.essaid.dto.UsuarioResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.model.PerfilMedico;
import com.tecsup.essaid.model.Usuario;
import com.tecsup.essaid.repository.PerfilMedicoRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PerfilService {

    private final UsuarioRepository usuarioRepository;
    private final PerfilMedicoRepository perfilMedicoRepository;

    public PerfilService(UsuarioRepository usuarioRepository,
                         PerfilMedicoRepository perfilMedicoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.perfilMedicoRepository = perfilMedicoRepository;
    }

    /**
     * HU-03 / CA-03: el usuario consulta SUS datos.
     * El id sale del token (no de la URL), por eso nadie puede ver los datos de otra persona.
     */
    @Transactional(readOnly = true)
    public MiPerfilResponse obtener(Long usuarioId) {
        Usuario usuario = buscarUsuario(usuarioId);
        PerfilMedicoResponse medicos = perfilMedicoRepository.findByUsuarioId(usuarioId)
                .map(PerfilMedicoResponse::de)
                .orElse(null);
        return new MiPerfilResponse(usuario.getId(), UsuarioResponse.de(usuario), medicos);
    }

    /**
     * HU-04 / CA-04: el usuario modifica sus datos autorizados y se guardan los cambios.
     * @Auditable hace que quede registrado en la bitacora (operacion MODIFICAR).
     */
    @Transactional
    @Auditable(operacion = Operacion.MODIFICAR, entidad = "Usuario", detalle = "Actualización de datos personales")
    public MiPerfilResponse actualizar(Long usuarioId, ActualizarPerfilRequest req) {
        Usuario usuario = buscarUsuario(usuarioId);
        usuario.setNombres(req.nombres().trim());
        usuario.setApellidos(req.apellidos().trim());
        usuario.setTelefono(limpiar(req.telefono()));
        usuario.setFechaNacimiento(req.fechaNacimiento());

        PerfilMedico perfil = perfilMedicoRepository.findByUsuarioId(usuarioId)
                .orElseGet(() -> new PerfilMedico(usuario));
        perfil.setGrupoSanguineo(limpiar(req.grupoSanguineo()));
        perfil.setAlergias(limpiar(req.alergias()));
        perfil.setMedicamentosActuales(limpiar(req.medicamentosActuales()));
        perfil.setAntecedentesFamiliares(limpiar(req.antecedentesFamiliares()));
        perfil.setVacunas(limpiar(req.vacunas()));

        usuarioRepository.save(usuario);
        perfilMedicoRepository.save(perfil);

        return obtener(usuarioId);
    }

    private String limpiar(String valor) {
        return (valor == null || valor.isBlank()) ? null : valor.trim();
    }

    private Usuario buscarUsuario(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
    }
}
