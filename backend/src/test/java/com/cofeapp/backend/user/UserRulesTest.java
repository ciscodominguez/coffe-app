package com.cofeapp.backend.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.cofeapp.backend.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cambios de rol seguros (la sesión vieja se corta y el café nunca queda sin
 * dueño) y local válido al crear o editar usuarios.
 */
@DisplayName("Usuarios: roles, sesiones y local")
class UserRulesTest extends IntegrationTest {

  @Test
  @DisplayName("A un ADMIN se le baja el rol: su token viejo deja de servir al instante")
  void demotionRevokesSessions() throws Exception {
    Tenant cafe = newBusiness();
    Staff admin = newStaff(cafe, "ADMIN");
    get(admin.token(), "/users", 200);

    patch(cafe.token(), "/users/" + admin.userId(), Map.of("role", "WAITER"), 200);

    // El token viejo decía ADMIN: ya no sirve para nada, ni siquiera para /auth/me.
    get(admin.token(), "/auth/me", 401);
    get(admin.token(), "/users", 401);

    // Vuelve a entrar y ahora es mozo, sin acceso al equipo.
    String nuevoToken = login(admin.email(), PASSWORD);
    JsonNode me = get(nuevoToken, "/auth/me");
    assertThat(me.get("role").asText()).isEqualTo("WAITER");
    get(nuevoToken, "/users", 403);
  }

  @Test
  @DisplayName("Editar a alguien sin tocarle el rol ni el local no le corta la sesión")
  void otherEditsKeepSession() throws Exception {
    Tenant cafe = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");

    // Mismo rol y mismo local que ya tenía: no cambia nada que viaje en el token.
    patch(
        cafe.token(),
        "/users/" + mozo.userId(),
        Map.of("firstName", "Otro nombre", "role", "WAITER", "locationId", cafe.locationId()),
        200);

    get(mozo.token(), "/auth/me", 200);
  }

  @Test
  @DisplayName("Nadie se puede cambiar su propio rol (400)")
  void cannotChangeOwnRole() throws Exception {
    Tenant cafe = newBusiness();
    Staff admin = newStaff(cafe, "ADMIN");

    patch(cafe.token(), "/users/" + cafe.userId(), Map.of("role", "ADMIN"), 400);
    patch(admin.token(), "/users/" + admin.userId(), Map.of("role", "SUPERVISOR"), 400);

    // Nada cambió y las sesiones siguen vivas.
    assertThat(get(cafe.token(), "/auth/me").get("role").asText()).isEqualTo("OWNER");
    assertThat(get(admin.token(), "/auth/me").get("role").asText()).isEqualTo("ADMIN");
  }

  @Test
  @DisplayName("Desactivar al único OWNER da 409")
  void lastOwnerCannotBeDeactivated() throws Exception {
    Tenant cafe = newBusiness();

    patch(cafe.token(), "/users/" + cafe.userId(), Map.of("isActive", false), 409);

    get(cafe.token(), "/auth/me", 200);
    login(cafe.email(), PASSWORD);
  }

  @Test
  @DisplayName("Con dos dueños, a uno se le puede sacar el rol o dar de baja")
  void secondOwnerCanBeRemoved() throws Exception {
    Tenant cafe = newBusiness();
    Staff socio = newStaff(cafe, "OWNER");
    Staff otroSocio = newStaff(cafe, "OWNER");

    patch(cafe.token(), "/users/" + socio.userId(), Map.of("role", "ADMIN"), 200);
    delete(cafe.token(), "/users/" + otroSocio.userId(), 200);

    get(socio.token(), "/auth/me", 401);
    get(otroSocio.token(), "/auth/me", 401);
    get(cafe.token(), "/auth/me", 200);
  }

  @Test
  @DisplayName("Un local inventado da 404 'No existe ese local' (y no el error de email)")
  void unknownLocationIs404() throws Exception {
    Tenant cafe = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");
    String inventado = UUID.randomUUID().toString();

    JsonNode alCrear = post(cafe.token(), "/users", newUserBody(inventado), 404);
    assertThat(alCrear.get("message").asText()).isEqualTo("No existe ese local.");

    JsonNode alEditar = patch(cafe.token(), "/users/" + mozo.userId(), Map.of("locationId", inventado), 404);
    assertThat(alEditar.get("message").asText()).isEqualTo("No existe ese local.");
  }

  @Test
  @DisplayName("Un local de otro café también da 404, al crear y al editar")
  void otherBusinessLocationIs404() throws Exception {
    Tenant cafe = newBusiness();
    Tenant otroCafe = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");

    JsonNode alCrear = post(cafe.token(), "/users", newUserBody(otroCafe.locationId()), 404);
    assertThat(alCrear.get("message").asText()).isEqualTo("No existe ese local.");

    patch(cafe.token(), "/users/" + mozo.userId(), Map.of("locationId", otroCafe.locationId()), 404);

    // El mozo sigue en su local y con la sesión viva: el PATCH rechazado no cambió nada.
    JsonNode me = get(mozo.token(), "/auth/me");
    assertThat(me.get("locationId").asText()).isEqualTo(cafe.locationId());
  }

  private static Map<String, Object> newUserBody(String locationId) {
    Map<String, Object> body = new HashMap<>();
    body.put("email", "mozo-" + unique() + "@test.local");
    body.put("password", PASSWORD);
    body.put("firstName", "Empleado");
    body.put("lastName", "Prueba");
    body.put("role", "WAITER");
    body.put("locationId", locationId);
    return body;
  }
}
