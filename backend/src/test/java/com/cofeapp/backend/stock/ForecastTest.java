package com.cofeapp.backend.stock;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.report.ReportService;
import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Pronóstico de reposición de punta a punta: ventas por API, fechas movidas en la base y el endpoint. */
@DisplayName("Pronóstico de reposición (endpoint)")
class ForecastTest extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;

  /** "Hoy" como lo ve el servicio (mismo huso). */
  private static LocalDate today() {
    return LocalDate.now(ReportService.DEFAULT_ZONE);
  }

  /** Vende {@code qty} unidades y mueve el cierre al mediodía (hora de Buenos Aires) de {@code day}. */
  private void sale(Tenant cafe, Staff cocina, String product, int qty, LocalDate day) throws Exception {
    JsonNode order = createOrder(cafe.token(), cafe.locationId(), null, item(product, qty));
    pay(cafe.token(), id(order), "CASH", String.valueOf(1500 * qty), 201);
    setStatus(cocina.token(), id(order), "IN_PREPARATION", 200);
    setStatus(cocina.token(), id(order), "READY", 200);
    setStatus(cafe.token(), id(order), "DELIVERED", 200);
    LocalDateTime noonUtc = day.atTime(15, 0); // 12:00 en Buenos Aires
    jdbc.update("update orders set closed_at = ? where id = ?", noonUtc, id(order));
  }

  private JsonNode forecast(Tenant cafe, int leadDays, int coverDays, int expectedStatus) throws Exception {
    return get(
        cafe.token(),
        "/stock/forecast?locationId=" + cafe.locationId() + "&windowDays=28&leadDays=" + leadDays + "&coverDays=" + coverDays,
        expectedStatus);
  }

  private JsonNode row(JsonNode rows, String name) {
    for (JsonNode row : rows) if (name.equals(row.get("ingredientName").asText())) return row;
    throw new AssertionError("No está el insumo " + name);
  }

  @Test
  @DisplayName("Ventas del mismo día de la semana en las últimas 4 semanas: promedio, días que alcanza y cuánto comprar")
  void forecastFromSales() throws Exception {
    Tenant cafe = newBusiness();
    openCash(cafe.token(), cafe.locationId(), "0");
    Staff cocina = newStaff(cafe, "KITCHEN");
    String leche = post(cafe.token(), "/stock/ingredients", Map.of("name", "Leche", "unit", "ml"), 201).get("id").asText();
    String azucar = post(cafe.token(), "/stock/ingredients", Map.of("name", "Azúcar", "unit", "g"), 201).get("id").asText();
    String latte = newProduct(cafe, "Latte", "1500");
    patch(
        cafe.token(),
        "/stock/products/" + latte + "/config",
        Map.of(
            "stockMode",
            "RECIPE",
            "recipeItems",
            List.of(Map.<String, Object>of("ingredientId", leche, "quantityPerUnit", 150))),
        200);

    // 2 lattes (300 ml) el mismo día de la semana que hoy, 4 semanas seguidas.
    for (int weeks = 1; weeks <= 4; weeks++) sale(cafe, cocina, latte, 2, today().minusWeeks(weeks));

    // Las ventas ya descontaron stock: se fija el conteo recién ahora.
    post(cafe.token(), "/stock/ingredients/" + leche + "/adjust",
        Map.of("locationId", cafe.locationId(), "newQuantity", new BigDecimal("100"), "reason", "Conteo"), 200);
    post(cafe.token(), "/stock/ingredients/" + azucar + "/adjust",
        Map.of("locationId", cafe.locationId(), "newQuantity", new BigDecimal("50"), "reason", "Conteo"), 200);

    // Cada martes se consumen 300 ml (2 lattes). Con entrega en 2 días y cobertura de 7 son 9 días hacia adelante: el martes cae 1 vez.
    JsonNode rows = forecast(cafe, 2, 7, 200);
    JsonNode milk = row(rows, "Leche");
    assertThat(new BigDecimal(milk.get("dailyAverage").asText())).isEqualByComparingTo("42.86"); // 1200 / 28
    assertThat(milk.get("daysLeft").asInt()).isEqualTo(6); // sin ventas hasta el martes (día 7), que gasta 300 y no alcanza
    assertThat(new BigDecimal(milk.get("toBuy").asText())).isEqualByComparingTo("200.00"); // 300 previstos - 100 en stock

    // Con entrega a 7 días y cobertura de 7 son 14 días: el martes cae 2 veces, 600 - 100 = 500.
    assertThat(new BigDecimal(row(forecast(cafe, 7, 7, 200), "Leche").get("toBuy").asText())).isEqualByComparingTo("500.00");

    // El insumo sin ventas queda "sin consumo" y va al final.
    JsonNode sugar = row(rows, "Azúcar");
    assertThat(sugar.get("daysLeft").isNull()).isTrue();
    assertThat(new BigDecimal(sugar.get("toBuy").asText())).isEqualByComparingTo("0.00");
    assertThat(rows.get(0).get("ingredientName").asText()).isEqualTo("Leche");
    assertThat(rows.get(rows.size() - 1).get("ingredientName").asText()).isEqualTo("Azúcar");
  }

  @Test
  @DisplayName("Parámetros fuera de rango dan 400, un mozo no entra y otro café no ve estos insumos")
  void validationAndPermissions() throws Exception {
    Tenant cafe = newBusiness();
    Tenant otro = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");
    post(otro.token(), "/stock/ingredients", Map.of("name", "Del otro café", "unit", "g"), 201);

    get(cafe.token(), "/stock/forecast?locationId=" + cafe.locationId() + "&windowDays=3&leadDays=2&coverDays=7", 400);
    get(cafe.token(), "/stock/forecast?locationId=" + cafe.locationId() + "&windowDays=28&leadDays=-1&coverDays=7", 400);
    get(cafe.token(), "/stock/forecast?locationId=" + cafe.locationId() + "&windowDays=28&leadDays=2&coverDays=999", 400);
    get(mozo.token(), "/stock/forecast?locationId=" + cafe.locationId() + "&windowDays=28&leadDays=2&coverDays=7", 403);
    assertThat(forecast(cafe, 2, 7, 200)).isEmpty();
  }

  @Test
  @DisplayName("El Excel de la lista de compras es un .xlsx con el encabezado y los insumos; un mozo no lo baja")
  void excel() throws Exception {
    Tenant cafe = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");
    post(cafe.token(), "/stock/ingredients", Map.of("name", "Leche", "unit", "ml"), 201);
    String url = "/stock/forecast.xlsx?locationId=" + cafe.locationId();

    MvcResult result = mvc.perform(MockMvcRequestBuilders.get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + cafe.token())).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat(result.getResponse().getContentType()).contains("spreadsheetml");
    assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment", "lista-de-compras", ".xlsx");
    StringBuilder content = new StringBuilder();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
      ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null) content.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
    }
    assertThat(content.toString()).contains("Comprar", "Días que alcanza", "Leche", "Sin consumo");

    MvcResult denied = mvc.perform(MockMvcRequestBuilders.get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + mozo.token())).andReturn();
    assertThat(denied.getResponse().getStatus()).isEqualTo(403);
  }
}
