-- ============================================================================
-- COFFE_APP — V23__audit_log.sql (MySQL 8)
-- ============================================================================
-- C29: bitácora de auditoría. Quién hizo qué y cuándo, por café.
--
-- Cada fila la escribe el backend dentro de la MISMA transacción de la
-- acción (AuditService.record con propagation = MANDATORY): si la acción
-- falla y se deshace, su registro también. La API es de solo lectura
-- (GET /audit): no hay forma de editar ni borrar registros.
--
-- user_name se copia al momento de la acción: si después la persona cambia
-- de nombre o se da de baja, la bitácora muestra quién era en ese momento.
-- detail es JSON libre (por ejemplo, el valor anterior y el nuevo).
-- updated_at existe solo porque toda entidad hereda de BaseEntity; en esta
-- tabla siempre es igual a created_at.
-- ============================================================================

CREATE TABLE audit_log (
  id           CHAR(36)     NOT NULL,
  business_id  CHAR(36)     NOT NULL,
  user_id      CHAR(36)     NOT NULL,
  user_name    VARCHAR(255) NOT NULL,
  action       VARCHAR(60)  NOT NULL,
  entity_type  VARCHAR(40)  NOT NULL,
  entity_id    CHAR(36)     NULL,
  detail       TEXT         NULL,
  created_at   DATETIME(6)  NOT NULL,
  updated_at   DATETIME(6)  NOT NULL,
  PRIMARY KEY (id),
  KEY idx_audit_log_business_created (business_id, created_at),
  CONSTRAINT fk_audit_log_business FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
