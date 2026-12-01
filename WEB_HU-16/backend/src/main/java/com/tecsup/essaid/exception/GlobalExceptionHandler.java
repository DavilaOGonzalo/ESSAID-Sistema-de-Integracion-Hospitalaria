package com.tecsup.essaid.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manejo global de excepciones: cualquier error de cualquier controller
 * termina aqui y se responde con el mismo formato JSON (ErrorRespuesta).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 400 - errores de @Valid en los DTO
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorRespuesta> validacion(MethodArgumentNotValidException ex) {
        Map<String, String> campos = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> campos.putIfAbsent(e.getField(), e.getDefaultMessage()));
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.conCampos("Hay datos inválidos en la solicitud", campos));
    }

    // 400 - JSON mal formado o tipos incorrectos
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorRespuesta> formato(Exception ex) {
        return responder(HttpStatus.BAD_REQUEST, "El formato de los datos enviados no es válido");
    }

    // 404 - no existe
    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ErrorRespuesta> noEncontrado(RecursoNoEncontradoException ex) {
        return responder(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    // 409 - regla de negocio
    @ExceptionHandler(ReglaNegocioException.class)
    public ResponseEntity<ErrorRespuesta> reglaNegocio(ReglaNegocioException ex) {
        return responder(HttpStatus.CONFLICT, ex.getMessage());
    }

    // 409 - restriccion de BD (unique, foreign key)
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorRespuesta> integridad(DataIntegrityViolationException ex) {
        return responder(HttpStatus.CONFLICT, "La operación viola la integridad de los datos");
    }

    // 409 - dos usuarios modificaron el mismo registro al mismo tiempo (ej: mismo horario)
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorRespuesta> concurrencia(ObjectOptimisticLockingFailureException ex) {
        return responder(HttpStatus.CONFLICT, "Otro usuario acaba de modificar este registro, intente nuevamente");
    }

    // 401 - login incorrecto
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorRespuesta> credenciales(BadCredentialsException ex) {
        return responder(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
    }

    // 403 - cuenta desactivada
    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ErrorRespuesta> desactivado(DisabledException ex) {
        return responder(HttpStatus.FORBIDDEN, "La cuenta se encuentra desactivada");
    }

    // 403 - sin permiso para el rol
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorRespuesta> sinPermiso(AccessDeniedException ex) {
        return responder(HttpStatus.FORBIDDEN, "No tiene permisos para realizar esta acción");
    }

    // 500 - cualquier otro error
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorRespuesta> general(Exception ex) {
        log.error("Error no controlado", ex);
        return responder(HttpStatus.INTERNAL_SERVER_ERROR, "Ocurrió un error inesperado en el servidor");
    }

    private ResponseEntity<ErrorRespuesta> responder(HttpStatus estado, String mensaje) {
        return ResponseEntity.status(estado)
                .body(ErrorRespuesta.de(estado.value(), estado.getReasonPhrase(), mensaje));
    }
}
