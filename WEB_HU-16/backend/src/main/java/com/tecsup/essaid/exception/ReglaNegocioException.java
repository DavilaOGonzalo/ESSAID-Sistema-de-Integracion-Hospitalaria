package com.tecsup.essaid.exception;

/**
 * Se lanza cuando una operacion rompe una regla del negocio
 * (ej: DNI repetido, horario ya ocupado, cita ya cancelada). Responde 409.
 */
public class ReglaNegocioException extends RuntimeException {

    public ReglaNegocioException(String mensaje) {
        super(mensaje);
    }
}
