package com.cofeapp.backend.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * JWT_SECRET es obligatorio: sin él, o con menos de 32 caracteres, la
 * aplicación no arranca y el error dice por qué. Levanta solo
 * {@link JwtProperties} (sin base ni seguridad), así que corre rápido.
 */
class JwtPropertiesTest {

  @Configuration
  @EnableConfigurationProperties(JwtProperties.class)
  static class Config {}

  private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

  @Test
  void sinSecretoNoArranca() {
    runner.run(
        context -> {
          assertThat(context).hasFailed();
          assertThat(rootCauseMessages(context.getStartupFailure())).contains(JwtProperties.SECRET_MESSAGE);
        });
  }

  @Test
  void conSecretoCortoNoArranca() {
    runner
        .withPropertyValues("app.jwt.secret=menos-de-32-caracteres")
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(rootCauseMessages(context.getStartupFailure())).contains(JwtProperties.SECRET_MESSAGE);
            });
  }

  @Test
  void conSecretoValidoArranca() {
    String secret = "un-secreto-valido-de-cuarenta-caracteres";
    runner
        .withPropertyValues("app.jwt.secret=" + secret)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.getBean(JwtProperties.class).getSecret()).isEqualTo(secret);
            });
  }

  /** Junta los mensajes de toda la cadena de causas (el de validación queda adentro). */
  private static String rootCauseMessages(Throwable failure) {
    StringBuilder messages = new StringBuilder();
    for (Throwable t = failure; t != null; t = t.getCause()) {
      messages.append(t.getMessage()).append('\n');
    }
    return messages.toString();
  }
}
