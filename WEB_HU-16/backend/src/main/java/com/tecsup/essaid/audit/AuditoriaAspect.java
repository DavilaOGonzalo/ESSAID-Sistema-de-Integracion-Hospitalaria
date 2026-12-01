package com.tecsup.essaid.audit;

import com.tecsup.essaid.security.UsuarioActual;
import com.tecsup.essaid.security.UsuarioPrincipal;
import com.tecsup.essaid.service.AuditoriaService;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * ASPECTO DE AUDITORIA (Programacion Orientada a Aspectos - AOP).
 *
 * Se ejecuta automaticamente DESPUES de que termina bien cualquier metodo marcado con @Auditable.
 * Asi la logica de auditoria esta en un solo lugar y no se repite en cada servicio.
 *
 * Registra: usuario, rol, fecha/hora, operacion, entidad e ID del registro afectado.
 *
 * @Order(1): este aspecto envuelve a @Transactional, por eso solo audita cuando la
 * transaccion ya se confirmo (commit). Si la operacion falla, no se registra nada.
 */
@Aspect
@Component
@Order(1)
public class AuditoriaAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaAspect.class);

    private final AuditoriaService auditoriaService;

    public AuditoriaAspect(AuditoriaService auditoriaService) {
        this.auditoriaService = auditoriaService;
    }

    @AfterReturning(pointcut = "@annotation(auditable)", returning = "resultado", argNames = "joinPoint,auditable,resultado")
    public void auditar(JoinPoint joinPoint, Auditable auditable, Object resultado) {
        try {
            Optional<UsuarioPrincipal> actual = UsuarioActual.obtener();

            // Si no hay sesion (ej: registro publico), el autor es el mismo usuario creado
            String usuario = actual.map(UsuarioPrincipal::getUsername)
                    .orElseGet(() -> leerTexto(resultado, "correo").orElse("anonimo"));
            String rol = actual.map(UsuarioPrincipal::getRol)
                    .orElseGet(() -> leerTexto(resultado, "rol").orElse(null));

            Long entidadId = leerId(resultado).orElseGet(() -> primerIdDeArgumentos(joinPoint.getArgs()));

            String detalle = auditable.detalle().isBlank()
                    ? joinPoint.getSignature().getName()
                    : auditable.detalle();

            auditoriaService.registrar(usuario, rol, auditable.operacion(),
                    auditable.entidad(), entidadId, detalle);

        } catch (Exception e) {
            // La auditoria nunca debe romper la operacion principal
            log.warn("No se pudo registrar la auditoria: {}", e.getMessage());
        }
    }

    /** Busca el ID en el objeto devuelto (metodo id() de un record o getId() de una clase). */
    private Optional<Long> leerId(Object objeto) {
        return invocar(objeto, "id").or(() -> invocar(objeto, "getId"))
                .filter(Long.class::isInstance)
                .map(Long.class::cast);
    }

    private Optional<String> leerTexto(Object objeto, String campo) {
        String getter = "get" + Character.toUpperCase(campo.charAt(0)) + campo.substring(1);
        return invocar(objeto, campo).or(() -> invocar(objeto, getter)).map(String::valueOf);
    }

    private Optional<Object> invocar(Object objeto, String metodo) {
        if (objeto == null) {
            return Optional.empty();
        }
        try {
            Method m = objeto.getClass().getMethod(metodo);
            return Optional.ofNullable(m.invoke(objeto));
        } catch (ReflectiveOperationException e) {
            return Optional.empty();
        }
    }

    /** Si el metodo no devuelve nada (void), se usa el primer argumento Long (el id). */
    private Long primerIdDeArgumentos(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Long id) {
                return id;
            }
        }
        return null;
    }
}
