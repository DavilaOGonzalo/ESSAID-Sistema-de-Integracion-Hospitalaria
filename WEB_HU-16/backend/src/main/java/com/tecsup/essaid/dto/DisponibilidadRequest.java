package com.tecsup.essaid.dto;

import jakarta.validation.constraints.NotNull;

/** HU-12: nuevo estado de disponibilidad del servicio. */
public record DisponibilidadRequest(

        @NotNull(message = "Debe indicar si el servicio está disponible")
        Boolean disponible
) {
}
