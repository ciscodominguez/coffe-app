package com.cofeapp.backend.stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cofeapp.backend.stock.ForecastCalculator.Params;
import com.cofeapp.backend.stock.ForecastCalculator.Result;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Pronóstico de reposición con números hechos a mano (sin Spring ni base). */
@DisplayName("Pronóstico de reposición")
class ForecastCalculatorTest {

  /** Un lunes: los 28 días de la ventana son 4 semanas completas (4 de cada día). */
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

  private static final Params PARAMS = new Params(28, 2, 7);

  /** {@code perDay} todos los días de la ventana, salvo los sábados que consumen {@code saturday}. */
  private static Map<LocalDate, BigDecimal> consumption(int perDay, int saturday) {
    Map<LocalDate, BigDecimal> byDay = new HashMap<>();
    for (int i = 1; i <= 28; i++) {
      LocalDate day = TODAY.minusDays(i);
      byDay.put(day, BigDecimal.valueOf(day.getDayOfWeek() == DayOfWeek.SATURDAY ? saturday : perDay));
    }
    return byDay;
  }

  private static Result calculate(Map<LocalDate, BigDecimal> byDay, String stock) {
    return ForecastCalculator.calculate(byDay, new BigDecimal(stock), TODAY, PARAMS);
  }

  @Test
  @DisplayName("Consumo parejo: 10 por día con stock 35 alcanza 3 días y hay que comprar 55")
  void evenConsumption() {
    Result result = calculate(consumption(10, 10), "35");
    assertThat(result.dailyAverage()).isEqualByComparingTo("10.00");
    assertThat(result.daysLeft()).isEqualTo(3); // 35 -> 25 -> 15 -> 5, y el cuarto día ya no alcanza
    assertThat(result.toBuy()).isEqualByComparingTo("55.00"); // (2 + 7) días x 10 - 35
  }

  @Test
  @DisplayName("Sábados con el doble: el sábado pesa más que el promedio de la semana")
  void doubleOnSaturdays() {
    Result result = calculate(consumption(10, 20), "55");
    assertThat(result.dailyAverage()).isEqualByComparingTo("11.43"); // 320 / 28
    assertThat(result.daysLeft()).isEqualTo(4); // mar, mié, jue, vie = 40; el sábado piden 20 y quedan 15
    assertThat(result.toBuy()).isEqualByComparingTo("45.00"); // 4x10 + 20 + 4x10 = 100, menos 55
  }

  @Test
  @DisplayName("Insumo sin ventas: no se sabe cuántos días alcanza y no hay nada que comprar")
  void noConsumption() {
    Result result = calculate(Map.of(), "5");
    assertThat(result.dailyAverage()).isEqualByComparingTo("0");
    assertThat(result.daysLeft()).isNull();
    assertThat(result.toBuy()).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("Stock negativo (el sistema lo permite): alcanza 0 días y se compra lo previsto más lo que falta")
  void negativeStock() {
    Result result = calculate(consumption(10, 10), "-5");
    assertThat(result.daysLeft()).isZero();
    assertThat(result.toBuy()).isEqualByComparingTo("95.00"); // 90 + 5
  }

  @Test
  @DisplayName("Stock que ya alcanza: no hay que comprar nada")
  void enoughStock() {
    Result result = calculate(consumption(10, 10), "200");
    assertThat(result.daysLeft()).isEqualTo(20);
    assertThat(result.toBuy()).isEqualByComparingTo("0.00");
  }

  @Test
  @DisplayName("Tope de 60 días")
  void capAtSixtyDays() {
    assertThat(calculate(consumption(10, 10), "10000").daysLeft()).isEqualTo(60);
  }

  @Test
  @DisplayName("Lo comprado se redondea para arriba a 2 decimales y un stock en 0 no alcanza ningún día")
  void roundsUpAndZeroStock() {
    Map<LocalDate, BigDecimal> oneMonday = Map.of(LocalDate.of(2026, 11, 30), BigDecimal.ONE); // 1 unidad un lunes
    Result empty = calculate(oneMonday, "0");
    assertThat(empty.daysLeft()).isZero();
    assertThat(empty.toBuy()).isEqualByComparingTo("0.25"); // el lunes próximo se espera 1 / 4 lunes
    assertThat(calculate(oneMonday, "0.25").daysLeft()).isEqualTo(7); // se termina justo el lunes
  }

  @Test
  @DisplayName("Lo que está fuera de la ventana (o es de hoy) no cuenta")
  void ignoresDaysOutsideWindow() {
    Map<LocalDate, BigDecimal> byDay = consumption(10, 10);
    byDay.put(TODAY.minusDays(40), BigDecimal.valueOf(999));
    byDay.put(TODAY, BigDecimal.valueOf(999));
    Result result = calculate(byDay, "35");
    assertThat(result.dailyAverage()).isEqualByComparingTo("10.00");
    assertThat(result.toBuy()).isEqualByComparingTo("55.00");
  }

  @Test
  @DisplayName("Parámetros inválidos dan error")
  void invalidParams() {
    assertThatThrownBy(() -> new Params(3, 2, 7)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Params(28, -1, 7)).isInstanceOf(IllegalArgumentException.class);
  }
}
