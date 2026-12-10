import { describe, expect, it } from 'vitest';
import { urgencyOf } from './shopping-list.component';

describe('urgencyOf', () => {
  it('rojo si no alcanza hasta que llegue el pedido', () => {
    expect(urgencyOf(1, 2)).toBe('critical');
    expect(urgencyOf(0, 2)).toBe('critical');
  });

  it('ámbar si llega con menos de 3 días de margen', () => {
    expect(urgencyOf(2, 2)).toBe('soon');
    expect(urgencyOf(4, 2)).toBe('soon');
  });

  it('verde si alcanza de sobra', () => {
    expect(urgencyOf(5, 2)).toBe('ok');
    expect(urgencyOf(60, 2)).toBe('ok');
  });

  it('sin consumo no tiene urgencia', () => {
    expect(urgencyOf(null, 2)).toBe('none');
  });

  it('con entrega inmediata (0 días) lo que alcanza 0 días no es rojo pero sí ámbar', () => {
    expect(urgencyOf(0, 0)).toBe('soon');
  });
});
