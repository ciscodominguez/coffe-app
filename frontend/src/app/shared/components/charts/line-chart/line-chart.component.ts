import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { ChartPoint } from '../chart-point';

const WIDTH = 600;
const HEIGHT = 220;
const PAD = { top: 14, right: 14, bottom: 28, left: 14 };

/**
 * Gráfico de línea en SVG propio (sin dependencias), con los mismos inputs
 * y el mismo escalado por `viewBox` que `app-bar-chart`. Colores por
 * variables CSS del tema.
 */
@Component({
  selector: 'app-line-chart',
  changeDetection: ChangeDetectionStrategy.Eager,
  template: `
    <figure class="chart">
      <svg [attr.viewBox]="'0 0 ' + width + ' ' + height" role="img" [attr.aria-label]="ariaLabel()" preserveAspectRatio="xMidYMid meet">
        <line class="axis" [attr.x1]="pad.left" [attr.x2]="width - pad.right" [attr.y1]="baseline" [attr.y2]="baseline" />
        <path class="area" [attr.d]="areaPath()" />
        <path class="line" [attr.d]="linePath()" />
        @for (dot of dots(); track dot.label) {
          <circle
            class="dot"
            [class.active]="active() === dot.label"
            [attr.cx]="dot.x"
            [attr.cy]="dot.y"
            r="4.5"
            tabindex="0"
            (mouseenter)="active.set(dot.label)"
            (mouseleave)="active.set(null)"
            (focus)="active.set(dot.label)"
            (blur)="active.set(null)"
            (click)="active.set(dot.label)"
          />
          @if (dot.showLabel) {
            <text class="tick" [attr.x]="dot.x" [attr.y]="height - 8" text-anchor="middle">{{ dot.label }}</text>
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
      .line { fill: none; stroke: var(--primary); stroke-width: 2.5; stroke-linejoin: round; stroke-linecap: round; }
      .area { fill: var(--primary-soft); opacity: 0.7; stroke: none; }
      .dot { fill: var(--surface); stroke: var(--primary); stroke-width: 2; cursor: pointer; outline: none; }
      .dot:hover, .dot.active, .dot:focus-visible { fill: var(--primary); }
      .tick { fill: var(--text-muted); font-size: 11px; }
      .tip { min-height: 1.3em; margin-top: 0.35rem; text-align: center; font-size: 0.85rem; color: var(--text-muted); }
    `,
  ],
})
export class LineChartComponent {
  readonly points = input.required<ChartPoint[]>();
  /** Resumen para lectores de pantalla. */
  readonly ariaLabel = input<string>('Gráfico de línea');

  readonly width = WIDTH;
  readonly height = HEIGHT;
  readonly pad = PAD;
  readonly baseline = HEIGHT - PAD.bottom;
  readonly active = signal<string | null>(null);

  readonly dots = computed(() => {
    const points = this.points();
    const max = Math.max(1, ...points.map((p) => p.value));
    const usable = HEIGHT - PAD.top - PAD.bottom;
    const span = WIDTH - PAD.left - PAD.right;
    const every = Math.max(1, Math.ceil(points.length / 8));
    return points.map((p, i) => ({
      label: p.label,
      x: PAD.left + (points.length === 1 ? span / 2 : (i / (points.length - 1)) * span),
      y: this.baseline - (p.value / max) * usable,
      showLabel: i % every === 0,
    }));
  });

  readonly linePath = computed(() =>
    this.dots()
      .map((d, i) => `${i === 0 ? 'M' : 'L'}${d.x.toFixed(1)} ${d.y.toFixed(1)}`)
      .join(' '),
  );

  readonly areaPath = computed(() => {
    const dots = this.dots();
    if (dots.length === 0) return '';
    const first = dots[0];
    const last = dots[dots.length - 1];
    return `${this.linePath()} L${last.x.toFixed(1)} ${this.baseline} L${first.x.toFixed(1)} ${this.baseline} Z`;
  });

  readonly activeTooltip = computed(() => {
    const label = this.active();
    return label ? (this.points().find((p) => p.label === label)?.tooltip ?? '') : '';
  });
}
