package com.cofeapp.backend.domain;

import com.cofeapp.backend.common.tenant.TenantFilters;
import com.cofeapp.backend.common.tenant.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.Immutable;

/**
 * Un registro de la bitácora de auditoría (C29): quién hizo qué, sobre qué y
 * cuándo. Lo escribe solo {@link com.cofeapp.backend.audit.AuditService}.
 *
 * <p>{@link Immutable}: Hibernate nunca manda un UPDATE para esta entidad,
 * así que un registro, una vez grabado, no cambia. Tampoco hay endpoints
 * para editar ni borrar.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Immutable
@Table(name = "audit_log")
@Filter(name = TenantFilters.BUSINESS_FILTER, condition = "business_id = :businessId")
public class AuditLog extends TenantScopedEntity {

  @Column(name = "user_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
  private String userId;

  /** Copiado al momento de la acción: si después cambia el nombre, acá queda el de ese momento. */
  @Column(name = "user_name", nullable = false, length = 255)
  private String userName;

  /** Código de la acción, por ejemplo {@code ORDER_STATUS_CHANGED}. */
  @Column(nullable = false, length = 60)
  private String action;

  /** Tipo de lo que se tocó, por ejemplo {@code ORDER} o {@code PRODUCT}. */
  @Column(name = "entity_type", nullable = false, length = 40)
  private String entityType;

  @Column(name = "entity_id", length = 36, columnDefinition = "CHAR(36)")
  private String entityId;

  /** JSON libre con el detalle (por ejemplo, valor anterior y nuevo). */
  @Column(columnDefinition = "TEXT")
  private String detail;
}
