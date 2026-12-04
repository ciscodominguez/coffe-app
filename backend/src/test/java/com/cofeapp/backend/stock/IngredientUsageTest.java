package com.cofeapp.backend.stock;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Desactivar un insumo que está en recetas u opciones pide confirmación. */
@DisplayName("Insumos usados en recetas")
class IngredientUsageTest extends IntegrationTest {

  @Test
  @DisplayName("Desactivar un insumo en uso sin confirmar da 409 y dice qué productos lo usan")
  void deactivateInUseWithoutConfirmation() throws Exception {
    Tenant cafe = newBusiness();
    String leche = newIngredient(cafe, "Leche", "ml");
    String latte = newProduct(cafe, "Latte", "1800");
    String capuchino = newProduct(cafe, "Capuchino", "1900");
    useInRecipe(cafe, latte, leche);
    useInRecipe(cafe, capuchino, leche);
    post(
        cafe.token(),
        "/option-groups",
        Map.of(
            "name", "Extra",
            "minSelect", 0,
            "maxSelect", 1,
            "options",
                List.of(
                    Map.of("name", "Más leche", "priceDelta", 0, "ingredientId", leche, "ingredientQuantity", 50))),
        201);

    JsonNode usage = get(cafe.token(), "/stock/ingredients/" + leche + "/usage");
    assertThat(usage.get("products").findValuesAsText("name")).containsExactly("Capuchino", "Latte");
    assertThat(usage.get("options").findValuesAsText("name")).containsExactly("Más leche (Extra)");

    JsonNode error = patch(cafe.token(), "/stock/ingredients/" + leche, Map.of("isActive", false), 409);
    assertThat(error.get("message").asText()).startsWith("Lo usan: Capuchino, Latte y Más leche (Extra).");

    assertThat(ingredient(cafe, leche).get("isActive").asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Confirmando, el insumo en uso se desactiva")
  void deactivateInUseWithConfirmation() throws Exception {
    Tenant cafe = newBusiness();
    String leche = newIngredient(cafe, "Leche", "ml");
    String latte = newProduct(cafe, "Latte", "1800");
    useInRecipe(cafe, latte, leche);

    JsonNode updated =
        patch(
            cafe.token(),
            "/stock/ingredients/" + leche,
            Map.of("isActive", false, "confirmDeactivate", true),
            200);

    assertThat(updated.get("isActive").asBoolean()).isFalse();
  }

  @Test
  @DisplayName("Un insumo que no usa nadie se desactiva directo")
  void deactivateUnused() throws Exception {
    Tenant cafe = newBusiness();
    String canela = newIngredient(cafe, "Canela", "g");

    JsonNode usage = get(cafe.token(), "/stock/ingredients/" + canela + "/usage");
    assertThat(usage.get("products")).isEmpty();
    assertThat(usage.get("options")).isEmpty();

    JsonNode updated = patch(cafe.token(), "/stock/ingredients/" + canela, Map.of("isActive", false), 200);

    assertThat(updated.get("isActive").asBoolean()).isFalse();
  }

  // ---------------------------------------------------------------------

  private String newIngredient(Tenant cafe, String name, String unit) throws Exception {
    return post(cafe.token(), "/stock/ingredients", Map.of("name", name, "unit", unit), 201).get("id").asText();
  }

  private void useInRecipe(Tenant cafe, String productId, String ingredientId) throws Exception {
    patch(
        cafe.token(),
        "/stock/products/" + productId + "/config",
        Map.of(
            "stockMode",
            "RECIPE",
            "recipeItems",
            List.of(Map.<String, Object>of("ingredientId", ingredientId, "quantityPerUnit", 150))),
        200);
  }

  private JsonNode ingredient(Tenant cafe, String ingredientId) throws Exception {
    for (JsonNode row : get(cafe.token(), "/stock/ingredients")) {
      if (row.get("id").asText().equals(ingredientId)) return row;
    }
    throw new AssertionError("No aparece el insumo " + ingredientId + ".");
  }
}
