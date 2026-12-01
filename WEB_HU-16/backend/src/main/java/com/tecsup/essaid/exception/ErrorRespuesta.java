package com.tecsup.essaid.exception;

import java.time.LocalDateTime;
import java.util.Map;

/** Formato unico de error que devuelve toda la API. */
public record ErrorRespuesta(
        LocalDateTime fecha,
        int estado,
        String error,
        String mensaje,
        Map<String, String> campos
) {
    public static ErrorRespuesta de(int estado, String error, String mensaje) {
        return new ErrorRespuesta(LocalDateTime.now(), estado, error, mensaje, null);
    }

    public static ErrorRespuesta conCampos(String mensaje, Map<String, String> campos) {
        return new ErrorRespuesta(LocalDateTime.now(), 400, "Bad Request", mensaje, campos);
    }
}
