package com.tecsup.essaid.service;

import com.tecsup.essaid.audit.Auditable;
import com.tecsup.essaid.audit.Operacion;
import com.tecsup.essaid.dto.CitaRequest;
import com.tecsup.essaid.dto.CitaResponse;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.exception.ReglaNegocioException;
import com.tecsup.essaid.model.Cita;
import com.tecsup.essaid.model.EstadoCita;
import com.tecsup.essaid.model.Horario;
import com.tecsup.essaid.model.Usuario;
import com.tecsup.essaid.repository.CitaRepository;
import com.tecsup.essaid.repository.HorarioRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** EP-04: gestion de citas del paciente. */
@Service
public class CitaService {

    private final CitaRepository citaRepository;
    private final HorarioRepository horarioRepository;
    private final UsuarioRepository usuarioRepository;

    public CitaService(CitaRepository citaRepository,
                       HorarioRepository horarioRepository,
                       UsuarioRepository usuarioRepository) {
        this.citaRepository = citaRepository;
        this.horarioRepository = horarioRepository;
        this.usuarioRepository = usuarioRepository;
    }

    /**
     * HU-14 / CA-14: la cita se registra y queda asociada al paciente.
     * Reglas: el horario debe estar libre, no puede ser pasado y el servicio debe estar disponible.
     */
    @Transactional
    @Auditable(operacion = Operacion.REGISTRAR, entidad = "Cita", detalle = "Solicitud de cita médica")
    public CitaResponse solicitar(Long pacienteId, CitaRequest req) {
        Usuario paciente = usuarioRepository.findById(pacienteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Paciente no encontrado"));
        Horario horario = horarioRepository.findById(req.horarioId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Horario no encontrado"));

        if (!horario.isDisponible()) {
            throw new ReglaNegocioException("El horario seleccionado ya fue reservado");
        }
        if (!horario.getServicio().isDisponible()) {
            throw new ReglaNegocioException("El servicio no está disponible en este momento");
        }
        if (inicioDe(horario).isBefore(LocalDateTime.now())) {
            throw new ReglaNegocioException("No se puede reservar un horario que ya pasó");
        }

        horario.setDisponible(false);   // el horario queda ocupado
        horarioRepository.save(horario);

        Cita cita = new Cita();
        cita.setPaciente(paciente);
        cita.setHorario(horario);
        cita.setMotivo(req.motivo() == null || req.motivo().isBlank() ? null : req.motivo().trim());

        return CitaResponse.de(citaRepository.save(cita));
    }

    /**
     * HU-15 / CA-15: citas vigentes del paciente (PROGRAMADAS y que aun no pasan).
     * Con soloVigentes = false devuelve todo el historial (incluye canceladas).
     */
    @Transactional(readOnly = true)
    public List<CitaResponse> misCitas(Long pacienteId, boolean soloVigentes) {
        LocalDateTime ahora = LocalDateTime.now();
        return citaRepository.findByPacienteIdOrderByIdDesc(pacienteId)
                .stream()
                .filter(c -> !soloVigentes
                        || (c.getEstado() == EstadoCita.PROGRAMADA && !inicioDe(c.getHorario()).isBefore(ahora)))
                .sorted((a, b) -> inicioDe(a.getHorario()).compareTo(inicioDe(b.getHorario())))
                .map(CitaResponse::de)
                .toList();
    }

    /**
     * HU-16 / CA-16: el paciente cancela una cita valida y se actualiza su estado.
     * Al cancelar, el horario vuelve a estar libre para otro paciente.
     */
    @Transactional
    @Auditable(operacion = Operacion.CANCELAR, entidad = "Cita", detalle = "Cancelación de cita por el paciente")
    public CitaResponse cancelar(Long pacienteId, Long citaId) {
        Cita cita = citaRepository.findById(citaId)
                .filter(c -> c.getPaciente().getId().equals(pacienteId))   // solo sus propias citas
                .orElseThrow(() -> new RecursoNoEncontradoException("Cita no encontrada"));

        if (cita.getEstado() != EstadoCita.PROGRAMADA) {
            throw new ReglaNegocioException("Solo se pueden cancelar citas programadas (estado actual: "
                    + cita.getEstado() + ")");
        }
        if (inicioDe(cita.getHorario()).isBefore(LocalDateTime.now())) {
            throw new ReglaNegocioException("No se puede cancelar una cita cuya hora ya pasó");
        }

        cita.cancelar();
        cita.getHorario().setDisponible(true);   // se libera el horario

        return CitaResponse.de(citaRepository.save(cita));
    }

    private LocalDateTime inicioDe(Horario h) {
        return LocalDateTime.of(h.getFecha(), h.getHoraInicio());
    }
}
