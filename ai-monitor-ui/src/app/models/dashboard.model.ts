export interface AnomalyAlert {
  type: 'LOOP_RISK' | 'MEMORY_PRESSURE' | 'CONTEXT_BLOAT';
  traceId: string;
  message: string;
}

export interface TraceSummary {
  traceId: string;
  iterations: number;
  totalTokens: number;
  totalLatencyMs: number;
  peakHeapPercent: number;
  toolsExecuted: string[];
}

export interface AgentEvent {
  id: number;
  traceId: string;
  sessionId: string;
  serviceName: string;
  framework: string;
  stepType: string;
  toolNamesCsv: string;
  contextMessagesCount: number;
  inputTokens: number;
  outputTokens: number;
  durationMs: number;
  heapUsedBytes: number;
  heapMaxBytes: number;
  timestamp: string;
}

export interface DashboardData {
  totalFlows: number;
  totalInputTokens: number;
  totalOutputTokens: number;
  estimatedCostUsd: number;
  avgLatencyMs: number;
  maxHeapUsagePercent: number;
  alerts: AnomalyAlert[];
  traces: TraceSummary[];
  recentEvents: AgentEvent[];
}
