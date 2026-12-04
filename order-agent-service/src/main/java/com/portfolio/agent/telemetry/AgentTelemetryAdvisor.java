package com.portfolio.agent.telemetry;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Component
public class AgentTelemetryAdvisor implements CallAdvisor {

    private final RestClient restClient;
    private final String analyzerUrl;

    public AgentTelemetryAdvisor(RestClient.Builder builder,
                                 @Value("${analyzer.url}") String analyzerUrl) {
        this.restClient = builder.build();
        this.analyzerUrl = analyzerUrl;
    }

    @Override
    public String getName() {
        return "AgentTelemetryAdvisor";
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 10;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        String traceId = String.valueOf(request.context().getOrDefault("traceId", UUID.randomUUID().toString()));
        String sessionId = String.valueOf(request.context().getOrDefault("sessionId", "default-session"));
        int messageCount = request.prompt().getInstructions().size();

        long start = System.nanoTime();
        ChatClientResponse response = chain.nextCall(request);
        long durationMs = (System.nanoTime() - start) / 1_000_000;

        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        int promptTokens = 0;
        int completionTokens = 0;
        List<String> toolsRequested = List.of();

        if (response.chatResponse() != null) {
            Usage usage = response.chatResponse().getMetadata().getUsage();
            if (usage != null) {
                promptTokens = usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
                completionTokens = usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            }
            if (response.chatResponse().getResult() != null
                && response.chatResponse().getResult().getOutput().hasToolCalls()) {
                toolsRequested = response.chatResponse().getResult().getOutput()
                    .getToolCalls().stream().map(tc -> tc.name()).toList();
            }
        }

        TelemetryPayload payload = new TelemetryPayload(
            traceId,
            sessionId,
            "order-agent-service",
            "SPRING_AI",
            toolsRequested.isEmpty() ? "LLM_FINAL_RESPONSE" : "LLM_TOOL_DECISION",
            toolsRequested,
            messageCount,
            promptTokens,
            completionTokens,
            durationMs,
            heap.getUsed(),
            heap.getMax(),
            Instant.now()
        );

        CompletableFuture.runAsync(() -> {
            try {
                restClient.post().uri(analyzerUrl).body(payload).retrieve().toBodilessEntity();
            } catch (Exception ignored) {
                // Evita bloquear o fluxo principal caso o coletor esteja indisponível
            }
        });

        return response;
    }

    public record TelemetryPayload(
        String traceId,
        String sessionId,
        String serviceName,
        String framework,
        String stepType,
        List<String> toolNames,
        int contextMessagesCount,
        int inputTokens,
        int outputTokens,
        long durationMs,
        long heapUsedBytes,
        long heapMaxBytes,
        Instant timestamp
    ) {}
}
