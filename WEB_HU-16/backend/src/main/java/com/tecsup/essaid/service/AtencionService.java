package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Auditable;
import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.dto.AtencionRequest;
import com.tecsup.essaid.dto.AtencionResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.model.Atencion;
import com.tecsup.essaid.model.Usuario;
import com.tecsup.essaid.repository.AtencionRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AtencionService {

    private final AtencionRepository atencionRepository;
    private final PacienteService pacienteService;
    private final UsuarioRepository usuarioRepository;

    public AtencionService(AtencionRepository atencionRepository,
                           PacienteService pacienteService,
                           UsuarioRepository usuarioRepository) {
        this.atencionRepository = atencionRepository;
        this.pacienteService = pacienteService;
        this.usuarioRepository = usuarioRepository;
    }

    /** HU-07 / CA-07: atenciones anteriores del paciente, de la mas reciente a la mas antigua. */
    @Transactional(readOnly = true)
    public List<AtencionResponse> historial(Long pacienteId) {
        pacienteService.obtenerPaciente(pacienteId);
        return atencionRepository.findByPacienteIdOrderByFechaDesc(pacienteId)
                .stream()
                .map(AtencionResponse::de)
                .toList();
    }

    /**
     * HU-08 / CA-08: el medico registra una nueva atencion y queda asociada al paciente.
     * Queda en la bitacora como REGISTRAR sobre la entidad Atencion.
     */
    @Transactional
    @Auditable(operacion = Operacion.REGISTRAR, entidad = "Atencion", detalle = "Registro de atención médica")
    public AtencionResponse registrar(Long medicoId, AtencionRequest req) {
        Usuario paciente = pacienteService.obtenerPaciente(req.pacienteId());
        Usuario medico = usuarioRepository.findById(medicoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Medico no encontrado"));

        Atencion atencion = new Atencion();
        atencion.setPaciente(paciente);
        atencion.setMedico(medico);
        atencion.setMotivo(req.motivo().trim());
        atencion.setDiagnostico(req.diagnostico().trim());
        atencion.setTratamiento(req.tratamiento());
        atencion.setObservaciones(req.observaciones());

        return AtencionResponse.de(atencionRepository.save(atencion));
    }
}
