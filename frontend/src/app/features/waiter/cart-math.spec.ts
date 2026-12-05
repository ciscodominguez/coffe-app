import {
  CartLine,
  CartProduct,
  addLine,
  cartItemCount,
  cartTotal,
  decrementLine,
  incrementLine,
  lastLineOf,
  lineKey,
  lineSubtotal,
  quantitiesByProduct,
  removeLine,
  unitPriceWithOptions,
} from './cart-math';

const latte: CartProduct = { id: 'latte', name: 'Latte', price: 1800 };
const medialuna: CartProduct = { id: 'medialuna', name: 'Medialuna', price: 600 };

const sinOpciones = (product: CartProduct) => ({ optionIds: [], labels: [], unitPrice: product.price });
const latteGrandeConAlmendra = { optionIds: ['grande', 'almendra'], labels: ['Grande', 'Almendra'], unitPrice: 2400 };

describe('cart-math', () => {
  describe('lineKey', () => {
    it('da la misma clave para las mismas opciones elegidas en otro orden', () => {
      expect(lineKey('latte', ['grande', 'almendra'])).toBe(lineKey('latte', ['almendra', 'grande']));
    });

    it('da claves distintas para el mismo producto con otras opciones', () => {
      expect(lineKey('latte', ['grande'])).not.toBe(lineKey('latte', ['chico']));
      expect(lineKey('latte', [])).not.toBe(lineKey('latte', ['chico']));
    });

    it('no reordena el array que recibe', () => {
      const optionIds = ['grande', 'almendra'];
      lineKey('latte', optionIds);
      expect(optionIds).toEqual(['grande', 'almendra']);
    });
  });

  describe('unitPriceWithOptions', () => {
    const groups = [
      { options: [{ id: 'chico', priceDelta: 0 }, { id: 'grande', priceDelta: 400 }] },
      { options: [{ id: 'entera', priceDelta: 0 }, { id: 'almendra', priceDelta: 200 }] },
    ];

    it('suma al precio base el extra de cada opción elegida', () => {
      expect(unitPriceWithOptions(1800, groups, new Set(['grande', 'almendra']))).toBe(2400);
    });

    it('sin opciones elegidas devuelve el precio base', () => {
      expect(unitPriceWithOptions(1800, groups, new Set())).toBe(1800);
    });

    it('ignora ids que no son de los grupos del producto', () => {
      expect(unitPriceWithOptions(1800, groups, new Set(['grande', 'otra-cosa']))).toBe(2200);
    });
  });

  describe('subtotales y totales', () => {
    const cart = addLine(addLine(addLine([], latte, latteGrandeConAlmendra), latte, latteGrandeConAlmendra), medialuna, sinOpciones(medialuna));

    it('el subtotal de una línea es el precio con opciones por la cantidad', () => {
      expect(lineSubtotal(cart[0])).toBe(4800);
    });

    it('el total suma los subtotales de todas las líneas', () => {
      expect(cartTotal(cart)).toBe(5400);
    });

    it('la cantidad cuenta unidades, no líneas', () => {
      expect(cart.length).toBe(2);
      expect(cartItemCount(cart)).toBe(3);
    });

    it('un carrito vacío da total 0 y 0 unidades', () => {
      expect(cartTotal([])).toBe(0);
      expect(cartItemCount([])).toBe(0);
    });

    it('agrupa las unidades por producto, sumando todas sus variantes', () => {
      const conLatteSimple = addLine(cart, latte, sinOpciones(latte));
      expect(quantitiesByProduct(conLatteSimple)).toEqual({ latte: 3, medialuna: 1 });
    });
  });

  describe('addLine', () => {
    it('crea una línea nueva con cantidad 1 y el precio con opciones', () => {
      const cart = addLine([], latte, latteGrandeConAlmendra);
      expect(cart).toHaveLength(1);
      expect(cart[0]).toMatchObject({
        productId: 'latte',
        productName: 'Latte',
        optionLabels: ['Grande', 'Almendra'],
        unitPrice: 2400,
        quantity: 1,
        notes: '',
      });
    });

    it('si ya está el mismo producto con las mismas opciones, le suma 1 a esa línea', () => {
      const cart = addLine(addLine([], latte, latteGrandeConAlmendra), latte, {
        ...latteGrandeConAlmendra,
        optionIds: ['almendra', 'grande'],
      });
      expect(cart).toHaveLength(1);
      expect(cart[0].quantity).toBe(2);
    });

    it('el mismo producto con otras opciones va en otra línea', () => {
      const cart = addLine(addLine([], latte, latteGrandeConAlmendra), latte, sinOpciones(latte));
      expect(cart).toHaveLength(2);
    });

    it('no modifica el carrito que recibe', () => {
      const before: CartLine[] = addLine([], latte, sinOpciones(latte));
      addLine(before, latte, sinOpciones(latte));
      expect(before[0].quantity).toBe(1);
    });
  });

  describe('sumar, restar y quitar', () => {
    const cart = addLine(addLine([], latte, sinOpciones(latte)), medialuna, sinOpciones(medialuna));
    const latteKey = cart[0].key;

    it('incrementLine suma 1 solo a esa línea', () => {
      const updated = incrementLine(cart, latteKey);
      expect(updated.map((line) => line.quantity)).toEqual([2, 1]);
    });

    it('decrementLine resta 1 y saca la línea cuando llega a 0', () => {
      const dos = incrementLine(cart, latteKey);
      expect(decrementLine(dos, latteKey)[0].quantity).toBe(1);
      expect(decrementLine(cart, latteKey).map((line) => line.productId)).toEqual(['medialuna']);
    });

    it('removeLine saca la línea entera, con cualquier cantidad', () => {
      const tres = incrementLine(incrementLine(cart, latteKey), latteKey);
      expect(removeLine(tres, latteKey).map((line) => line.productId)).toEqual(['medialuna']);
    });

    it('lastLineOf devuelve la última variante que se sumó de ese producto', () => {
      const conDosLattes = addLine(cart, latte, latteGrandeConAlmendra);
      expect(lastLineOf(conDosLattes, 'latte')?.unitPrice).toBe(2400);
      expect(lastLineOf(conDosLattes, 'tostado')).toBeUndefined();
    });
  });
});
