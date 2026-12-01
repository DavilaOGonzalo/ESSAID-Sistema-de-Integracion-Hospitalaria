package com.tecsup.essaid.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un metodo de servicio para que su ejecucion quede registrada en la auditoria.
 *
 * Ejemplo:
 *   @Auditable(operacion = Operacion.MODIFICAR, entidad = "Usuario")
 *   public PerfilResponse actualizar(...)
 *
 * No hay que escribir codigo de auditoria en el metodo: AuditoriaAspect (AOP) lo hace solo.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Auditable {

    Operacion operacion();

    String entidad();

    String detalle() default "";
}
