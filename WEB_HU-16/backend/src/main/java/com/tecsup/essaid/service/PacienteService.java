package com.tecsup.essaid.service;

import com.tecsup.essaid.dto.PerfilMedicoResponse;
import com.tecsup.essaid.dto.UsuarioResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.model.RolNombre;
import com.tecsup.essaid.model.Usuario;
import com.tecsup.essaid.repository.PerfilMedicoRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** EP-02: funciones del medico para consultar la informacion de un paciente. */
@Service
public class PacienteService {

    private final UsuarioRepository usuarioRepository;
    private final PerfilMedicoRepository perfilMedicoRepository;

    public PacienteService(UsuarioRepository usuarioRepository,
                           PerfilMedicoRepository perfilMedicoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.perfilMedicoRepository = perfilMedicoRepository;
    }

    /** HU-05 / CA-05: el medico busca al paciente mediante su DNI. */
    @Transactional(readOnly = true)
    public UsuarioResponse buscarPorDni(String dni) {
        Usuario paciente = usuarioRepository.findByDni(dni.trim())
                .filter(this::esPacienteActivo)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró un paciente con DNI " + dni));
        return UsuarioResponse.de(paciente);
    }

    /**
     * HU-06 / CA-06: antecedentes del paciente ordenados
     * (alergias, cirugias, hospitalizaciones, medicamentos, antecedentes familiares y vacunas).
     */
    @Transactional(readOnly = true)
    public PerfilMedicoResponse antecedentes(Long pacienteId) {
        obtenerPaciente(pacienteId);
        return perfilMedicoRepository.findByUsuarioId(pacienteId)
                .map(PerfilMedicoResponse::de)
                .orElseThrow(() -> new RecursoNoEncontradoException("El paciente no tiene antecedentes registrados"));
    }

    /** Usado por otros servicios para validar que el id corresponde a un paciente. */
    @Transactional(readOnly = true)
    public Usuario obtenerPaciente(Long id) {
        return usuarioRepository.findById(id)
                .filter(this::esPacienteActivo)
                .orElseThrow(() -> new RecursoNoEncontradoException("Paciente no encontrado"));
    }

    private boolean esPacienteActivo(Usuario u) {
        return u.isActivo() && RolNombre.PACIENTE.equals(u.getRol().getNombre());
    }
}
