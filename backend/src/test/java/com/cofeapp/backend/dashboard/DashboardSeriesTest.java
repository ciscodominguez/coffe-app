package com.cofeapp.backend.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Series de ventas para los gráficos del Inicio: por día y por hora. */
@DisplayName("Ventas por día y por hora")
class DashboardSeriesTest extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;

  private static final String FROM = "2026-09-01T03:00:00Z"; // 1 de septiembre 00:00 en Buenos Aires
  private static final String TO = "2026-09-05T03:00:00Z"; // 5 de septiembre 00:00 en Buenos Aires

  /** Vende {@code qty} Lattes de $1000 y mueve el cierre del pedido a {@code closedAtUtc} (hora UTC). */
  private void sale(Tenant cafe, Staff cocina, String product, int qty, LocalDateTime closedAtUtc) throws Exception {
    openCashIfNeeded(cafe);
    JsonNode order = createOrder(cafe.token(), cafe.locationId(), null, item(product, qty));
    pay(cafe.token(), id(order), "CASH", String.valueOf(1000 * qty), 201);
    setStatus(cocina.token(), id(order), "IN_PREPARATION", 200);
    setStatus(cocina.token(), id(order), "READY", 200);
    setStatus(cafe.token(), id(order), "DELIVERED", 200);
    jdbc.update("update orders set closed_at = ? where id = ?", closedAtUtc, id(order));
  }

  private final java.util.Set<String> cashOpen = new java.util.HashSet<>();

  private void openCashIfNeeded(Tenant cafe) throws Exception {
    if (cashOpen.add(cafe.locationId())) openCash(cafe.token(), cafe.locationId(), "0");
  }

  private JsonNode series(Tenant cafe, String groupBy, int expectedStatus) throws Exception {
    return get(
        cafe.token(),
        "/dashboard/series?locationId=" + cafe.locationId() + "&from=" + FROM + "&to=" + TO + "&groupBy=" + groupBy,
        expectedStatus);
  }

  @Test
  @DisplayName("Por día: ventas y pedidos de días conocidos dan los totales correctos")
  void byDay() throws Exception {
    Tenant cafe = newBusiness();
    Staff cocina = newStaff(cafe, "KITCHEN");
    String latte = newProduct(cafe, "Latte", "1000");
    sale(cafe, cocina, latte, 2, LocalDateTime.of(2026, 9, 2, 15, 0)); // 12:00 en Buenos Aires
    sale(cafe, cocina, latte, 1, LocalDateTime.of(2026, 9, 2, 20, 0)); // 17:00
    sale(cafe, cocina, latte, 3, LocalDateTime.of(2026, 9, 4, 15, 0));

    JsonNode points = series(cafe, "DAY", 200);
    java.util.Map<String, JsonNode> byLabel = new java.util.HashMap<>();
    points.forEach(p -> byLabel.put(p.get("label").asText(), p));

    assertMoney(byLabel.get("2026-09-02").get("salesTotal"), "3000");
    assertThat(byLabel.get("2026-09-02").get("orderCount").asLong()).isEqualTo(2);
    assertMoney(byLabel.get("2026-09-04").get("salesTotal"), "3000");
    assertThat(byLabel.get("2026-09-04").get("orderCount").asLong()).isEqualTo(1);
  }

  @Test
  @DisplayName("Los días sin ventas salen en 0 y por hora salen siempre las 24 horas")
  void emptyDaysAndHours() throws Exception {
    Tenant cafe = newBusiness();
    Staff cocina = newStaff(cafe, "KITCHEN");
    String latte = newProduct(cafe, "Latte", "1000");
    sale(cafe, cocina, latte, 1, LocalDateTime.of(2026, 9, 2, 15, 0));

    JsonNode days = series(cafe, "DAY", 200);
    assertThat(days).hasSize(5); // 1 al 5 de septiembre
    assertMoney(days.get(0).get("salesTotal"), "0");
    assertThat(days.get(0).get("orderCount").asLong()).isZero();

    JsonNode hours = series(cafe, "HOUR", 200);
    assertThat(hours).hasSize(24);
    assertThat(hours.get(0).get("label").asText()).isEqualTo("00");
    assertThat(hours.get(23).get("label").asText()).isEqualTo("23");
    assertMoney(hours.get(12).get("salesTotal"), "1000"); // 15:00 UTC = 12:00 en Buenos Aires
    assertMoney(hours.get(3).get("salesTotal"), "0");
  }

  @Test
  @DisplayName("La suma de la serie es igual al total del resumen del Inicio")
  void sumMatchesSummary() throws Exception {
    Tenant cafe = newBusiness();
    Staff cocina = newStaff(cafe, "KITCHEN");
    String latte = newProduct(cafe, "Latte", "1000");
    sale(cafe, cocina, latte, 2, LocalDateTime.of(2026, 9, 2, 15, 0));
    sale(cafe, cocina, latte, 4, LocalDateTime.of(2026, 9, 3, 9, 0));

    BigDecimal sum = BigDecimal.ZERO;
    for (JsonNode p : series(cafe, "DAY", 200)) sum = sum.add(new BigDecimal(p.get("salesTotal").asText()));
    JsonNode summary =
        get(cafe.token(), "/dashboard/summary?locationId=" + cafe.locationId() + "&from=" + FROM + "&to=" + TO, 200);
    assertThat(sum).isEqualByComparingTo(new BigDecimal(summary.get("totalSales").asText()));
    assertThat(sum).isEqualByComparingTo("6000");
  }

  @Test
  @DisplayName("Otro café no aparece, un rango de más de 92 días da 400 y un mozo no entra")
  void isolationAndLimits() throws Exception {
    Tenant cafe = newBusiness();
    Tenant otro = newBusiness();
    Staff cocinaOtro = newStaff(otro, "KITCHEN");
    Staff mozo = newStaff(cafe, "WAITER");
    String suyo = newProduct(otro, "Del otro café", "1000");
    sale(otro, cocinaOtro, suyo, 5, LocalDateTime.of(2026, 9, 2, 15, 0));

    for (JsonNode p : series(cafe, "DAY", 200)) {
      assertMoney(p.get("salesTotal"), "0");
    }
    get(mozo.token(), "/dashboard/series?locationId=" + cafe.locationId() + "&from=" + FROM + "&to=" + TO + "&groupBy=DAY", 403);
    get(
        cafe.token(),
        "/dashboard/series?locationId=" + cafe.locationId() + "&from=2026-01-01T00:00:00Z&to=2026-06-01T00:00:00Z&groupBy=DAY",
        400);
    series(cafe, "SEMANA", 400);
  }
}
