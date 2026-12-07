package com.cofeapp.backend.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un método de servicio cuya ejecución exitosa queda en la bitácora.
 * La procesa {@link AuditAspect}: cuando el método termina sin excepción,
 * graba un registro con el usuario de la request, la acción y el id de lo
 * que se tocó.
 *
 * <pre>{@code
 * @Transactional
 * @Audited(action = "TABLE_DEACTIVATED", entity = "TABLE")
 * public void deactivate(String id) { ... }
 * }</pre>
 *
 * <p>Dos cuidados:
 * <ul>
 *   <li>El método tiene que correr dentro de una transacción (en general,
 *       con {@code @Transactional} en el mismo método). Si no, el registro
 *       explota en vez de perderse (ver {@link AuditService#record}).</li>
 *   <li>Como todo aspecto de Spring, solo actúa cuando el método se llama
 *       desde OTRO bean. Una llamada interna ({@code this.metodo()}) no pasa
 *       por el proxy y no deja registro.</li>
 * </ul>
 *
 * <p>Si hace falta el valor anterior (por ejemplo, un cambio de precio), no
 * alcanza con la anotación: usar {@link AuditService#record} a mano.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

  /** Código de la acción, en MAYÚSCULAS_CON_GUIONES: {@code ORDER_STATUS_CHANGED}. */
  String action();

  /** Tipo de entidad: {@code ORDER}, {@code PRODUCT}, {@code USER}... */
  String entity();
}
