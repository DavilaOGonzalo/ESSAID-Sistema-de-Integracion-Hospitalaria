package com.tecsup.essaid.dto;

/** HU-02: respuesta del login con el token JWT y los datos del usuario. */
public record LoginResponse(
        String token,
        String tipo,
        long expiraEnMs,
        UsuarioResponse usuario
) {
}
