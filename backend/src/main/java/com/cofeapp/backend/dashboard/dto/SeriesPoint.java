package com.cofeapp.backend.dashboard.dto;

import java.math.BigDecimal;

/**
 * Un punto de la serie de ventas: {@code label} es la fecha ({@code 2026-09-19})
 * si se agrupa por día, o la hora ({@code 00}…{@code 23}) si se agrupa por hora.
 */
public record SeriesPoint(String label, BigDecimal salesTotal, long orderCount) {}
