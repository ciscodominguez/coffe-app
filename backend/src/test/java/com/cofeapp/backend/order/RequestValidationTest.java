package com.cofeapp.backend.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestValidationTest extends IntegrationTest {

  @Test
  void rejectsOrderQuantityAbove999() throws Exception {
    Tenant cafe = newBusiness();
    String productId = newProduct(cafe, "Café", "1200");
    assertValidation(createOrderWithKey(cafe.token(), cafe.locationId(), null,
        UUID.randomUUID().toString(), 400, item(productId, 1000)), "La cantidad máxima por línea es 999.");
  }

  @Test
  void rejectsOutOfRangeProductPricesOnCreateAndUpdate() throws Exception {
    Tenant cafe = newBusiness();
    String categoryId = id(post(cafe.token(), "/categories", Map.of("name", "Bebidas"), 201));
    assertValidation(post(cafe.token(), "/products", Map.of(
        "name", "Café", "categoryId", categoryId, "price", 100_000_000), 400), "8 cifras enteras");
    String productId = newProduct(cafe, "Café", "1200");
    assertValidation(patch(cafe.token(), "/products/" + productId,
        Map.of("price", new BigDecimal("12.345")), 400), "2 decimales");
  }

  @Test
  void rejectsBlankNamesOnUpdate() throws Exception {
    Tenant cafe = newBusiness();
    String productId = newProduct(cafe, "Café", "1200");
    assertValidation(patch(cafe.token(), "/products/" + productId, Map.of("name", " "), 400),
        "El nombre no puede estar vacío.");
  }

  @Test
  void rejectsNegativeCategoryOrder() throws Exception {
    Tenant cafe = newBusiness();
    assertValidation(post(cafe.token(), "/categories", Map.of("name", "Bebidas", "displayOrder", -1), 400),
        "El orden no puede ser negativo.");
  }

  @Test
  void rejectsTableCapacityOutsideSupportedRange() throws Exception {
    Tenant cafe = newBusiness();
    assertValidation(post(cafe.token(), "/tables",
        Map.of("locationId", cafe.locationId(), "number", 1, "capacity", 0), 400),
        "La capacidad mínima es de 1 persona.");
    assertValidation(post(cafe.token(), "/tables",
        Map.of("locationId", cafe.locationId(), "number", 1, "capacity", 51), 400),
        "La capacidad máxima es de 50 personas.");
  }

  private static void assertValidation(JsonNode response, String message) {
    assertThat(response.path("message").isArray()).isTrue();
    assertThat(response.path("message").toString()).contains(message);
  }
}
