package com.cofeapp.backend.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cofeapp.backend.common.context.TenantContext;
import com.cofeapp.backend.common.context.TenantContext.TenantStore;
import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bitácora de auditoría (C29): la base. Las acciones reales del café se
 * auditan en C30; acá se prueba la infraestructura con un bean de prueba
 * ({@link Probe}) que usa {@link Audited} igual que lo va a usar cualquier
 * servicio, y la bitácora se lee por la API como la ve el dueño.
 */
@DisplayName("Bitácora de auditoría")
class AuditTest extends IntegrationTest {

  /** Servicio de prueba: Spring le arma el proxy con el aspecto, como a cualquier servicio real. */
  static class Probe {

    @Transactional
    @Audited(action = "TEST_DONE", entity = "TEST")
    public Map<String, String> done(String id) {
      return Map.of("ok", id); // Sin id() ni getId(): el aspecto usa el primer argumento String.
    }

    @Transactional
    @Audited(action = "TEST_FAILED", entity = "TEST")
    public void fails(String id) {
      throw new IllegalArgumentException("la acción falla");
    }

    /** Graba a mano y después falla: el rollback se tiene que llevar el registro. */
    @Transactional
    public void recordsThenFails(AuditService auditService, String id) {
      auditService.record("TEST_ROLLED_BACK", "TEST", id, Map.of("antes", 1, "despues", 2));
      throw new IllegalArgumentException("falla después de grabar");
    }

    @Transactional
    public void recordsWithDetail(AuditService auditService, String id) {
      auditService.record("TEST_DETAIL", "TEST", id, Map.of("antes", "100.00", "despues", "120.00"));
    }
  }

  @TestConfiguration
  static class ProbeConfig {
    @Bean
    Probe auditProbe() {
      return new Probe();
    }
  }

  @Autowired private Probe probe;
  @Autowired private AuditService auditService;
  @Autowired private TenantContext tenantContext;

  @Test
  @DisplayName("Una acción auditada deja un registro con quién, qué, sobre qué y cuándo")
  void auditedActionLeavesRecord() throws Exception {
    Tenant cafe = newBusiness();
    asOwner(cafe, () -> probe.done("producto-123"));

    JsonNode page = get(cafe.token(), "/audit");
    List<JsonNode> items = items(page);
    assertThat(items).hasSize(1);
    JsonNode log = items.get(0);
    assertThat(log.get("action").asText()).isEqualTo("TEST_DONE");
    assertThat(log.get("entityType").asText()).isEqualTo("TEST");
    assertThat(log.get("entityId").asText()).isEqualTo("producto-123");
    assertThat(log.get("userId").asText()).isEqualTo(cafe.userId());
    assertThat(log.get("userName").asText()).isEqualTo("Dueño Prueba");
    assertThat(log.get("createdAt").asText()).isNotBlank();
    assertThat(page.get("totalElements").asLong()).isEqualTo(1);
  }

  @Test
  @DisplayName("Una acción que falla no deja nada, aunque haya grabado antes de fallar")
  void failedActionLeavesNothing() throws Exception {
    Tenant cafe = newBusiness();

    assertThatThrownBy(() -> asOwner(cafe, () -> probe.fails("x"))).hasMessageContaining("la acción falla");
    assertThatThrownBy(() -> asOwner(cafe, () -> probe.recordsThenFails(auditService, "y")))
        .hasMessageContaining("falla después de grabar");

    assertThat(items(get(cafe.token(), "/audit"))).isEmpty();
  }

