import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { ChartPoint } from '../chart-point';

const WIDTH = 600;
const HEIGHT = 220;
const PAD = { top: 12, right: 8, bottom: 28, left: 8 };

/**
 * Gráfico de barras en SVG propio (sin dependencias). Recibe los puntos por
 * `input()` y se escala solo con `viewBox`; los colores salen de las
 * variables CSS del tema, así funciona en modo claro y oscuro.
 */
@Component({
  selector: 'app-bar-chart',
  changeDetection: ChangeDetectionStrategy.Eager,
  template: `
    <figure class="chart">
      <svg [attr.viewBox]="'0 0 ' + width + ' ' + height" role="img" [attr.aria-label]="ariaLabel()" preserveAspectRatio="xMidYMid meet">
        <line class="axis" [attr.x1]="pad.left" [attr.x2]="width - pad.right" [attr.y1]="baseline" [attr.y2]="baseline" />
        @for (bar of bars(); track bar.label) {
          <rect
            class="bar"
            [class.active]="active() === bar.label"
            [attr.x]="bar.x"
            [attr.y]="bar.y"
            [attr.width]="bar.width"
            [attr.height]="bar.height"
            rx="3"
            tabindex="0"
            (mouseenter)="active.set(bar.label)"
            (mouseleave)="active.set(null)"
            (focus)="active.set(bar.label)"
            (blur)="active.set(null)"
            (click)="active.set(bar.label)"
          />
          @if (bar.showLabel) {
            <text class="tick" [attr.x]="bar.x + bar.width / 2" [attr.y]="height - 8" text-anchor="middle">{{ bar.label }}</text>
          }
        }
      </svg>
      <figcaption class="tip" aria-live="polite">{{ activeTooltip() }}</figcaption>
    </figure>
  `,
  styles: [
    `
      .chart { margin: 0; }
      svg { width: 100%; height: auto; display: block; }
      .axis { stroke: var(--border-strong); stroke-width: 1; }
      .bar { fill: var(--primary); opacity: 0.85; cursor: pointer; outline: none; }
      .bar:hover, .bar.active, .bar:focus-visible { opacity: 1; }
      .tick { fill: var(--text-muted); font-size: 11px; }
      .tip { min-height: 1.3em; margin-top: 0.35rem; text-align: center; font-size: 0.85rem; color: var(--text-muted); }
    `,
  ],
})
export class BarChartComponent {
  readonly points = input.required<ChartPoint[]>();
  /** Resumen para lectores de pantalla. */
  readonly ariaLabel = input<string>('Gráfico de barras');

  readonly width = WIDTH;
  readonly height = HEIGHT;
  readonly pad = PAD;
  readonly baseline = HEIGHT - PAD.bottom;
  readonly active = signal<string | null>(null);

  readonly bars = computed(() => {
    const points = this.points();
    const max = Math.max(1, ...points.map((p) => p.value));
    const slot = (WIDTH - PAD.left - PAD.right) / Math.max(1, points.length);
    const barWidth = Math.max(2, slot * 0.7);
    const usable = HEIGHT - PAD.top - PAD.bottom;
    // Con muchas barras solo se rotulan algunas, para que no se pisen.
    const every = Math.max(1, Math.ceil(points.length / 8));
    return points.map((p, i) => {
      const height = (p.value / max) * usable;
      return {
        label: p.label,
        x: PAD.left + i * slot + (slot - barWidth) / 2,
        y: this.baseline - height,
        width: barWidth,
        height,
        showLabel: i % every === 0,
      };
    });
  });

  readonly activeTooltip = computed(() => {
    const label = this.active();
    return label ? (this.points().find((p) => p.label === label)?.tooltip ?? '') : '';
  });
}
