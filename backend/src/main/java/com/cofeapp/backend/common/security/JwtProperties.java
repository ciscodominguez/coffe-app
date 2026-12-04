package com.cofeapp.backend.common.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración del JWT de sesión: {@code JWT_SECRET} y
 * {@code JWT_EXPIRES_IN}.
 *
 * <p>{@code secret} es obligatorio y no tiene valor por defecto (ver
 * {@code application.yml}): con {@link Validated}, si falta o tiene menos de
 * 32 caracteres el backend se niega a arrancar con un mensaje claro, en vez
 * de levantar con un secreto conocido con el que cualquiera podría firmar
 * tokens.
 *
 * <p>{@code expiration} se bindea directo a un {@link Duration} — Spring
 * Boot entiende el formato simple ("8h", "60m", "30s"), así que
 * {@code JWT_EXPIRES_IN=8h} en el archivo {@code .env} funciona tal cual.
 */
@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

  static final String SECRET_MESSAGE = "JWT_SECRET tiene que tener al menos 32 caracteres";

  @NotBlank(message = SECRET_MESSAGE)
  @Size(min = 32, message = SECRET_MESSAGE)
  private String secret;

  private Duration expiration = Duration.ofHours(8);
}
