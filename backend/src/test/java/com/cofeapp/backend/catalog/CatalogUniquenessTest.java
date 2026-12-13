package com.cofeapp.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class CatalogUniquenessTest extends IntegrationTest {

  @Test
  void categoryNamesAreUniquePerBusinessIncludingInactiveCategories() throws Exception {
    Tenant cafe = newBusiness();
    Tenant anotherCafe = newBusiness();
    String category = id(post(cafe.token(), "/categories", Map.of("name", " Café "), 201));
    String other = id(post(cafe.token(), "/categories", Map.of("name", "Postres"), 201));

    post(cafe.token(), "/categories", Map.of("name", "CAFE"), 409);
    patch(cafe.token(), "/categories/" + other, Map.of("name", "cafe"), 409);
    patch(cafe.token(), "/categories/" + category, Map.of("name", "Café"), 200);
    post(anotherCafe.token(), "/categories", Map.of("name", "cafe"), 201);
    delete(cafe.token(), "/categories/" + category, 204);
    assertThat(post(cafe.token(), "/categories", Map.of("name", "cafe"), 409).path("message").asText())
        .contains("Reactivala");
  }

  @Test
  void productNamesAndSkusAreUniquePerBusiness() throws Exception {
    Tenant cafe = newBusiness();
    Tenant anotherCafe = newBusiness();
    String category = id(post(cafe.token(), "/categories", Map.of("name", "Bebidas"), 201));
    String otherCategory = id(post(cafe.token(), "/categories", Map.of("name", "Especiales"), 201));
    String latte = id(post(cafe.token(), "/products", product(category, "Latte", " LAT-1 "), 201));
    String tea = id(post(cafe.token(), "/products", product(category, "Té", ""), 201));
    post(cafe.token(), "/products", product(category, "Agua", ""), 201);

    post(cafe.token(), "/products", product(otherCategory, "LATTE", "LAT-2"), 409);
    patch(cafe.token(), "/products/" + tea, Map.of("name", "Latte"), 409);
    post(cafe.token(), "/products", product(category, "Otro", "lat-1"), 409);
    patch(cafe.token(), "/products/" + tea, Map.of("sku", "lat-1"), 409);
    patch(cafe.token(), "/products/" + latte, Map.of("name", "Latte", "sku", "LAT-1"), 200);

    String foreignCategory = id(post(anotherCafe.token(), "/categories", Map.of("name", "Bebidas"), 201));
    post(anotherCafe.token(), "/products", product(foreignCategory, "Latte", "LAT-1"), 201);
  }

  @Test
  void discountNamesAreUniquePerBusiness() throws Exception {
    Tenant cafe = newBusiness();
    Tenant anotherCafe = newBusiness();
    Map<String, Object> discount = Map.of("name", "Cortesía", "type", "FIXED_AMOUNT", "value", 100);
    String other = id(post(cafe.token(), "/discounts",
        Map.of("name", "Club", "type", "FIXED_AMOUNT", "value", 100), 201));

    post(cafe.token(), "/discounts", discount, 201);
    post(cafe.token(), "/discounts", discount, 409);
    call(HttpMethod.PUT, "/discounts/" + other, cafe.token(), discount, 409);
    post(anotherCafe.token(), "/discounts", discount, 201);
  }

  @Test
  void ingredientNamesAreUniquePerBusiness() throws Exception {
    Tenant cafe = newBusiness();
    Tenant anotherCafe = newBusiness();
    Map<String, Object> ingredient = Map.of("name", "Azúcar", "unit", "g");
    String other = id(post(cafe.token(), "/stock/ingredients", Map.of("name", "Sal", "unit", "g"), 201));

    post(cafe.token(), "/stock/ingredients", ingredient, 201);
    assertThat(post(cafe.token(), "/stock/ingredients", ingredient, 409).path("message").asText())
        .contains("Ya existe un insumo");
    patch(cafe.token(), "/stock/ingredients/" + other, Map.of("name", "azucar"), 409);
    post(anotherCafe.token(), "/stock/ingredients", ingredient, 201);
  }

  private static Map<String, Object> product(String category, String name, String sku) {
    return Map.of("categoryId", category, "name", name, "sku", sku, "price", 1000);
  }
}
