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
 * dueño), local válido al crear o editar usuarios y DNI único por café.
 */
@DisplayName("Usuarios: roles, sesiones, local y DNI")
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

    JsonNode alCrear = post(cafe.token(), "/users", newUserBody(inventado, randomDni()), 404);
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

    JsonNode alCrear = post(cafe.token(), "/users", newUserBody(otroCafe.locationId(), randomDni()), 404);
    assertThat(alCrear.get("message").asText()).isEqualTo("No existe ese local.");

    patch(cafe.token(), "/users/" + mozo.userId(), Map.of("locationId", otroCafe.locationId()), 404);

    // El mozo sigue en su local y con la sesión viva: el PATCH rechazado no cambió nada.
    JsonNode me = get(mozo.token(), "/auth/me");
    assertThat(me.get("locationId").asText()).isEqualTo(cafe.locationId());
  }

  @Test
  @DisplayName("DNI con letras, con puntos o sin DNI da 400")
  void invalidDniIs400() throws Exception {
    Tenant cafe = newBusiness();
    Staff mozo = newStaff(cafe, "WAITER");

    JsonNode conLetras = post(cafe.token(), "/users", newUserBody(cafe.locationId(), "12A45678"), 400);
    assertThat(conLetras.toString()).contains("El DNI tiene que tener 7 u 8 números, sin puntos.");
    post(cafe.token(), "/users", newUserBody(cafe.locationId(), "12.345.678"), 400);
    post(cafe.token(), "/users", newUserBody(cafe.locationId(), "123456"), 400);
    post(cafe.token(), "/users", newUserBody(cafe.locationId(), null), 400);

    patch(cafe.token(), "/users/" + mozo.userId(), Map.of("dni", "abc"), 400);
  }

  @Test
  @DisplayName("DNI repetido en el mismo café da 409, al crear y al editar")
  void duplicateDniInSameBusinessIs409() throws Exception {
    Tenant cafe = newBusiness();
    String dni = randomDni();
    post(cafe.token(), "/users", newUserBody(cafe.locationId(), dni), 201);
    Staff otro = newStaff(cafe, "KITCHEN");

    JsonNode alCrear = post(cafe.token(), "/users", newUserBody(cafe.locationId(), dni), 409);
    assertThat(alCrear.get("message").asText()).isEqualTo("Ya hay un usuario con ese DNI.");

    JsonNode alEditar = patch(cafe.token(), "/users/" + otro.userId(), Map.of("dni", dni), 409);
    assertThat(alEditar.get("message").asText()).isEqualTo("Ya hay un usuario con ese DNI.");
  }

  @Test
  @DisplayName("El mismo DNI en otro café se acepta; y editar con tu propio DNI no choca")
  void sameDniInOtherBusinessIsAccepted() throws Exception {
    Tenant cafe = newBusiness();
    Tenant otroCafe = newBusiness();
    String dni = randomDni();

    JsonNode creado = post(cafe.token(), "/users", newUserBody(cafe.locationId(), dni), 201);
    assertThat(creado.get("dni").asText()).isEqualTo(dni);
    post(otroCafe.token(), "/users", newUserBody(otroCafe.locationId(), dni), 201);

    // Volver a mandar el mismo DNI que ya tiene no es un "repetido".
    patch(cafe.token(), "/users/" + creado.get("id").asText(), Map.of("dni", dni), 200);
  }

  @Test
  @DisplayName("El dueño (que se registró sin DNI) lo carga desde Equipo")
  void ownerCompletesOwnDni() throws Exception {
    Tenant cafe = newBusiness();
    String dni = "1234567";

    JsonNode yo = patch(cafe.token(), "/users/" + cafe.userId(), Map.of("dni", dni), 200);
    assertThat(yo.get("dni").asText()).isEqualTo(dni);
    // Cargar el DNI no cambia nada del token: la sesión sigue.
    get(cafe.token(), "/auth/me", 200);
  }

  private static Map<String, Object> newUserBody(String locationId, String dni) {
    Map<String, Object> body = new HashMap<>();
    body.put("email", "mozo-" + unique() + "@test.local");
    body.put("password", PASSWORD);
    body.put("firstName", "Empleado");
    body.put("lastName", "Prueba");
    body.put("role", "WAITER");
    body.put("locationId", locationId);
    if (dni != null) body.put("dni", dni);
    return body;
  }
}
