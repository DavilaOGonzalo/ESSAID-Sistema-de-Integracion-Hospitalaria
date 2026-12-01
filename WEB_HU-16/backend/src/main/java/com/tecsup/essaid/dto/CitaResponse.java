package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Cita;
import com.tecsup.essaid.model.Horario;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** CA-15: cita con fecha, hora y servicio. */
public record CitaResponse(
        Long id,
        String estado,
        LocalDate fecha,
        LocalTime horaInicio,
        LocalTime horaFin,
        String servicio,
        String hospital,
        String direccionHospital,
        String medico,
        String motivo,
        LocalDateTime fechaSolicitud,
        LocalDateTime fechaCancelacion
) {
    public static CitaResponse de(Cita c) {
        Horario h = c.getHorario();
        return new CitaResponse(
                c.getId(), c.getEstado().name(), h.getFecha(), h.getHoraInicio(), h.getHoraFin(),
                h.getServicio().getNombre(), h.getServicio().getHospital().getNombre(),
                h.getServicio().getHospital().getDireccion(), h.getMedico().getNombreCompleto(),
                c.getMotivo(), c.getFechaSolicitud(), c.getFechaCancelacion());
    }
}
