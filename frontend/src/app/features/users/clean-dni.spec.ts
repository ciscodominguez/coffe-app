import { describe, expect, it } from 'vitest';
import { cleanDni } from './user-list.component';

describe('cleanDni', () => {
  it('saca los puntos', () => {
    expect(cleanDni('12.345.678')).toBe('12345678');
    expect(cleanDni('1.234.567')).toBe('1234567');
  });

  it('saca espacios y deja los números como están', () => {
    expect(cleanDni(' 12 345 678 ')).toBe('12345678');
    expect(cleanDni('12345678')).toBe('12345678');
  });
});
