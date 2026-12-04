package com.portfolio.analyzer.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "agent_events")
public class AgentEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String traceId;
    private String sessionId;
    private String serviceName;
    private String framework;
    private String stepType;
    private String toolNamesCsv;
    private int contextMessagesCount;
    private int inputTokens;
    private int outputTokens;
    private long durationMs;
    private long heapUsedBytes;
    private long heapMaxBytes;
    private Instant timestamp;

    public Long getId() { return id; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getServiceName() { return serviceName; }
    public void setServiceName(String serviceName) { this.serviceName = serviceName; }
    public String getFramework() { return framework; }
    public void setFramework(String framework) { this.framework = framework; }
    public String getStepType() { return stepType; }
    public void setStepType(String stepType) { this.stepType = stepType; }
    public String getToolNamesCsv() { return toolNamesCsv; }
    public void setToolNamesCsv(String toolNamesCsv) { this.toolNamesCsv = toolNamesCsv; }
    public int getContextMessagesCount() { return contextMessagesCount; }
    public void setContextMessagesCount(int contextMessagesCount) { this.contextMessagesCount = contextMessagesCount; }
    public int getInputTokens() { return inputTokens; }
    public void setInputTokens(int inputTokens) { this.inputTokens = inputTokens; }
    public int getOutputTokens() { return outputTokens; }
    public void setOutputTokens(int outputTokens) { this.outputTokens = outputTokens; }
    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    public long getHeapUsedBytes() { return heapUsedBytes; }
    public void setHeapUsedBytes(long heapUsedBytes) { this.heapUsedBytes = heapUsedBytes; }
    public long getHeapMaxBytes() { return heapMaxBytes; }
    public void setHeapMaxBytes(long heapMaxBytes) { this.heapMaxBytes = heapMaxBytes; }
    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
}
