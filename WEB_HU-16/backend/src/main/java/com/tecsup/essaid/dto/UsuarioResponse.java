package com.tecsup.essaid.dto;

import com.tecsup.essaid.model.Usuario;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Lo que la API devuelve de un usuario.
 * Nunca se devuelve la entidad directamente para NO exponer la contrasena.
 */
public record UsuarioResponse(
        Long id,
        String nombres,
        String apellidos,
        String dni,
        String correo,
        String telefono,
        LocalDate fechaNacimiento,
        String especialidad,
        boolean activo,
        String rol,
        LocalDateTime fechaRegistro
) {
    public static UsuarioResponse de(Usuario u) {
        return new UsuarioResponse(
                u.getId(), u.getNombres(), u.getApellidos(), u.getDni(), u.getCorreo(),
                u.getTelefono(), u.getFechaNacimiento(), u.getEspecialidad(), u.isActivo(),
                u.getRol().getNombre(), u.getFechaRegistro());
    }
}
