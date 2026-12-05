package com.cofeapp.backend.audit.dto;

import java.util.List;

/** Una página de la bitácora. {@code page} arranca en 0. */
public record AuditPageResponse(
    List<AuditLogResponse> items, int page, int size, long totalElements, int totalPages) {}
