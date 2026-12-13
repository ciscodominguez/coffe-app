package com.cofeapp.backend.audit;

import com.cofeapp.backend.domain.AuditLog;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bitácora del café actual: el filtro de tenant de Hibernate restringe esta
 * query (y su count) al café de la request, como en el resto de las
 * entidades. Todos los filtros son opcionales.
 */
public interface AuditLogRepository extends JpaRepository<AuditLog, String> {

  @Query(
      "select a from AuditLog a"
          + " where (:from is null or a.createdAt >= :from)"
          + " and (:to is null or a.createdAt < :to)"
          + " and (:userId is null or a.userId = :userId)"
          + " and (:action is null or a.action = :action)"
          + " order by a.createdAt desc, a.id desc")
  Page<AuditLog> search(
      @Param("from") Instant from,
      @Param("to") Instant to,
      @Param("userId") String userId,
      @Param("action") String action,
      Pageable pageable);
}
