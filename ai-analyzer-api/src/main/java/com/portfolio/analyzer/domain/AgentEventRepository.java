package com.portfolio.analyzer.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AgentEventRepository extends JpaRepository<AgentEventEntity, Long> {
    List<AgentEventEntity> findTop50ByOrderByTimestampDesc();
    List<AgentEventEntity> findByTraceIdOrderByTimestampAsc(String traceId);
}
