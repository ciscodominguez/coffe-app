package com.cofeapp.backend.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderCategoryTest extends IntegrationTest {

  @Test
  void inactiveCategoryBlocksNewOrdersAndAdditionalItems() throws Exception {
    Tenant cafe = newBusiness();
    Staff waiter = newStaff(cafe, "WAITER");
    String categoryId = id(post(cafe.token(), "/categories", Map.of("name", "Postres"), 201));
    String productId = id(post(cafe.token(), "/products",
        Map.of("categoryId", categoryId, "name", "Flan", "price", 1000), 201));
    JsonNode order = createOrder(waiter.token(), cafe.locationId(), null, item(productId, 1));

    delete(cafe.token(), "/categories/" + categoryId, 204);

    String message = "Flan no está disponible: su categoría está dada de baja.";
    JsonNode rejectedOrder = createOrderWithKey(
        waiter.token(), cafe.locationId(), null, UUID.randomUUID().toString(), 400, item(productId, 1));
    assertThat(rejectedOrder.get("message").asText()).isEqualTo(message);

    JsonNode rejectedItem = addItems(waiter.token(), id(order), 400, item(productId, 1));
    assertThat(rejectedItem.get("message").asText()).isEqualTo(message);
    assertThat(get(waiter.token(), "/orders/" + id(order)).get("items")).hasSize(1);
  }
}
