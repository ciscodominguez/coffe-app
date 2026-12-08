package com.cofeapp.backend.stock.dto;

import java.math.BigDecimal;

/**
 * Una fila del pronóstico de reposición: un insumo, cuánto hay, cuánto se
 * consume por día en promedio, cuántos días alcanza ({@code null} = "sin
 * consumo") y cuánto comprar. Ver {@code ForecastCalculator}.
 */
public record ForecastRow(
    String ingredientId,
    String ingredientName,
    String unit,
    BigDecimal currentStock,
    BigDecimal dailyAverage,
    Integer daysLeft,
    BigDecimal toBuy) {}
