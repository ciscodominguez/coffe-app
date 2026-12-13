package com.cofeapp.backend.audit;

import com.cofeapp.backend.audit.dto.AuditPageResponse;
import com.cofeapp.backend.common.exception.BadRequestException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bitácora de auditoría del café (C29). SOLO LECTURA: a propósito no hay
 * POST/PUT/PATCH/DELETE. Los registros los escribe el backend solo, desde
 * {@link AuditService}, dentro de la transacción de cada acción.
 */
@RestController
@RequestMapping("/audit")
@RequiredArgsConstructor
public class AuditController {

  static final int MAX_PAGE_SIZE = 100;

  private final AuditService auditService;

  /**
   * {@code from}/{@code to}: instantes ISO-8601, opcionales ({@code to} no
   * incluido). {@code userId} y {@code action}: opcionales. Lo más nuevo
   * primero, paginado desde {@code page=0}.
   */
  @GetMapping
  @PreAuthorize("hasAnyAuthority('OWNER', 'ADMIN')")
  public AuditPageResponse search(
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String action,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    if (page < 0) throw new BadRequestException("La página no puede ser negativa.");
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new BadRequestException("El tamaño de página tiene que estar entre 1 y " + MAX_PAGE_SIZE + ".");
    }
    Instant fromInstant = parseInstant(from, "desde");
    Instant toInstant = parseInstant(to, "hasta");
    if (fromInstant != null && toInstant != null && !fromInstant.isBefore(toInstant)) {
      throw new BadRequestException("La fecha \"desde\" tiene que ser anterior a \"hasta\".");
    }
    return auditService.search(fromInstant, toInstant, blankToNull(userId), blankToNull(action), page, size);
  }

  private static Instant parseInstant(String value, String name) {
    if (value == null || value.isBlank()) return null;
    try {
      return Instant.parse(value.strip());
    } catch (DateTimeParseException e) {
      throw new BadRequestException("La fecha \"" + name + "\" no es válida.");
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
