import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { compact, hostWidth, niceScale } from './chart-utils';
import { Threshold } from './hbar-chart';

export interface LinePoint { x: string; y: number; detail?: string; }

/**
 * Serie unica ao longo das etapas: linha 2px, area com 10% de opacidade, marcador final com anel,
 * valor rotulado so na ponta, linha de limite opcional e crosshair + tooltip no hover.
 */
@Component({
  selector: 'app-line-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (threshold(); as th) {
      <ul class="legend">
        <li><span class="key-line"></span>⚠ Limite: {{ th.label }}</li>
      </ul>
    }
    @if (points().length === 0) {
      <p class="empty">Sem dados ainda.</p>
    } @else {
      <div class="plot">
        <svg [attr.width]="width()" [attr.height]="H" role="img" [attr.aria-label]="ariaLabel()"
             (mousemove)="onMove($event)" (mouseleave)="hover.set(-1)">
          @for (t of scale().ticks; track t) {
            <line class="grid" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(t)" [attr.y2]="y(t)" />
            <text class="tick" [attr.x]="padL - 8" [attr.y]="y(t) + 4" text-anchor="end">{{ tick(t) }}{{ tickUnit() }}</text>
          }
          <line class="axis" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(0)" [attr.y2]="y(0)" />

          <path class="area" [attr.d]="areaPath()" [attr.fill]="color()" />
          <path class="line" [attr.d]="linePath()" [attr.stroke]="color()" />

          @if (threshold(); as th) {
            <!-- o rotulo do limite fica na legenda acima do grafico, sem disputar espaco com os dados -->
            <line class="threshold" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(th.value)" [attr.y2]="y(th.value)" />
          }

          <!-- pontos acima do limite: marcador critico (o rotulo do limite da o significado) -->
          @for (p of coords(); track $index) {
            @if (p.over) {
              <circle class="dot" [attr.cx]="p.cx" [attr.cy]="p.cy" r="4" fill="var(--status-critical)" />
            }
          }

          <!-- ponta: marcador + valor -->
          @if (coords().at(-1); as last) {
            <circle class="dot" [attr.cx]="last.cx" [attr.cy]="last.cy" r="4" [attr.fill]="color()" />
            <text class="value" [attr.x]="last.cx + 8" [attr.y]="last.cy + 4">{{ fmt(last.y) }}{{ unit() }}</text>
          }

          <text class="tick" [attr.x]="padL" [attr.y]="H - 4">{{ points()[0].x }}</text>
          <text class="tick" [attr.x]="width() - padR" [attr.y]="H - 4" text-anchor="end">{{ points().at(-1)!.x }}</text>

          @if (hover() >= 0 && coords()[hover()]; as h) {
            <line class="crosshair" [attr.x1]="h.cx" [attr.x2]="h.cx" [attr.y1]="padT" [attr.y2]="y(0)" />
            <circle class="dot" [attr.cx]="h.cx" [attr.cy]="h.cy" r="5" [attr.fill]="h.over ? 'var(--status-critical)' : color()" />
          }
        </svg>
        @if (hover() >= 0 && coords()[hover()]; as h) {
          <div class="tooltip" [style.left.px]="tooltipLeft(h.cx)" [style.top.px]="padT">
            <strong>{{ h.x }}</strong>
            <div class="tt-row"><span>{{ seriesLabel() }}</span><b>{{ fmt(h.y) }}{{ unit() }}</b></div>
            @if (h.detail) { <div class="tt-detail">{{ h.detail }}</div> }
            @if (h.over) { <div class="tt-detail warn">⚠ acima do limite</div> }
          </div>
        }
      </div>
    }
  `,
  styleUrl: './chart.css'
})
export class LineChart {
  points = input.required<LinePoint[]>();
  color = input<string>('var(--series-1)');
  seriesLabel = input<string>('Valor');
  unit = input<string>('');
  tickUnit = input<string>('');
  fixedMax = input<number | null>(null);
  threshold = input<Threshold | null>(null);
  ariaLabel = input<string>('');
  format = input<(n: number) => string>(compact);

  readonly H = 190;
  readonly padL = 52;
  readonly padR = 64;
  readonly padT = 16;
  private readonly padB = 24;

  width = hostWidth();
  hover = signal(-1);

  scale = computed(() => {
    if (this.fixedMax() != null) return niceScale(this.fixedMax()!);
    const max = Math.max(0, ...this.points().map(p => p.y));
    return niceScale(Math.max(max, (this.threshold()?.value ?? 0) * 1.2));
  });

  y = (v: number) => this.padT + (1 - v / this.scale().max) * (this.H - this.padT - this.padB);

  private step = computed(() => {
    const n = this.points().length;
    return n > 1 ? (this.width() - this.padL - this.padR) / (n - 1) : 0;
  });

  coords = computed(() => {
    const th = this.threshold()?.value;
    const n = this.points().length;
    return this.points().map((p, i) => ({
      ...p,
      cx: n > 1 ? this.padL + i * this.step() : (this.padL + this.width() - this.padR) / 2,
      cy: this.y(p.y),
      over: th != null && p.y > th
    }));
  });

  linePath = computed(() => this.coords().map((c, i) => `${i ? 'L' : 'M'}${c.cx},${c.cy}`).join(''));
  areaPath = computed(() => {
    const c = this.coords();
    if (!c.length) return '';
    return `${this.linePath()}L${c.at(-1)!.cx},${this.y(0)}L${c[0].cx},${this.y(0)}Z`;
  });

  fmt = (n: number) => this.format()(n);
  /** Ticks sempre numeros redondos (0 / 50 / 100, 0 / 5.000 / 10.000), sem casas decimais. */
  tick = (n: number) => compact(n);

  onMove(ev: MouseEvent) {
    const rect = (ev.currentTarget as SVGElement).getBoundingClientRect();
    const mx = ev.clientX - rect.left;
    const n = this.points().length;
    const i = n > 1 ? Math.round((mx - this.padL) / this.step()) : 0;
    this.hover.set(Math.max(0, Math.min(n - 1, i)));
  }

  tooltipLeft(cx: number): number {
    return cx > this.width() / 2 ? cx - 200 : cx + 12;
  }
}
