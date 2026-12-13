package com.cofeapp.backend.stock;

import com.cofeapp.backend.common.exception.BadRequestException;
import com.cofeapp.backend.common.excel.XlsxWriter;
import com.cofeapp.backend.common.excel.XlsxWriter.Cell;
import com.cofeapp.backend.domain.Order;
import com.cofeapp.backend.domain.OrderItem;
import com.cofeapp.backend.domain.OrderItemOption;
import com.cofeapp.backend.domain.ProductRecipeItem;
import com.cofeapp.backend.domain.enums.OrderStatus;
import com.cofeapp.backend.option.OrderItemOptionRepository;
import com.cofeapp.backend.order.OrderItemRepository;
import com.cofeapp.backend.order.OrderRepository;
import com.cofeapp.backend.report.ReportService;
import com.cofeapp.backend.stock.ForecastCalculator.Params;
import com.cofeapp.backend.stock.ForecastCalculator.Result;
import com.cofeapp.backend.stock.dto.ForecastRow;
import com.cofeapp.backend.stock.dto.IngredientStockLevelResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Pronóstico de reposición de todos los insumos de un local. Arma el
 * consumo por insumo y por día a partir de los pedidos entregados de la
 * ventana y se lo pasa a {@link ForecastCalculator}, que es donde está el
 * algoritmo.
 *
 * <p>Consumo de un pedido = por cada ítem, la receta ACTUAL del producto
 * (cantidad por unidad x unidades) más los insumos de las opciones elegidas
 * (la copia guardada al vender, igual que al descontar el stock). Se cuenta
 * en el día en que la venta quedó cerrada ({@code closedAt}), en la zona
 * {@link ReportService#DEFAULT_ZONE}, con el mismo criterio de "venta
 * cerrada" del dashboard.
 *
 * <p>"Hoy" sale del {@link Clock} del sistema cuando existe uno (así se
 * puede fijar la fecha en tests) y del reloj normal si no.
 */
@Service
public class ForecastService {

  private static final int MAX_WINDOW_DAYS = 90;
  private static final int MAX_LEAD_DAYS = 30;
  private static final int MAX_COVER_DAYS = 60;

  private final OrderRepository orderRepository;
  private final OrderItemRepository orderItemRepository;
  private final OrderItemOptionRepository orderItemOptionRepository;
  private final ProductRecipeItemRepository productRecipeItemRepository;
  private final StockService stockService;
  private final Clock clock;

  public ForecastService(
      OrderRepository orderRepository,
      OrderItemRepository orderItemRepository,
      OrderItemOptionRepository orderItemOptionRepository,
      ProductRecipeItemRepository productRecipeItemRepository,
      StockService stockService,
      ObjectProvider<Clock> clock) {
    this.orderRepository = orderRepository;
    this.orderItemRepository = orderItemRepository;
    this.orderItemOptionRepository = orderItemOptionRepository;
    this.productRecipeItemRepository = productRecipeItemRepository;
    this.stockService = stockService;
    this.clock = clock.getIfAvailable(Clock::systemUTC);
  }

  /** Ordenado por los días que alcanza (el más urgente primero); los "sin consumo" al final. */
  public List<ForecastRow> forecast(String locationId, int windowDays, int leadDays, int coverDays) {
    if (windowDays < 7 || windowDays > MAX_WINDOW_DAYS) {
      throw new BadRequestException("\"windowDays\" tiene que estar entre 7 y " + MAX_WINDOW_DAYS + ".");
    }
    if (leadDays < 0 || leadDays > MAX_LEAD_DAYS) {
      throw new BadRequestException("\"leadDays\" tiene que estar entre 0 y " + MAX_LEAD_DAYS + ".");
    }
    if (coverDays < 0 || coverDays > MAX_COVER_DAYS) {
      throw new BadRequestException("\"coverDays\" tiene que estar entre 0 y " + MAX_COVER_DAYS + ".");
    }
    Params params = new Params(windowDays, leadDays, coverDays);

    // También valida que el local exista.
    List<IngredientStockLevelResponse> levels = stockService.ingredientLevels(locationId);

    LocalDate today = LocalDate.now(clock.withZone(ReportService.DEFAULT_ZONE));
    Map<String, Map<LocalDate, BigDecimal>> consumption = consumptionByIngredient(locationId, today, windowDays);

    return levels.stream()
        .map(
            level -> {
              Result result =
                  ForecastCalculator.calculate(
                      consumption.getOrDefault(level.ingredientId(), Map.of()), level.currentStock(), today, params);
              return new ForecastRow(
                  level.ingredientId(),
                  level.ingredientName(),
                  level.unit(),
                  level.currentStock(),
                  result.dailyAverage(),
                  result.daysLeft(),
                  result.toBuy());
            })
        .sorted(
            Comparator.comparing(ForecastRow::daysLeft, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ForecastRow::ingredientName))
        .toList();
  }

  /** El Excel de la lista de compras: el pronóstico, en el mismo orden de urgencia. */
  public record ExcelForecast(byte[] content, String fileName) {}

  public ExcelForecast excel(String locationId, int windowDays, int leadDays, int coverDays) {
    List<ForecastRow> rows = forecast(locationId, windowDays, leadDays, coverDays);
    XlsxWriter book = new XlsxWriter();
    XlsxWriter.Sheet sheet = book.sheet("Lista de compras").widths(32, 10, 14, 24, 18, 14);
    sheet.header("Insumo", "Unidad", "Stock actual", "Consumo diario promedio", "Días que alcanza", "Comprar");
    for (ForecastRow row : rows) {
      sheet.row(
          Cell.text(row.ingredientName()),
          Cell.text(row.unit()),
          Cell.decimal(row.currentStock()),
          Cell.decimal(row.dailyAverage()),
          row.daysLeft() == null ? Cell.text("Sin consumo") : Cell.integer(row.daysLeft()),
          Cell.decimal(row.toBuy()));
    }
    String fileName = "lista-de-compras-" + LocalDate.now(clock.withZone(ReportService.DEFAULT_ZONE)) + ".xlsx";
    return new ExcelForecast(book.toBytes(), fileName);
  }

  /** Insumo -> día -> cantidad consumida, de los pedidos entregados de la ventana (sin contar hoy). */
  private Map<String, Map<LocalDate, BigDecimal>> consumptionByIngredient(String locationId, LocalDate today, int windowDays) {
    Instant from = today.minusDays(windowDays).atStartOfDay(ReportService.DEFAULT_ZONE).toInstant();
    Instant to = today.atStartOfDay(ReportService.DEFAULT_ZONE).toInstant();
    List<Order> orders =
        orderRepository.findAllByLocationIdAndStatusAndClosedAtBetween(locationId, OrderStatus.DELIVERED, from, to);
    Map<String, Map<LocalDate, BigDecimal>> result = new HashMap<>();
    if (orders.isEmpty()) return result;

    Map<String, LocalDate> dayByOrder =
        orders.stream()
            .collect(Collectors.toMap(Order::getId, o -> o.getClosedAt().atZone(ReportService.DEFAULT_ZONE).toLocalDate()));
    List<OrderItem> items = orderItemRepository.findAllByOrderIdIn(dayByOrder.keySet());
    if (items.isEmpty()) return result;

    Map<String, List<ProductRecipeItem>> recipeByProduct =
        productRecipeItemRepository
            .findAllByProductIdIn(items.stream().map(OrderItem::getProductId).distinct().toList())
            .stream()
            .collect(Collectors.groupingBy(ProductRecipeItem::getProductId));
    Map<String, List<OrderItemOption>> optionsByItem =
        orderItemOptionRepository
            .findAllByOrderItemIdInOrderByPositionAsc(items.stream().map(OrderItem::getId).toList())
            .stream()
            .collect(Collectors.groupingBy(OrderItemOption::getOrderItemId));

    for (OrderItem item : items) {
      LocalDate day = dayByOrder.get(item.getOrderId());
      BigDecimal units = BigDecimal.valueOf(item.getQuantity());
      for (ProductRecipeItem recipe : recipeByProduct.getOrDefault(item.getProductId(), List.of())) {
        add(result, recipe.getIngredientId(), day, recipe.getQuantityPerUnit().multiply(units));
      }
      for (OrderItemOption option : optionsByItem.getOrDefault(item.getId(), List.of())) {
        if (option.getIngredientId() != null && option.getIngredientQuantity() != null) {
          add(result, option.getIngredientId(), day, option.getIngredientQuantity().multiply(units));
        }
      }
    }
    return result;
  }

  private static void add(Map<String, Map<LocalDate, BigDecimal>> result, String ingredientId, LocalDate day, BigDecimal quantity) {
    result.computeIfAbsent(ingredientId, k -> new HashMap<>()).merge(day, quantity, BigDecimal::add);
  }
}
