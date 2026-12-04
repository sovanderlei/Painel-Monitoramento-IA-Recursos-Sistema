package com.portfolio.agent.telemetry;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Modelos locais pequenos (ex.: qwen2.5-coder:3b no Ollama) as vezes "escrevem" a chamada
 * de ferramenta como texto JSON - {"name": "...", "arguments": {...}} - em vez de usar o
 * formato nativo de tool calling. Este advisor fica entre o modelo e o AgentTelemetryAdvisor
 * e converte esse texto em tool calls reais, para que o ToolCallingAdvisor execute as tools
 * e o loop agentico aconteca de verdade.
 *
 * So converte quando o JSON referencia uma ferramenta registrada na requisicao.
 */
@Component
public class TextToolCallAdapterAdvisor implements CallAdvisor {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    public String getName() {
        return "TextToolCallAdapterAdvisor";
    }

    @Override
    public int getOrder() {
        // Mais interno que o AgentTelemetryAdvisor (LOWEST_PRECEDENCE - 10): a telemetria ve a resposta ja convertida.
        return Ordered.LOWEST_PRECEDENCE - 5;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientResponse response = chain.nextCall(request);
        ChatResponse chatResponse = response.chatResponse();
        if (chatResponse == null || chatResponse.getResult() == null) {
            return response;
        }
        AssistantMessage output = chatResponse.getResult().getOutput();
        if (output.hasToolCalls() || output.getText() == null) {
            return response;
        }

        Set<String> toolNames = registeredToolNames(request);
        List<AssistantMessage.ToolCall> toolCalls = parseToolCalls(output.getText(), toolNames);
        if (toolCalls.isEmpty()) {
            return response;
        }

        AssistantMessage converted = AssistantMessage.builder()
            .content("")
            .properties(output.getMetadata())
            .toolCalls(toolCalls)
            .build();
        ChatResponse newChatResponse = ChatResponse.builder()
            .from(chatResponse)
            .generations(List.of(new Generation(converted, chatResponse.getResult().getMetadata())))
            .build();
        return response.mutate().chatResponse(newChatResponse).build();
    }

    private Set<String> registeredToolNames(ChatClientRequest request) {
        if (request.prompt().getOptions() instanceof ToolCallingChatOptions options
            && options.getToolCallbacks() != null) {
            return options.getToolCallbacks().stream()
                .map(ToolCallback::getToolDefinition)
                .map(def -> def.name())
                .collect(Collectors.toSet());
        }
        return Set.of();
    }

    /** Extrai cada objeto JSON balanceado do texto e mantem os que parecem chamadas de tool validas. */
    static List<AssistantMessage.ToolCall> parseToolCalls(String text, Set<String> toolNames) {
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        int depth = 0;
        int start = -1;
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{') {
                if (depth++ == 0) start = i;
            } else if (c == '}' && depth > 0 && --depth == 0) {
                toToolCall(text.substring(start, i + 1), toolNames).ifPresent(calls::add);
            }
        }
        return calls;
    }

    private static java.util.Optional<AssistantMessage.ToolCall> toToolCall(String json, Set<String> toolNames) {
        try {
            JsonNode node = JSON.readTree(json);
            String name = node.path("name").asString(null);
            if (name == null || !toolNames.contains(name)) {
                return java.util.Optional.empty();
            }
            JsonNode args = node.has("arguments") ? node.get("arguments") : node.path("parameters");
            String argsJson = args.isString() ? args.asString() : JSON.writeValueAsString(args.isMissingNode() ? JSON.createObjectNode() : args);
            return java.util.Optional.of(new AssistantMessage.ToolCall(
                "call_" + UUID.randomUUID().toString().substring(0, 8), "function", name, argsJson));
        } catch (Exception e) {
            return java.util.Optional.empty();
        }
    }
}
