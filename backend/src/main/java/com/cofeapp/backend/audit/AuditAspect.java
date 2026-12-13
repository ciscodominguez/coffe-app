package com.cofeapp.backend.audit;

import java.lang.reflect.Method;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Procesa {@link Audited}: cuando el método anotado termina SIN excepción,
 * graba el registro con {@link AuditService#record}. Si el método tira una
 * excepción, {@code @AfterReturning} no corre y no queda nada.
 *
 * <p>Orden: {@code LOWEST_PRECEDENCE} hace que este aspecto sea el más
 * "interno", y {@link AuditConfig} pone el de transacciones justo por
 * fuera. Así el registro se graba ADENTRO de la transacción del método: si
 * después algo hace rollback, el registro se va con la acción.
 *
 * <p>Id de lo que se tocó: se toma del resultado ({@code id()} de un record
 * o {@code getId()} de una entidad/DTO). Si el método no devuelve nada (una
 * baja, por ejemplo), se usa el primer argumento {@code String}, que en este
 * proyecto es siempre el id del path.
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class AuditAspect {

  private final AuditService auditService;

  @AfterReturning(pointcut = "@annotation(audited)", returning = "result")
  public void afterSuccess(JoinPoint joinPoint, Audited audited, Object result) {
    auditService.record(audited.action(), audited.entity(), entityId(result, joinPoint.getArgs()), null);
  }

  static String entityId(Object result, Object[] args) {
    String fromResult = idOf(result);
    if (fromResult != null) return fromResult;
    for (Object arg : args) {
      if (arg instanceof String text) return text;
    }
    return null;
  }

  private static String idOf(Object result) {
    if (result == null) return null;
    for (String name : new String[] {"id", "getId"}) {
      try {
        Method method = result.getClass().getMethod(name);
        if (method.getParameterCount() == 0) {
          Object value = method.invoke(result);
          if (value != null) return value.toString();
        }
      } catch (ReflectiveOperationException | RuntimeException ignored) {
        // Ese resultado no tiene ese método: probar el siguiente.
      }
    }
    return null;
  }
}
