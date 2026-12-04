package com.cofeapp.backend.stock.dto;

import java.util.List;

/**
 * Dónde se usa un insumo: productos activos con receta que lo incluyen y
 * opciones que lo gastan (ej. "Almendra (Tipo de leche)"). Lo consulta la
 * pantalla de Insumos antes de desactivarlo.
 */
public record IngredientUsageResponse(List<UsedBy> products, List<UsedBy> options) {

  public record UsedBy(String id, String name) {}

  public boolean inUse() {
    return !products.isEmpty() || !options.isEmpty();
  }
}
