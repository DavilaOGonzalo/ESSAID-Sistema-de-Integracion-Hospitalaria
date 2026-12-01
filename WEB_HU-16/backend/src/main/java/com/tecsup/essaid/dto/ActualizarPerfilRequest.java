package com.tecsup.essaid.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;

/**
 * HU-04: datos que el usuario SI puede modificar.
 * El DNI y el correo no se incluyen porque no son "datos autorizados" para cambiar (CA-04).
 */
public record ActualizarPerfilRequest(

        @NotBlank(message = "Los nombres son obligatorios")
        @Size(max = 80, message = "Los nombres no deben superar 80 caracteres")
        String nombres,

        @NotBlank(message = "Los apellidos son obligatorios")
        @Size(max = 80, message = "Los apellidos no deben superar 80 caracteres")
        String apellidos,

        @Pattern(regexp = "^$|9\\d{8}", message = "El teléfono debe tener 9 dígitos y empezar con 9")
        String telefono,

        @Past(message = "La fecha de nacimiento debe ser una fecha pasada")
        LocalDate fechaNacimiento,

        @Pattern(regexp = "^$|(A|B|AB|O)[+-]", message = "Grupo sanguíneo inválido (ej: O+, AB-)")
        String grupoSanguineo,

        @Size(max = 500, message = "Máximo 500 caracteres") String alergias,
        @Size(max = 500, message = "Máximo 500 caracteres") String medicamentosActuales,
        @Size(max = 500, message = "Máximo 500 caracteres") String antecedentesFamiliares,
        @Size(max = 500, message = "Máximo 500 caracteres") String vacunas
) {
}
