package com.cofeapp.backend.audit;

import com.cofeapp.backend.audit.dto.AuditLogResponse;
import com.cofeapp.backend.audit.dto.AuditPageResponse;
import com.cofeapp.backend.common.context.TenantContext;
import com.cofeapp.backend.domain.AuditLog;
import com.cofeapp.backend.user.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Escribe y lee la bitácora de auditoría (C29).
 *
 * <p>Se escribe de dos formas: sola, con {@link Audited} en un método de
 * servicio (la procesa {@link AuditAspect}), o a mano con {@link #record}
 * cuando el detalle necesita algo que la anotación no ve, como el valor
 * anterior de un precio.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

  private final AuditLogRepository auditLogRepository;
  private final UserRepository userRepository;
  private final TenantContext tenantContext;
  private final ObjectMapper objectMapper;

  /**
   * Graba un registro con el usuario y el café de la request actual.
   *
   * <p>{@code propagation = MANDATORY}: tiene que llamarse DENTRO de la
   * transacción de la acción que se audita. Así, si la acción falla y se
   * deshace, su registro también; y si alguien lo llama fuera de una
   * transacción, explota con {@code IllegalTransactionStateException} en vez
   * de grabar a medias o perder el registro sin que nadie se entere.
   *
   * @param detail cualquier objeto serializable a JSON (un {@code Map} con
   *     "antes" y "después", por ejemplo), o {@code null}.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(String action, String entityType, String entityId, Object detail) {
    String userId = tenantContext.getUserId();

    AuditLog log = new AuditLog();
    log.setBusinessId(tenantContext.getBusinessId());
    log.setUserId(userId);
    log.setUserName(currentUserName(userId));
    log.setAction(action);
    log.setEntityType(entityType);
    log.setEntityId(entityId);
    log.setDetail(toJson(detail));
    auditLogRepository.save(log);
  }

  /** Bitácora del café actual, lo más nuevo primero. Todos los filtros son opcionales. */
  @Transactional(readOnly = true)
  public AuditPageResponse search(Instant from, Instant to, String userId, String action, int page, int size) {
    Page<AuditLog> result = auditLogRepository.search(from, to, userId, action, PageRequest.of(page, size));
    return new AuditPageResponse(
        result.getContent().stream().map(log -> AuditLogResponse.from(log, objectMapper)).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages());
  }

  /** "Nombre Apellido" de quien hace la acción; si no se encuentra, su email. */
  private String currentUserName(String userId) {
    return userRepository
        .findByIdScoped(userId)
        .map(user -> (user.getFirstName() + " " + user.getLastName()).strip())
        .filter(name -> !name.isEmpty())
        .orElseGet(tenantContext::getEmail);
  }

  private String toJson(Object detail) {
    if (detail == null) return null;
    try {
      return objectMapper.writeValueAsString(detail);
    } catch (JsonProcessingException ex) {
      throw new IllegalArgumentException("El detalle de la bitácora no se puede pasar a JSON.", ex);
    }
  }
}
