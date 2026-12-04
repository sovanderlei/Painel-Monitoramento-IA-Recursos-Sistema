import { DestroyRef, ElementRef, afterNextRender, inject, signal } from '@angular/core';

/** Escala "bonita" para o eixo: maximo arredondado e ~4 ticks (passos 1/2/5 x 10^k). */
export function niceScale(maxValue: number, targetTicks = 4): { max: number; ticks: number[] } {
  if (!isFinite(maxValue) || maxValue <= 0) return { max: 1, ticks: [0, 1] };
  const raw = maxValue / targetTicks;
  const mag = Math.pow(10, Math.floor(Math.log10(raw)));
  const step = [1, 2, 5, 10].map(m => m * mag).find(s => s >= raw) ?? 10 * mag;
  const max = Math.ceil(maxValue / step) * step;
  const ticks: number[] = [];
  for (let v = 0; v <= max + step / 2; v += step) ticks.push(+v.toFixed(10));
  return { max, ticks };
}

/** 1.234 / 12,3K / 4,2M - completo abaixo de 10.000, compacto acima. */
export function compact(n: number): string {
  if (Math.abs(n) < 10_000) return Math.round(n).toLocaleString('pt-BR');
  return new Intl.NumberFormat('pt-BR', { notation: 'compact', maximumFractionDigits: 1 }).format(n);
}

/** Retangulo com cantos arredondados (4px) apenas na ponta de dados (direita); base reta. */
export function barPath(x: number, y: number, w: number, h: number, roundEnd: boolean, r = 4): string {
  if (w <= 0) return '';
  if (!roundEnd) return `M${x},${y}h${w}v${h}h${-w}z`;
  const rr = Math.min(r, w, h / 2);
  return `M${x},${y}h${w - rr}a${rr},${rr} 0 0 1 ${rr},${rr}v${h - 2 * rr}a${rr},${rr} 0 0 1 ${-rr},${rr}h${-(w - rr)}z`;
}

/** Largura do host em um signal, atualizada por ResizeObserver (graficos responsivos). */
export function hostWidth(initial = 520) {
  const el = inject(ElementRef<HTMLElement>);
  const width = signal(initial);
  const destroyRef = inject(DestroyRef);
  afterNextRender(() => {
    const ro = new ResizeObserver(entries => {
      const w = Math.floor(entries[0].contentRect.width);
      if (w > 0 && w !== width()) width.set(w);
    });
    ro.observe(el.nativeElement);
    destroyRef.onDestroy(() => ro.disconnect());
  });
  return width;
}
