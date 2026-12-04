package com.portfolio.agent.api;

import com.portfolio.agent.telemetry.AgentTelemetryAdvisor;
import com.portfolio.agent.telemetry.TextToolCallAdapterAdvisor;
import com.portfolio.agent.tools.OrderTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.core.Ordered;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;

    public AgentController(ChatClient.Builder builder,
                           OrderTools orderTools,
                           AgentTelemetryAdvisor telemetryAdvisor,
                           TextToolCallAdapterAdvisor textToolCallAdapter) {
        // Memoria conversacional por sessionId (janela de 40 mensagens): quanto mais perguntas
        // na mesma sessao, maior o contexto enviado ao modelo -> alimenta a regra CONTEXT_BLOAT.
        this.chatMemory = MessageWindowChatMemory.builder().maxMessages(40).build();

        this.chatClient = builder
            .defaultSystem("""
                Você é um assistente de pedidos. Use as ferramentas disponíveis antes de responder.
                Chame cada ferramenta no máximo uma vez por pedido.
                Quando já tiver o resultado da ferramenta, NÃO chame a ferramenta de novo:
                responda ao usuário em português, em uma ou duas frases, usando esse resultado.""")
            .defaultTools(orderTools)
            .defaultAdvisors(
                // 1. Memoria da sessao (mais externo): entra so a pergunta e a resposta final.
                MessageChatMemoryAdvisor.builder(chatMemory).order(Ordered.HIGHEST_PRECEDENCE + 100).build(),
                // 2. ToolCallingAdvisor executa o loop LLM -> tool -> LLM dentro da cadeia de advisors,
                //    assim o AgentTelemetryAdvisor (ordem posterior) registra cada iteracao do loop.
                ToolCallingAdvisor.builder().build(),
                telemetryAdvisor,
                // 3. Converte tool calls "escritas como texto" por modelos locais pequenos (Ollama).
                textToolCallAdapter)
            .build();
    }

    @PostMapping("/ask")
    public Map<String, String> ask(@RequestBody AskRequest req) {
        String traceId = UUID.randomUUID().toString();
        String sessionId = req.sessionId() != null ? req.sessionId() : "sessao-demo";

        String answer = chatClient.prompt()
            .user(req.question())
            .advisors(a -> a.param("traceId", traceId)
                            .param("sessionId", sessionId)
                            .param(ChatMemory.CONVERSATION_ID, sessionId))
            .call()
            .content();

        return Map.of("traceId", traceId, "sessionId", sessionId, "answer", answer != null ? answer : "");
    }

    /** Limpa o historico de uma sessao (util para reiniciar a demonstracao). */
    @DeleteMapping("/session/{sessionId}")
    public Map<String, String> clearSession(@PathVariable String sessionId) {
        chatMemory.clear(sessionId);
        return Map.of("sessionId", sessionId, "status", "historico apagado");
    }

    public record AskRequest(String sessionId, String question) {}
}
