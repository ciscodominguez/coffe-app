/**
 * Cuentas del carrito de Meseras como funciones puras: reciben las líneas y
 * devuelven un resultado nuevo, sin tocar signals ni el componente. Así se
 * pueden testear solas (cart-math.spec.ts) y el componente queda como
 * pegamento entre la pantalla y estas funciones.
 *
 * El backend recalcula precios y totales igual: esto es solo lo que ve la
 * mesera mientras arma el pedido.
 */

/**
 * Línea del carrito en construcción — todavía no es un pedido, así que
 * guarda precio/nombre para mostrarlos. Un mismo producto con opciones
 * distintas (un latte chico y uno grande) son dos líneas: `key` = producto
 * + opciones elegidas.
 */
export interface CartLine {
  key: string;
  productId: string;
  productName: string;
  /** V11 — opciones elegidas (ids para el backend, nombres para mostrar). */
  optionIds: string[];
  optionLabels: string[];
  /** Precio del producto + extras de las opciones (el backend lo recalcula igual). */
  unitPrice: number;
  quantity: number;
  notes: string;
  showNotes: boolean;
}

/** Lo mínimo de un producto que hace falta para sumarlo al carrito. */
export interface CartProduct {
  id: string;
  name: string;
  price: number;
}

/** Lo que se eligió en la ventana de opciones (misma forma que `PickedOptions` de option-picker). */
export interface PickedLine {
  optionIds: string[];
  labels: string[];
  unitPrice: number;
}

/** Grupos de opciones tal como los usa el precio: solo importa el id y lo que suma cada opción. */
export interface PricedOptionGroup {
  options: ReadonlyArray<{ id: string; priceDelta: number }>;
}

/** Misma clave para las mismas opciones, sin importar en qué orden se eligieron. */
export function lineKey(productId: string, optionIds: readonly string[]): string {
  return `${productId}|${[...optionIds].sort().join(',')}`;
}

/** Precio del producto más el extra de cada opción elegida. */
export function unitPriceWithOptions(
  basePrice: number,
  groups: readonly PricedOptionGroup[],
  chosen: ReadonlySet<string>,
): number {
  let extra = 0;
  for (const group of groups) {
    for (const option of group.options) if (chosen.has(option.id)) extra += option.priceDelta;
  }
  return basePrice + extra;
}

export function lineSubtotal(line: Pick<CartLine, 'unitPrice' | 'quantity'>): number {
  return line.unitPrice * line.quantity;
}

export function cartTotal(lines: readonly CartLine[]): number {
  return lines.reduce((sum, line) => sum + lineSubtotal(line), 0);
}

/** Cantidad de unidades (no de líneas): 2 lattes + 1 medialuna = 3. */
export function cartItemCount(lines: readonly CartLine[]): number {
  return lines.reduce((sum, line) => sum + line.quantity, 0);
}

/** Unidades por producto, sumando todas sus variantes (latte chico + latte grande). */
export function quantitiesByProduct(lines: readonly CartLine[]): Record<string, number> {
  const map: Record<string, number> = {};
  for (const line of lines) map[line.productId] = (map[line.productId] ?? 0) + line.quantity;
  return map;
}

/** Suma una unidad: si ya hay una línea con el mismo producto y opciones, le suma 1; si no, crea una nueva al final. */
export function addLine(lines: readonly CartLine[], product: CartProduct, picked: PickedLine): CartLine[] {
  const key = lineKey(product.id, picked.optionIds);
  const index = lines.findIndex((line) => line.key === key);
  if (index !== -1) {
    return lines.map((line, i) => (i === index ? { ...line, quantity: line.quantity + 1 } : line));
  }
  return [
    ...lines,
    {
      key,
      productId: product.id,
      productName: product.name,
      optionIds: picked.optionIds,
      optionLabels: picked.labels,
      unitPrice: picked.unitPrice,
      quantity: 1,
      notes: '',
      showNotes: false,
    },
  ];
}

export function incrementLine(lines: readonly CartLine[], key: string): CartLine[] {
  return lines.map((line) => (line.key === key ? { ...line, quantity: line.quantity + 1 } : line));
}

/** Resta una unidad; la línea que llega a 0 sale del carrito. */
export function decrementLine(lines: readonly CartLine[], key: string): CartLine[] {
  return lines
    .map((line) => (line.key === key ? { ...line, quantity: line.quantity - 1 } : line))
    .filter((line) => line.quantity > 0);
}

export function removeLine(lines: readonly CartLine[], key: string): CartLine[] {
  return lines.filter((line) => line.key !== key);
}

/** La última línea que se sumó de ese producto — el "−" de la tarjeta resta de esa. */
export function lastLineOf(lines: readonly CartLine[], productId: string): CartLine | undefined {
  return [...lines].reverse().find((line) => line.productId === productId);
}
