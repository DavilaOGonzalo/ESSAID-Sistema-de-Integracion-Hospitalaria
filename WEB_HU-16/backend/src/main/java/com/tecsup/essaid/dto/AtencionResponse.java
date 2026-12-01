package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Atencion;

import java.time.LocalDateTime;

/** CA-07: datos principales de una atencion. */
public record AtencionResponse(
        Long id,
        Long pacienteId,
        LocalDateTime fecha,
        String medico,
        String especialidad,
        String motivo,
        String diagnostico,
        String tratamiento,
        String observaciones
) {
    public static AtencionResponse de(Atencion a) {
        return new AtencionResponse(
                a.getId(), a.getPaciente().getId(), a.getFecha(),
                a.getMedico().getNombreCompleto(), a.getMedico().getEspecialidad(),
                a.getMotivo(), a.getDiagnostico(), a.getTratamiento(), a.getObservaciones());
    }
}
