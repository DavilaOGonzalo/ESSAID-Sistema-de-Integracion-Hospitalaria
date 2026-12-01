package com.tecsup.essaid.dto;

/** HU-03: datos personales + datos medicos del usuario autenticado. */
public record MiPerfilResponse(
        Long id,
        UsuarioResponse datosPersonales,
        PerfilMedicoResponse datosMedicos
) {
}
