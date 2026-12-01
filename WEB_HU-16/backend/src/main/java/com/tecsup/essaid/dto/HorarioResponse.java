package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Horario;

import java.time.LocalDate;
import java.time.LocalTime;

/** CA-13: fechas y horarios disponibles para el servicio seleccionado. */
public record HorarioResponse(
        Long id,
        Long servicioId,
        String servicio,
        String hospital,
        String medico,
        String especialidad,
        LocalDate fecha,
        LocalTime horaInicio,
        LocalTime horaFin,
        boolean disponible
) {
    public static HorarioResponse de(Horario h) {
        return new HorarioResponse(
                h.getId(), h.getServicio().getId(), h.getServicio().getNombre(),
                h.getServicio().getHospital().getNombre(),
                h.getMedico().getNombreCompleto(), h.getMedico().getEspecialidad(),
                h.getFecha(), h.getHoraInicio(), h.getHoraFin(), h.isDisponible());
    }
}
