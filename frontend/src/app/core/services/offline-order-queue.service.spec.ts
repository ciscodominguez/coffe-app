import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { CreateOrderInput } from '../models/order.model';
import { QueuedOrder } from '../models/order-queue.model';
import { OfflineOrderQueueService } from './offline-order-queue.service';
import { OrderService } from './order.service';

const STORAGE_KEY = 'cofe_app_offline_order_queue_v1';

function order(idempotencyKey: string): CreateOrderInput {
  return {
    locationId: 'local-1',
    tableId: 'mesa-4',
    idempotencyKey,
    clientTimestamp: '2026-12-04T10:00:00.000Z',
    items: [{ productId: 'latte', quantity: 2 }],
  };
}

const networkError = () => new HttpErrorResponse({ status: 0, statusText: 'Unknown Error' });
const serverError = (status: number, message: string) =>
  new HttpErrorResponse({ status, statusText: 'Error', error: { message } });

/** Deja correr los intentos en curso (promesas encadenadas dentro de syncNow). */
const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

function stored(): QueuedOrder[] {
  return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]') as QueuedOrder[];
}

describe('OfflineOrderQueueService', () => {
  let create: ReturnType<typeof vi.fn>;

  function setup(): OfflineOrderQueueService {
    TestBed.configureTestingModule({
      providers: [{ provide: OrderService, useValue: { create } }],
    });
    return TestBed.inject(OfflineOrderQueueService);
  }

  beforeEach(() => {
    localStorage.clear();
    create = vi.fn();
  });

  it('al encolar guarda el pedido en localStorage con su clave de idempotencia, antes de que conteste la red', async () => {
    create.mockReturnValue(new Promise(() => {})); // la red no contesta nunca
    const queue = setup();

    const entry = queue.enqueue(order('idem-1'));

    expect(stored()).toHaveLength(1);
    expect(stored()[0].localId).toBe(entry.localId);
    expect(stored()[0].request.idempotencyKey).toBe('idem-1');
    expect(queue.pendingCount()).toBe(1);
  });

  it('cuando el envío sale bien, el pedido sale de la cola y de localStorage', async () => {
    create.mockResolvedValue({ id: 'pedido-1' });
    const queue = setup();

    queue.enqueue(order('idem-1'));
    await settle();

    expect(create).toHaveBeenCalledTimes(1);
    expect(queue.queue()).toEqual([]);
    expect(stored()).toEqual([]);
  });

  it('con error de red queda pendiente, y al reintentar con éxito sale de la cola con la misma clave', async () => {
    create.mockRejectedValueOnce(networkError()).mockResolvedValue({ id: 'pedido-1' });
    const queue = setup();

    queue.enqueue(order('idem-1'));
    await settle();

    expect(queue.queue()).toHaveLength(1);
    expect(queue.queue()[0]).toMatchObject({ status: 'pending', attempts: 1 });
    expect(stored()[0].status).toBe('pending');

    await queue.syncNow();

    expect(queue.queue()).toEqual([]);
    expect(stored()).toEqual([]);
    expect(create).toHaveBeenCalledTimes(2);
    expect(create.mock.calls.map(([input]) => (input as CreateOrderInput).idempotencyKey)).toEqual(['idem-1', 'idem-1']);
  });

  it('con un error de red corta la corrida: no intenta los pedidos que siguen', async () => {
    localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify([
        { localId: 'a', request: order('idem-a'), createdAt: '2026-12-04T10:00:00.000Z', status: 'pending', attempts: 0 },
        { localId: 'b', request: order('idem-b'), createdAt: '2026-12-04T10:01:00.000Z', status: 'pending', attempts: 0 },
      ]),
    );
    create.mockRejectedValue(networkError());
    const queue = setup();
    await settle();

    expect(create).toHaveBeenCalledTimes(1);
    expect((create.mock.calls[0][0] as CreateOrderInput).idempotencyKey).toBe('idem-a');
    expect(queue.queue().map((entry) => entry.status)).toEqual(['pending', 'pending']);
  });

  it('con un 4xx queda como fallido con el mensaje del servidor y no se reintenta solo', async () => {
    create.mockRejectedValue(serverError(400, 'La mesa ya tiene un pedido abierto.'));
    const queue = setup();

    queue.enqueue(order('idem-1'));
    await settle();

    expect(queue.queue()[0]).toMatchObject({
      status: 'failed',
      attempts: 1,
      errorMessage: 'La mesa ya tiene un pedido abierto.',
    });
    expect(stored()[0].status).toBe('failed');

    await queue.syncNow();
    expect(create).toHaveBeenCalledTimes(1);
  });

  it('un pedido fallido se vuelve a mandar solo con "Reintentar"', async () => {
    create.mockRejectedValueOnce(serverError(403, 'Sin permiso.')).mockResolvedValue({ id: 'pedido-1' });
    const queue = setup();

    const entry = queue.enqueue(order('idem-1'));
    await settle();
    expect(queue.queue()[0].status).toBe('failed');

    queue.retry(entry.localId);
    await settle();

    expect(create).toHaveBeenCalledTimes(2);
    expect(queue.queue()).toEqual([]);
  });

  it('un pedido que quedó "enviándose" al cerrar la pestaña vuelve como pendiente y se reintenta', async () => {
    localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify([
        { localId: 'a', request: order('idem-a'), createdAt: '2026-12-04T10:00:00.000Z', status: 'syncing', attempts: 1 },
      ]),
    );
    create.mockResolvedValue({ id: 'pedido-1' });
    const queue = setup();
    await settle();

    expect(create).toHaveBeenCalledTimes(1);
    expect(queue.queue()).toEqual([]);
  });

  it('remove descarta el pedido sin mandarlo', async () => {
    create.mockReturnValue(new Promise(() => {}));
    const queue = setup();

    const entry = queue.enqueue(order('idem-1'));
    queue.remove(entry.localId);

    expect(queue.queue()).toEqual([]);
    expect(stored()).toEqual([]);
  });
});
