package com.tecsup.essaid.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Utilidad para saber quien esta autenticado en la peticion actual. */
public final class UsuarioActual {

    private UsuarioActual() {
    }

    public static Optional<UsuarioPrincipal> obtener() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    public static Long id() {
        return obtener().map(UsuarioPrincipal::getId)
                .orElseThrow(() -> new IllegalStateException("No hay usuario autenticado"));
    }
}
