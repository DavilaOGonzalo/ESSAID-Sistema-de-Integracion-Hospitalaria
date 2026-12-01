package com.tecsup.essaid.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tecsup.essaid.exception.ErrorRespuesta;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Respuestas JSON para los errores que ocurren ANTES de llegar al controller
 * (dentro de los filtros de Spring Security):
 * - 401 cuando no hay token o es invalido
 * - 403 cuando el rol no tiene permiso
 */
@Component
public class RespuestasSeguridad {

    private final ObjectMapper objectMapper;

    public RespuestasSeguridad(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public AuthenticationEntryPoint noAutenticado() {
        return (request, response, ex) ->
                escribir(response, HttpStatus.UNAUTHORIZED, "Debe iniciar sesión para acceder a este recurso");
    }

    public AccessDeniedHandler accesoDenegado() {
        return (request, response, ex) ->
                escribir(response, HttpStatus.FORBIDDEN, "Su rol no tiene permiso para acceder a este recurso");
    }

    private void escribir(HttpServletResponse response, HttpStatus estado, String mensaje) throws IOException {
        response.setStatus(estado.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(),
                ErrorRespuesta.de(estado.value(), estado.getReasonPhrase(), mensaje));
    }
}
