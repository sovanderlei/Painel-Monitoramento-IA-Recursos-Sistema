package com.portfolio.analyzer.api;

import com.portfolio.analyzer.domain.AgentEventEntity;
import com.portfolio.analyzer.domain.AgentEventRepository;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "http://localhost:4200")
public class AnalyzerController {

    private final AgentEventRepository repository;

    public AnalyzerController(AgentEventRepository repository) {
        this.repository = repository;
    }

    @PostMapping("/telemetry")
    public void ingest(@RequestBody TelemetryDto dto) {
        AgentEventEntity entity = new AgentEventEntity();
        entity.setTraceId(dto.traceId());
        entity.setSessionId(dto.sessionId());
        entity.setServiceName(dto.serviceName());
        entity.setFramework(dto.framework());
        entity.setStepType(dto.stepType());
        entity.setToolNamesCsv(dto.toolNames() != null ? String.join(",", dto.toolNames()) : "");
        entity.setContextMessagesCount(dto.contextMessagesCount());
        entity.setInputTokens(dto.inputTokens());
        entity.setOutputTokens(dto.outputTokens());
        entity.setDurationMs(dto.durationMs());
        entity.setHeapUsedBytes(dto.heapUsedBytes());
        entity.setHeapMaxBytes(dto.heapMaxBytes());
        entity.setTimestamp(dto.timestamp() != null ? dto.timestamp() : Instant.now());
        repository.save(entity);
    }

    @GetMapping("/dashboard")
    public DashboardResponse getDashboard() {
        List<AgentEventEntity> all = repository.findAll();
        List<AgentEventEntity> recent = repository.findTop50ByOrderByTimestampDesc();

        long totalInputTokens = all.stream().mapToLong(AgentEventEntity::getInputTokens).sum();
        long totalOutputTokens = all.stream().mapToLong(AgentEventEntity::getOutputTokens).sum();
        double avgLatencyMs = all.stream().mapToLong(AgentEventEntity::getDurationMs).average().orElse(0);

        double estimatedCostUsd = (totalInputTokens * 0.00000015) + (totalOutputTokens * 0.00000060);

        double maxHeapUsagePercent = all.stream()
            .filter(e -> e.getHeapMaxBytes() > 0)
            .mapToDouble(e -> (e.getHeapUsedBytes() * 100.0) / e.getHeapMaxBytes())
            .max().orElse(0);

        Map<String, List<AgentEventEntity>> byTrace = all.stream()
            .collect(Collectors.groupingBy(AgentEventEntity::getTraceId));

        List<AnomalyAlert> alerts = new ArrayList<>();
        List<TraceSummary> traces = new ArrayList<>();

        byTrace.forEach((traceId, steps) -> {
            steps.sort(Comparator.comparing(AgentEventEntity::getTimestamp));
            int iterations = steps.size();
            int traceTokens = steps.stream().mapToInt(s -> s.getInputTokens() + s.getOutputTokens()).sum();
            long traceLatency = steps.stream().mapToLong(AgentEventEntity::getDurationMs).sum();
            double peakHeapPct = steps.stream()
                .filter(s -> s.getHeapMaxBytes() > 0)
                .mapToDouble(s -> (s.getHeapUsedBytes() * 100.0) / s.getHeapMaxBytes())
                .max().orElse(0);

            List<String> toolsExecuted = steps.stream()
                .map(AgentEventEntity::getToolNamesCsv)
                .filter(csv -> csv != null && !csv.isBlank())
                .toList();

            if (iterations > 3) {
                alerts.add(new AnomalyAlert("LOOP_RISK", traceId,
                    "Fluxo executou " + iterations + " iterações LLM/Tool (possível loop agêntico)."));
            }
            if (peakHeapPct > 80.0) {
                alerts.add(new AnomalyAlert("MEMORY_PRESSURE", traceId,
                    String.format("Pico de JVM Heap atingiu %.1f%% durante o fluxo.", peakHeapPct)));
            }
            int maxCtxMsgs = steps.stream().mapToInt(AgentEventEntity::getContextMessagesCount).max().orElse(0);
            if (maxCtxMsgs > 15) {
                alerts.add(new AnomalyAlert("CONTEXT_BLOAT", traceId,
                    "Memória conversacional atingiu " + maxCtxMsgs + " mensagens no prompt."));
            }

            traces.add(new TraceSummary(traceId, iterations, traceTokens, traceLatency, peakHeapPct, toolsExecuted));
        });

        traces.sort(Comparator.comparingInt(TraceSummary::iterations).reversed());

        return new DashboardResponse(
            byTrace.size(),
            totalInputTokens,
            totalOutputTokens,
            estimatedCostUsd,
            avgLatencyMs,
            maxHeapUsagePercent,
            alerts,
            traces,
            recent
        );
    }

    public record TelemetryDto(
        String traceId, String sessionId, String serviceName, String framework,
        String stepType, List<String> toolNames, int contextMessagesCount,
        int inputTokens, int outputTokens, long durationMs,
        long heapUsedBytes, long heapMaxBytes, Instant timestamp
    ) {}

    public record AnomalyAlert(String type, String traceId, String message) {}

    public record TraceSummary(
        String traceId, int iterations, int totalTokens,
        long totalLatencyMs, double peakHeapPercent, List<String> toolsExecuted
    ) {}

    public record DashboardResponse(
        int totalFlows,
        long totalInputTokens,
        long totalOutputTokens,
        double estimatedCostUsd,
        double avgLatencyMs,
        double maxHeapUsagePercent,
        List<AnomalyAlert> alerts,
        List<TraceSummary> traces,
        List<AgentEventEntity> recentEvents
    ) {}
}
