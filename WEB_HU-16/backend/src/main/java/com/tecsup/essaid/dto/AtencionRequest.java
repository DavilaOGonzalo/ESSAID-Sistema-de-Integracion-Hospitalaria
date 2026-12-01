package com.tecsup.essaid.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** HU-08: datos de una nueva atencion medica. El medico sale del token. */
public record AtencionRequest(

        @NotNull(message = "El paciente es obligatorio")
        Long pacienteId,

        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 200, message = "El motivo no debe superar 200 caracteres")
        String motivo,

        @NotBlank(message = "El diagnóstico es obligatorio")
        @Size(max = 500, message = "El diagnóstico no debe superar 500 caracteres")
        String diagnostico,

        @Size(max = 500, message = "El tratamiento no debe superar 500 caracteres")
        String tratamiento,

        @Size(max = 500, message = "Las observaciones no deben superar 500 caracteres")
        String observaciones
) {
}
