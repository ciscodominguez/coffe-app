package com.cofeapp.backend.stock;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

/**
 * Pronóstico de reposición de UN insumo. Clase pura: sin Spring ni base de
 * datos, recibe todo por parámetro para poder probarla con números a mano.
 *
 * <p>El algoritmo, en cuatro pasos:
 *
 * <ol>
 *   <li><b>Ventana:</b> los {@code windowDays} días anteriores a hoy (hoy no
 *       cuenta, el día todavía no terminó).
 *   <li><b>Promedio por día de la semana:</b> lo consumido todos los lunes
 *       de la ventana dividido la cantidad de lunes, y así con cada día. Un
 *       sábado fuerte no se diluye en el promedio de la semana.
 *   <li><b>Días que alcanza:</b> se simula día por día desde mañana,
 *       restando el promedio de cada día, hasta que el stock llega a 0.
 *       Tope de {@value #MAX_DAYS}; sin consumo no hay forma de saberlo
 *       ({@code null}).
 *   <li><b>Cuánto comprar:</b> lo que se espera consumir en {@code leadDays}
 *       (hasta que llega el pedido) + {@code coverDays} (cuánto se quiere
 *       cubrir) menos el stock actual. Nunca menos de 0, redondeado para
 *       arriba a 2 decimales.
 * </ol>
 */
public final class ForecastCalculator {

  public static final int MAX_DAYS = 60;
  private static final int SCALE = 2;

  private ForecastCalculator() {}

  /** Parámetros del pronóstico. */
  public record Params(int windowDays, int leadDays, int coverDays) {
    public Params {
      if (windowDays < 7) throw new IllegalArgumentException("windowDays tiene que ser al menos 7.");
      if (leadDays < 0 || coverDays < 0) throw new IllegalArgumentException("leadDays y coverDays no pueden ser negativos.");
    }
  }

  /**
   * @param dailyAverage consumo promedio por día en la ventana (todos los días por igual)
   * @param daysLeft días que alcanza el stock actual, o {@code null} si no hay consumo ("sin consumo")
   * @param toBuy cantidad a comprar (≥ 0)
   */
  public record Result(BigDecimal dailyAverage, Integer daysLeft, BigDecimal toBuy) {}

  /**
   * @param consumptionByDay lo consumido en cada fecha (las fechas fuera de la ventana se ignoran)
   * @param currentStock stock actual; puede ser negativo (el sistema lo permite a propósito)
   * @param today fecha de hoy
   */
  public static Result calculate(
      Map<LocalDate, BigDecimal> consumptionByDay, BigDecimal currentStock, LocalDate today, Params params) {
    LocalDate windowStart = today.minusDays(params.windowDays());

    Map<DayOfWeek, BigDecimal> totalByWeekday = new EnumMap<>(DayOfWeek.class);
    Map<DayOfWeek, Integer> daysByWeekday = new EnumMap<>(DayOfWeek.class);
    BigDecimal windowTotal = BigDecimal.ZERO;
    for (LocalDate day = windowStart; day.isBefore(today); day = day.plusDays(1)) {
      daysByWeekday.merge(day.getDayOfWeek(), 1, Integer::sum);
      BigDecimal consumed = consumptionByDay.getOrDefault(day, BigDecimal.ZERO);
      totalByWeekday.merge(day.getDayOfWeek(), consumed, BigDecimal::add);
      windowTotal = windowTotal.add(consumed);
    }

    BigDecimal dailyAverage = windowTotal.divide(BigDecimal.valueOf(params.windowDays()), SCALE, RoundingMode.HALF_UP);
    if (windowTotal.signum() <= 0) {
      return new Result(dailyAverage, null, BigDecimal.ZERO.setScale(SCALE));
    }

    Map<DayOfWeek, BigDecimal> averageByWeekday = new EnumMap<>(DayOfWeek.class);
    totalByWeekday.forEach(
        (weekday, total) -> averageByWeekday.put(weekday, total.divide(BigDecimal.valueOf(daysByWeekday.get(weekday)), 10, RoundingMode.HALF_UP)));

    return new Result(
        dailyAverage,
        daysLeft(averageByWeekday, currentStock, today),
        toBuy(averageByWeekday, currentStock, today, params.leadDays() + params.coverDays()));
  }

  private static BigDecimal averageFor(Map<DayOfWeek, BigDecimal> averageByWeekday, LocalDate day) {
    return averageByWeekday.getOrDefault(day.getDayOfWeek(), BigDecimal.ZERO);
  }

  private static int daysLeft(Map<DayOfWeek, BigDecimal> averageByWeekday, BigDecimal currentStock, LocalDate today) {
    if (currentStock.signum() <= 0) return 0;
    BigDecimal remaining = currentStock;
    for (int i = 1; i <= MAX_DAYS; i++) {
      remaining = remaining.subtract(averageFor(averageByWeekday, today.plusDays(i)));
      if (remaining.signum() < 0) return i - 1; // ese día ya no alcanzaba entero
      if (remaining.signum() == 0) return i; // justo se termina ese día
    }
    return MAX_DAYS;
  }

  private static BigDecimal toBuy(
      Map<DayOfWeek, BigDecimal> averageByWeekday, BigDecimal currentStock, LocalDate today, int days) {
    BigDecimal expected = BigDecimal.ZERO;
    for (int i = 1; i <= days; i++) expected = expected.add(averageFor(averageByWeekday, today.plusDays(i)));
    BigDecimal needed = expected.subtract(currentStock);
    return needed.signum() <= 0 ? BigDecimal.ZERO.setScale(SCALE) : needed.setScale(SCALE, RoundingMode.CEILING);
  }
}
