import { Component, OnInit, OnDestroy, inject, signal, computed } from '@angular/core';
import { CommonModule, DecimalPipe, DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { DashboardData } from './models/dashboard.model';
import { HBarChart, HBarRow, HBarSeries } from './charts/hbar-chart';
import { LineChart, LinePoint } from './charts/line-chart';

const TOP_TRACES = 8;

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, DecimalPipe, DatePipe, HBarChart, LineChart],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App implements OnInit, OnDestroy {
  private http = inject(HttpClient);
  private intervalId?: ReturnType<typeof setInterval>;

  data = signal<DashboardData | null>(null);
  loading = signal<boolean>(true);
  error = signal<string | null>(null);

  totalTokens = computed(() => {
    const d = this.data();
    return d ? d.totalInputTokens + d.totalOutputTokens : 0;
  });

  // ---------- dados dos graficos ----------

  readonly tokenSeries: HBarSeries[] = [
    { key: 'in', label: 'Input (prompt)', color: 'var(--series-1)' },
    { key: 'out', label: 'Output (resposta)', color: 'var(--series-2)' }
  ];
  readonly singleSeries = (label: string): HBarSeries[] => [{ key: 'v', label, color: 'var(--series-1)' }];
  readonly iterationSeries = this.singleSeries('Iterações');
  readonly alertSeries = this.singleSeries('Alertas');

  private shortId = (id: string) => id.substring(0, 8);

  /** Eventos em ordem cronologica (a API devolve os 50 mais recentes, do mais novo ao mais antigo). */
  private events = computed(() =>
    [...(this.data()?.recentEvents ?? [])].sort((a, b) => a.id - b.id));

  /** Tokens de input/output por fluxo, somados a partir dos eventos recentes (top 8 por total). */
  tokensByTrace = computed<HBarRow[]>(() => {
    const acc = new Map<string, { in: number; out: number }>();
    for (const e of this.events()) {
      const t = acc.get(e.traceId) ?? { in: 0, out: 0 };
      t.in += e.inputTokens;
      t.out += e.outputTokens;
      acc.set(e.traceId, t);
    }
    return [...acc.entries()]
      .sort((a, b) => (b[1].in + b[1].out) - (a[1].in + a[1].out))
      .slice(0, TOP_TRACES)
      .map(([id, t]) => ({ label: this.shortId(id), title: `Trace ${this.shortId(id)}`, values: [t.in, t.out] }));
  });

  iterationsByTrace = computed<HBarRow[]>(() =>
    (this.data()?.traces ?? [])
      .slice(0, TOP_TRACES)
      .map(t => ({
        label: this.shortId(t.traceId),
        title: `Trace ${this.shortId(t.traceId)}`,
        values: [t.iterations]
      })));

  alertsByType = computed<HBarRow[]>(() => {
    const counts = { LOOP_RISK: 0, MEMORY_PRESSURE: 0, CONTEXT_BLOAT: 0 } as Record<string, number>;
    for (const a of this.data()?.alerts ?? []) counts[a.type] = (counts[a.type] ?? 0) + 1;
    const names: Record<string, string> = { LOOP_RISK: 'Loop', MEMORY_PRESSURE: 'Memória', CONTEXT_BLOAT: 'Contexto' };
    return Object.entries(counts).map(([type, n]) => ({ label: names[type] ?? type, title: type, values: [n] }));
  });

  private stepDetail(e: { traceId: string; stepType: string; toolNamesCsv: string }) {
    const tools = e.toolNamesCsv ? ` · ${e.toolNamesCsv.replaceAll(',', ', ')}` : '';
    return `Trace ${this.shortId(e.traceId)} · ${e.stepType}${tools}`;
  }

  private time(ts: string) {
    return new Date(ts).toLocaleTimeString('pt-BR');
  }

  heapSeries = computed<LinePoint[]>(() =>
    this.events().map(e => ({
      x: this.time(e.timestamp),
      y: e.heapMaxBytes > 0 ? (e.heapUsedBytes * 100) / e.heapMaxBytes : 0,
      detail: `${this.formatMb(e.heapUsedBytes)} de ${this.formatMb(e.heapMaxBytes)} · ${this.stepDetail(e)}`
    })));

  contextSeries = computed<LinePoint[]>(() =>
    this.events().map(e => ({ x: this.time(e.timestamp), y: e.contextMessagesCount, detail: this.stepDetail(e) })));

  latencySeries = computed<LinePoint[]>(() =>
    this.events().map(e => ({
      x: this.time(e.timestamp),
      y: e.durationMs,
      detail: `${e.inputTokens} in / ${e.outputTokens} out · ${this.stepDetail(e)}`
    })));

  readonly pct = (n: number) => n.toFixed(0);
  readonly pct1 = (n: number) => n.toFixed(1);
  readonly int = (n: number) => Math.round(n).toLocaleString('pt-BR');

  // ---------- ciclo de vida ----------

  ngOnInit(): void {
    this.fetchMetrics();
    this.intervalId = setInterval(() => this.fetchMetrics(), 5000);
  }

  ngOnDestroy(): void {
    if (this.intervalId) clearInterval(this.intervalId);
  }

  fetchMetrics(): void {
    this.http.get<DashboardData>('/api/dashboard').subscribe({
      next: (res) => {
        this.data.set(res);
        this.loading.set(false);
        this.error.set(null);
      },
      error: () => {
        this.error.set('Não foi possível conectar à API de análise (porta 8081).');
        this.loading.set(false);
      }
    });
  }

  formatMb(bytes: number): string {
    return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
  }
}
