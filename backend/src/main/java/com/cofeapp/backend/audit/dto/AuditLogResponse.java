package com.cofeapp.backend.audit.dto;

import com.cofeapp.backend.domain.AuditLog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.Instant;

/** Un registro de la bitácora. {@code detail} viaja como JSON (o null). */
public record AuditLogResponse(
    String id,
    Instant createdAt,
    String userId,
    String userName,
    String action,
    String entityType,
    String entityId,
    JsonNode detail) {

  public static AuditLogResponse from(AuditLog log, ObjectMapper objectMapper) {
    return new AuditLogResponse(
        log.getId(),
        log.getCreatedAt(),
        log.getUserId(),
        log.getUserName(),
        log.getAction(),
        log.getEntityType(),
        log.getEntityId(),
        parseDetail(log.getDetail(), objectMapper));
  }

  private static JsonNode parseDetail(String detail, ObjectMapper objectMapper) {
    if (detail == null) return null;
    try {
      return objectMapper.readTree(detail);
    } catch (Exception ex) {
      return TextNode.valueOf(detail);
    }
  }
}
