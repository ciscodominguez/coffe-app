import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ForecastRow } from '../../../core/models/stock.model';
import { LocationService } from '../../../core/services/business.service';
import { AuthService } from '../../../core/services/auth.service';
import { extractErrorMessage } from '../../../core/services/error.util';
import { StockService } from '../../../core/services/stock.service';
import { ToastService } from '../../../core/services/toast.service';
import { EmptyStateComponent } from '../../../shared/components/empty-state/empty-state.component';
import { IconComponent } from '../../../shared/components/icon/icon.component';

/** Qué tan urgente es reponer: rojo si no llega a la entrega, ámbar si llega justo, verde si sobra, gris si no se consume. */
export type Urgency = 'critical' | 'soon' | 'ok' | 'none';

/** Margen (en días) después de la entrega en el que todavía se marca en ámbar. */
const SOON_MARGIN_DAYS = 3;

export function urgencyOf(daysLeft: number | null, leadDays: number): Urgency {
  if (daysLeft === null) return 'none';
  if (daysLeft < leadDays) return 'critical';
  if (daysLeft < leadDays + SOON_MARGIN_DAYS) return 'soon';
  return 'ok';
}

/**
 * Lista de compras (C37): para cada insumo, cuánto queda, cuántos días
 * alcanza y cuánto comprar, calculado por el backend con lo vendido las
 * últimas 4 semanas (GET /stock/forecast). Se ordena por urgencia y se baja
 * como Excel. Solo gerencia, igual que el endpoint.
 */
@Component({
  selector: 'app-shopping-list',
  imports: [CommonModule, FormsModule, RouterLink, IconComponent, EmptyStateComponent],
  templateUrl: './shopping-list.component.html',
  styleUrl: './shopping-list.component.css',
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class ShoppingListComponent implements OnInit {
  private readonly authService = inject(AuthService);
  private readonly locationService = inject(LocationService);
  private readonly stockService = inject(StockService);
  private readonly toast = inject(ToastService);

  /** Días hasta que llega el pedido y días que tiene que cubrir la compra. */
  readonly leadDays = signal(2);
  readonly coverDays = signal(7);

  readonly loading = signal(true);
  readonly downloading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly rows = signal<ForecastRow[]>([]);

  /** Lo que ya se calculó (no cambia mientras se escribe en los campos hasta apretar "Calcular"). */
  readonly appliedLeadDays = signal(2);

  readonly inputsValid = computed(() => isWholeBetween(this.leadDays(), 0, 30) && isWholeBetween(this.coverDays(), 0, 60));
  readonly toBuyCount = computed(() => this.rows().filter((row) => row.toBuy > 0).length);

  private locationId: string | null = null;

  async ngOnInit(): Promise<void> {
    try {
      this.locationId = await this.resolveLocationId();
      await this.calculate();
    } catch (error) {
      this.errorMessage.set(extractErrorMessage(error, 'No se pudo cargar la lista de compras.'));
    } finally {
      this.loading.set(false);
    }
  }

  async calculate(): Promise<void> {
    if (!this.locationId || !this.inputsValid()) return;
    this.errorMessage.set(null);
    this.loading.set(true);
    try {
      this.rows.set(await this.stockService.forecast(this.locationId, this.leadDays(), this.coverDays()));
      this.appliedLeadDays.set(this.leadDays());
    } catch (error) {
      this.errorMessage.set(extractErrorMessage(error, 'No se pudo calcular la lista de compras.'));
    } finally {
      this.loading.set(false);
    }
  }

  urgency(row: ForecastRow): Urgency {
    return urgencyOf(row.daysLeft, this.appliedLeadDays());
  }

  async download(): Promise<void> {
    if (!this.locationId || this.downloading() || !this.inputsValid()) return;
    this.downloading.set(true);
    try {
      const blob = await this.stockService.forecastExcel(this.locationId, this.leadDays(), this.coverDays());
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `lista-de-compras-${new Date().toISOString().slice(0, 10)}.xlsx`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
      this.toast.success('Listo: el Excel se descargó.');
    } catch (error) {
      this.toast.error(await this.readError(error));
    } finally {
      this.downloading.set(false);
    }
  }

  /** Los errores de una descarga llegan como archivo: se lee el mensaje de adentro. */
  private async readError(error: unknown): Promise<string> {
    if (error instanceof HttpErrorResponse && error.error instanceof Blob) {
      try {
        const body = JSON.parse(await error.error.text()) as { message?: string };
        if (body.message) return body.message;
      } catch {
        // cae al mensaje genérico
      }
    }
    return extractErrorMessage(error, 'No se pudo armar el Excel.');
  }

  /** Mismo criterio que el resto de las pantallas de stock. */
  private async resolveLocationId(): Promise<string> {
    const user = this.authService.user();
    if (user?.locationId) return user.locationId;
    const locations = await this.locationService.findAll();
    if (locations.length === 0) throw new Error('Este negocio todavía no tiene ningún local cargado.');
    return locations[0].id;
  }
}

function isWholeBetween(value: number | null, min: number, max: number): boolean {
  return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max;
}