  @Test
  @DisplayName("Grabar fuera de una transacción explota en vez de fallar en silencio")
  void recordOutsideTransactionFails() throws Exception {
    Tenant cafe = newBusiness();

    assertThatThrownBy(() -> asOwner(cafe, () -> auditService.record("TEST", "TEST", null, null)))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  @DisplayName("Un café no ve la bitácora de otro")
  void businessesAreIsolated() throws Exception {
    Tenant cafe = newBusiness();
    Tenant otroCafe = newBusiness();
    asOwner(cafe, () -> probe.done("del-primer-cafe"));

    assertThat(items(get(otroCafe.token(), "/audit"))).isEmpty();
    assertThat(items(get(otroCafe.token(), "/audit?userId=" + cafe.userId()))).isEmpty();
    assertThat(items(get(cafe.token(), "/audit"))).hasSize(1);
  }

  @Test
  @DisplayName("Un WAITER (y un SUPERVISOR) reciben 403; un ADMIN la puede leer")
  void onlyOwnerAndAdmin() throws Exception {
    Tenant cafe = newBusiness();

    get(newStaff(cafe, "WAITER").token(), "/audit", 403);
    get(newStaff(cafe, "SUPERVISOR").token(), "/audit", 403);
    get(newStaff(cafe, "ADMIN").token(), "/audit", 200);
    get(null, "/audit", 401);
  }

  @Test
  @DisplayName("No hay forma de modificar ni borrar la bitácora por la API")
  void readOnly() throws Exception {
    Tenant cafe = newBusiness();
    asOwner(cafe, () -> probe.done("z"));
    String id = items(get(cafe.token(), "/audit")).get(0).get("id").asText();

    post(cafe.token(), "/audit", Map.of("action", "INVENTADO"), 405);
    delete(cafe.token(), "/audit", 405);
    delete(cafe.token(), "/audit/" + id, 404);
    patch(cafe.token(), "/audit/" + id, Map.of("action", "CAMBIADO"), 404);

    assertThat(items(get(cafe.token(), "/audit"))).singleElement()
        .satisfies(log -> assertThat(log.get("action").asText()).isEqualTo("TEST_DONE"));
  }

  @Test
  @DisplayName("Filtros, detalle en JSON y paginación, lo más nuevo primero")
  void filtersAndPaging() throws Exception {
    Tenant cafe = newBusiness();
    asOwner(cafe, () -> probe.done("a"));
    asOwner(cafe, () -> probe.done("b"));
    asOwner(cafe, () -> probe.recordsWithDetail(auditService, "c"));

    JsonNode soloDetalle = get(cafe.token(), "/audit?action=TEST_DETAIL");
    assertThat(items(soloDetalle)).singleElement().satisfies(log -> {
      assertThat(log.get("detail").get("antes").asText()).isEqualTo("100.00");
      assertThat(log.get("detail").get("despues").asText()).isEqualTo("120.00");
    });

    JsonNode primera = get(cafe.token(), "/audit?size=2&page=0");
    assertThat(items(primera)).hasSize(2);
    assertThat(items(primera).get(0).get("entityId").asText()).isEqualTo("c");
    assertThat(primera.get("totalElements").asLong()).isEqualTo(3);
    assertThat(primera.get("totalPages").asInt()).isEqualTo(2);
    assertThat(items(get(cafe.token(), "/audit?size=2&page=1"))).hasSize(1);

    assertThat(items(get(cafe.token(), "/audit?from=2000-01-01T00:00:00Z&to=2000-01-02T00:00:00Z"))).isEmpty();
    get(cafe.token(), "/audit?from=ayer", 400);
    get(cafe.token(), "/audit?size=1000", 400);
  }

  // ---------------------------------------------------------------------

  /** Corre la acción como el dueño del café, igual que lo haría una request autenticada. */
  private void asOwner(Tenant cafe, Runnable action) {
    tenantContext.open(new TenantStore(cafe.businessId(), null, cafe.userId(), "OWNER", cafe.email()));
    try {
      action.run();
    } finally {
      tenantContext.clear();
    }
  }

  private static List<JsonNode> items(JsonNode page) {
    List<JsonNode> list = new ArrayList<>();
    page.get("items").forEach(list::add);
    return list;
  }
}
