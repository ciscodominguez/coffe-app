package com.cofeapp.backend.audit;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Ordena los aspectos para que {@link AuditAspect} corra ADENTRO de la
 * transacción del método auditado.
 *
 * <p>Sin esto, el aspecto de {@code @Transactional} y el de auditoría
 * tienen el mismo orden ({@code LOWEST_PRECEDENCE}) y Spring no garantiza
 * cuál envuelve a cuál. Con el de transacciones en
 * {@code LOWEST_PRECEDENCE - 1} queda siempre por fuera.
 *
 * <p>{@code proxyTargetClass = true} es el default de Spring Boot: hay que
 * repetirlo acá porque declarar {@code @EnableTransactionManagement} a mano
 * reemplaza la configuración automática.
 */
@Configuration
@EnableTransactionManagement(proxyTargetClass = true, order = Ordered.LOWEST_PRECEDENCE - 1)
public class AuditConfig {}
