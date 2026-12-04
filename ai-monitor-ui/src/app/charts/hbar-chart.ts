import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { barPath, compact, hostWidth, niceScale } from './chart-utils';

export interface HBarSeries { key: string; label: string; color: string; }
export interface HBarRow { label: string; title?: string; values: number[]; }
export interface Threshold { value: number; label: string; }

/**
 * Barras horizontais (simples ou empilhadas). Uma linha por categoria, base unica a esquerda,
 * barra <= 16px, ponta de dados arredondada, 2px de vao entre segmentos, tooltip por linha.
 */
@Component({
  selector: 'app-hbar-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (series().length > 1) {
      <ul class="legend">
        @for (s of series(); track s.key) {
          <li><span class="swatch" [style.background]="s.color"></span>{{ s.label }}</li>
        }
      </ul>
    }
    @if (rows().length === 0) {
      <p class="empty">Sem dados ainda.</p>
    } @else {
      <div class="plot" (mouseleave)="hover.set(-1)">
        <svg [attr.width]="width()" [attr.height]="height()" role="img" [attr.aria-label]="ariaLabel()">
          <!-- grade vertical + ticks -->
          @for (t of scale().ticks; track t) {
            <line class="grid" [attr.x1]="x(t)" [attr.x2]="x(t)" [attr.y1]="0" [attr.y2]="plotH()" />
            <text class="tick" [attr.x]="x(t)" [attr.y]="plotH() + 16" text-anchor="middle">{{ fmt(t) }}</text>
          }
          <line class="axis" [attr.x1]="labelW" [attr.x2]="labelW" [attr.y1]="0" [attr.y2]="plotH()" />

          @for (b of bars(); track b.label; let i = $index) {
            <g (mouseenter)="hover.set(i)">
              <rect class="hit" [class.on]="hover() === i" [attr.x]="0" [attr.y]="b.y - rowGap / 2"
                    [attr.width]="width()" [attr.height]="rowH" />
              <text class="row-label" [attr.x]="labelW - 8" [attr.y]="b.y + barH / 2 + 4" text-anchor="end">{{ b.label }}</text>
              @for (seg of b.segs; track $index) {
                <path [attr.d]="seg.d" [attr.fill]="seg.color" />
              }
              <text class="value" [attr.x]="b.end + 6" [attr.y]="b.y + barH / 2 + 4">{{ fmt(b.total) }}</text>
            </g>
          }

          @if (threshold(); as th) {
            <line class="threshold" [attr.x1]="x(th.value)" [attr.x2]="x(th.value)" [attr.y1]="-4" [attr.y2]="plotH()" />
          }
        </svg>
        @if (threshold(); as th) {
          <div class="th-label" [style.left.px]="x(th.value)">⚠ {{ th.label }}</div>
        }
        @if (hover() >= 0 && bars()[hover()]; as b) {
          <div class="tooltip" [style.top.px]="b.y + barH + 6" [style.left.px]="tooltipLeft(b.end)">
            <strong>{{ b.title }}</strong>
            @for (s of series(); track s.key; let k = $index) {
              <div class="tt-row">
                @if (series().length > 1) { <span class="swatch" [style.background]="s.color"></span> }
                <span>{{ s.label }}</span><b>{{ b.values[k].toLocaleString('pt-BR') }}</b>
              </div>
            }
            @if (series().length > 1) {
              <div class="tt-row total"><span>Total</span><b>{{ b.total.toLocaleString('pt-BR') }}</b></div>
            }
          </div>
        }
      </div>
    }
  `,
  styleUrl: './chart.css'
})
export class HBarChart {
  series = input.required<HBarSeries[]>();
  rows = input.required<HBarRow[]>();
  threshold = input<Threshold | null>(null);
  ariaLabel = input<string>('');
  format = input<(n: number) => string>(compact);

  readonly labelW = 88;
  readonly rowH = 30;
  readonly barH = 14;
  readonly rowGap = this.rowH - this.barH;
  private readonly valueW = 52;

  width = hostWidth();
  hover = signal(-1);

  plotH = computed(() => this.rows().length * this.rowH);
  height = computed(() => this.plotH() + 24);

  scale = computed(() => {
    const maxTotal = Math.max(0, ...this.rows().map(r => r.values.reduce((a, b) => a + b, 0)));
    return niceScale(Math.max(maxTotal, (this.threshold()?.value ?? 0) * 1.25));
  });

  x = (v: number) => this.labelW + (v / this.scale().max) * (this.width() - this.labelW - this.valueW);

  bars = computed(() => {
    const series = this.series();
    return this.rows().map((r, i) => {
      const y = i * this.rowH + this.rowGap / 2;
      const total = r.values.reduce((a, b) => a + b, 0);
      const last = r.values.reduce((acc, v, k) => (v > 0 ? k : acc), -1);
      let cursor = this.x(0);
      const segs = r.values.map((v, k) => {
        const w = this.x(v) - this.x(0);
        // 2px de vao na cor da superficie entre segmentos adjacentes
        const gap = k < last && w > 0 ? 2 : 0;
        const d = barPath(cursor, y, Math.max(0, w - gap), this.barH, k === last);
        cursor += w;
        return { d, color: series[k]?.color ?? 'currentColor' };
      });
      return { label: r.label, title: r.title ?? r.label, values: r.values, total, y, end: cursor, segs };
    });
  });

  fmt = (n: number) => this.format()(n);

  tooltipLeft(end: number): number {
    return Math.min(Math.max(this.labelW, end - 90), this.width() - 190);
  }
}
