package com.tecsup.essaid.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** HU-14: el paciente elige un horario disponible. El paciente sale del token. */
public record CitaRequest(

        @NotNull(message = "Debe seleccionar un horario")
        Long horarioId,

        @Size(max = 255, message = "El motivo no debe superar 255 caracteres")
        String motivo
) {
}
