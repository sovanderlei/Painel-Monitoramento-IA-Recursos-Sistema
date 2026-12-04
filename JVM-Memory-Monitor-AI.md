# Especificação Completa para Geração Local — Painel de Monitoramento de IA e Recursos do Sistema

> Acompanhe o que os assistentes de IA estão fazendo, quanto consomem e se o sistema está ficando pesado.
> Veja o consumo de mensagens/tokens, gastos estimados, memória usada e alertas se algum robô entrar em loop.

Nome técnico do projeto: **AI Agent & JVM Memory Monitor**.

> **Versão revisada (04/12/2026).** Esta versão reflete o projeto **efetivamente gerado, compilado e testado**: o código abaixo é exatamente o que está nas pastas do projeto. As correções em relação à especificação original estão em [Histórico de ajustes](#histórico-de-ajustes-em-relação-à-especificação-original), e os roteiros de apresentação em [Demonstração](#demonstração).

## Objetivo

Gerar localmente os **3 projetos** integrados para observar **fluxos agênticos**, **consumo de tokens/custo** e **uso de memória da JVM** em aplicações Java com IA:

1. **`order-agent-service`** (porta `8080`): microserviço de exemplo com **Spring Boot 4.2**, **Java 21** e **Spring AI 2.1**, usando um **modelo local via Ollama** (`qwen2.5-coder:3b` por padrão). Tem ferramentas (`@Tool`), memória conversacional por sessão e um `CallAdvisor` que captura cada iteração do loop agêntico, o tamanho do histórico/contexto, o uso de Heap da JVM e os _tokens_ consumidos.
2. **`ai-analyzer-api`** (porta `8081`): API em **Spring Boot 4.2** que recebe telemetria via `POST /api/telemetry`, persiste em banco (H2 para desenvolvimento local, facilmente trocável para PostgreSQL), executa regras de detecção de anomalias (`LOOP_RISK`, `MEMORY_PRESSURE`, `CONTEXT_BLOAT`) e expõe `GET /api/dashboard`.
3. **`ai-monitor-ui`** (porta `4200`): dashboard em **Angular 22** (_standalone components_, _Signals_ e `provideZonelessChangeDetection()`) que consulta `/api/dashboard` a cada 5 segundos (via proxy do `ng serve`) e exibe KPIs, **gráficos**, alertas, resumo por `traceId` e eventos recentes.

Além disso, a pasta **`demo/`** traz dois scripts PowerShell para apresentação: telemetria simulada (não precisa de LLM) e execuções reais do agente.

### Versões validadas

| Ferramenta | Versão |
|---|---|
| Java | Temurin 21 |
| Maven | 3.9 |
| Spring Boot | 4.2.0 |
| Spring AI | 2.1.0 |
| Node.js / npm | 24 / 11 |
| Angular | 22.3 |
| Ollama | modelo `qwen2.5-coder:3b` (com suporte a _tools_) |

---

## Instruções para o Agente Local (Antigravity)

- Crie uma pasta raiz chamada `java-ai-observability-suite` com as subpastas:
  - `order-agent-service`
  - `ai-analyzer-api`
  - `ai-monitor-ui`
  - `demo`
- Gere **todos** os arquivos listados abaixo, exatamente como estão.
- `ai-monitor-ui`: crie o projeto com o Angular CLI e depois **substitua/adicione** os arquivos de `src/app` e a configuração de proxy:
  ```bash
  npx @angular/cli@22 new ai-monitor-ui --defaults --skip-git --style=css --ssr=false --zoneless --ai-config=none
  ```
  Remova `src/app/app.routes.ts` (não é usado).
- Mantenha o envio de telemetria no `order-agent-service` **assíncrono** (`CompletableFuture.runAsync`) e resiliente a falhas caso a `ai-analyzer-api` esteja offline.
- Mantenha o CORS em `ai-analyzer-api` para `http://localhost:4200` (útil para clientes fora do proxy), mas a UI chama a API pelo proxy do `ng serve`.
- Nos `pom.xml`, os namespaces XML devem ser URLs simples (**não** no formato de link markdown `[url](url)`).

### Estrutura final

```text
java-ai-observability-suite/
├── JVM-Memory-Monitor-AI.md          (este documento)
├── demo/
│   ├── demo-telemetria.ps1           (telemetria simulada - todos os alertas)
│   └── demo-agente-real.ps1          (execuções reais com Ollama)
├── order-agent-service/
├── ai-analyzer-api/
└── ai-monitor-ui/
```

---

## Histórico de ajustes em relação à especificação original

| # | Onde | Problema | Ajuste |
|---|---|---|---|
| 1 | `pom.xml` (ambos) | Namespaces XML estavam como link markdown (`[http://...](http://...)`) → POM inválido | URLs simples |
| 2 | `app.ts` | Erro de digitação `signal<DashboardData null \|>` | `signal<DashboardData \| null>` |
| 3 | `app.spec.ts` | Teste gerado pelo `ng new` esperava "Hello, ai-monitor-ui" e não fornecia `HttpClient` | Teste atualizado com `provideHttpClient()` / `provideHttpClientTesting()` |
| 4 | Maven | `PKIX path building failed` ao baixar dependências (antivírus/proxy inspecionando HTTPS) | `.mvn/jvm.config` com `-Djavax.net.ssl.trustStoreType=Windows-ROOT` (usa os certificados do Windows) |
| 5 | UI | "Não foi possível conectar à API de análise (porta 8081)" dependia de CORS/origem exata | **Proxy do `ng serve`** (`proxy.conf.json`) e URL relativa `/api/dashboard` |
| 6 | `order-agent-service` | Spec exigia `OPENAI_API_KEY` | Troca para **Ollama** (`spring-ai-starter-model-ollama`), modelo configurável por `OLLAMA_MODEL` |
| 7 | `order-agent-service` | Com a execução de tools interna do ChatModel, o advisor só via **uma** chamada por pergunta (o loop ficava invisível) | `ToolCallingAdvisor` executa o loop LLM → tool → LLM na cadeia de advisors; a telemetria registra **cada iteração** |
| 8 | `order-agent-service` | `qwen2.5-coder:3b` às vezes "escreve" a chamada da tool como texto JSON, em vez de usar o formato nativo → nenhuma tool executava | `TextToolCallAdapterAdvisor` converte esse JSON em tool calls reais (só para tools registradas) |
| 9 | `order-agent-service` | O modelo pequeno repetia a mesma tool e terminava com resposta vazia | Prompt de sistema mais firme ("chame cada ferramenta no máximo uma vez...") |
| 10 | `order-agent-service` | Sem histórico, `CONTEXT_BLOAT` nunca acontecia de verdade | **Memória conversacional por `sessionId`** (`MessageChatMemoryAdvisor`, janela de 40 mensagens) + `DELETE /api/agent/session/{id}` |
| 11 | `order-agent-service` | Faltava um cenário natural de cadeia de tools | Nova tool `listCustomerOrders` (listar → consultar → reembolsar) |
| 12 | `order-agent-service` | `Map.of(..., answer)` lançava NPE (HTTP 500) quando o modelo devolvia conteúdo nulo | Resposta nula vira `""` |
| 13 | `ai-monitor-ui` | Só KPIs e tabelas | **6 gráficos** SVG (componentes próprios, sem biblioteca) |
| 14 | `ai-monitor-ui` | Layout transbordava em telas estreitas (KPIs com mínimo de 200px, topo sem quebra) | Grid responsivo, `flex-wrap`, tabelas com rolagem própria |

---

## 1. Projeto `order-agent-service` (Porta `8080`)

### Estrutura de arquivos

```text
order-agent-service/
├── pom.xml
├── .mvn/
│   └── jvm.config
└── src/main/
    ├── resources/
    │   └── application.yml
    └── java/com/portfolio/agent/
        ├── OrderAgentApplication.java
        ├── api/
        │   └── AgentController.java
        ├── telemetry/
        │   ├── AgentTelemetryAdvisor.java
        │   └── TextToolCallAdapterAdvisor.java
        └── tools/
            └── OrderTools.java
```

### Cadeia de advisors (ordem de execução)

```text
requisição ─▶ MessageChatMemoryAdvisor   (HIGHEST_PRECEDENCE+100)  injeta o histórico da sessão
            ─▶ ToolCallingAdvisor         (HIGHEST_PRECEDENCE+300)  loop LLM → tool → LLM
               ─▶ AgentTelemetryAdvisor   (LOWEST_PRECEDENCE-10)   mede CADA iteração e envia telemetria
                  ─▶ TextToolCallAdapter  (LOWEST_PRECEDENCE-5)    converte tool call "em texto" em tool call real
                     ─▶ Ollama (ChatModel)
```

Como o `ToolCallingAdvisor` repete a parte interna da cadeia a cada iteração, o `AgentTelemetryAdvisor` envia um evento por chamada ao LLM (`LLM_TOOL_DECISION` quando o modelo pede tools, `LLM_FINAL_RESPONSE` na resposta final), com o número de mensagens no contexto crescendo a cada passo.

### `order-agent-service/pom.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>4.2.0</version>
    </parent>

    <groupId>com.portfolio</groupId>
    <artifactId>order-agent-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>

    <properties>
        <java.version>21</java.version>
        <spring-ai.version>2.1.0</spring-ai.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-starter-model-ollama</artifactId>
        </dependency>
    </dependencies>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.ai</groupId>
                <artifactId>spring-ai-bom</artifactId>
                <version>${spring-ai.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

### `order-agent-service/.mvn/jvm.config`

```text
-Djavax.net.ssl.trustStoreType=Windows-ROOT
```

### `order-agent-service/src/main/resources/application.yml`

```yaml
server:
  port: 8080

spring:
  application:
    name: order-agent-service
  ai:
    ollama:
      base-url: ${OLLAMA_BASE_URL:http://localhost:11434}
      chat:
        model: ${OLLAMA_MODEL:qwen2.5-coder:3b}
        options:
          model: ${OLLAMA_MODEL:qwen2.5-coder:3b}
          temperature: 0.1

analyzer:
  url: http://localhost:8081/api/telemetry
```

### `order-agent-service/src/main/java/com/portfolio/agent/OrderAgentApplication.java`

```java
package com.portfolio.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class OrderAgentApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderAgentApplication.class, args);
    }
}
```

### `order-agent-service/src/main/java/com/portfolio/agent/tools/OrderTools.java`

```java
package com.portfolio.agent.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class OrderTools {

    @Tool(description = "Consulta o status atual de um pedido pelo código")
    public String checkOrderStatus(@ToolParam(description = "Código do pedido, ex: PED-101") String orderId) {
        Map<String, String> db = Map.of(
            "PED-101", "EM_TRANSPORTE - Previsão de entrega hoje às 18h",
            "PED-102", "AGUARDANDO_PAGAMENTO",
            "PED-103", "CANCELADO_POR_ESTOQUE"
        );
        return db.getOrDefault(orderId.toUpperCase(), "PEDIDO_NAO_ENCONTRADO");
    }

    @Tool(description = "Lista os códigos dos pedidos de um cliente. Use antes de consultar os pedidos quando o usuário informar apenas o cliente.")
    public String listCustomerOrders(@ToolParam(description = "Código do cliente, ex: CLI-01") String customerId) {
        Map<String, String> clientes = Map.of(
            "CLI-01", "PED-101, PED-102, PED-103",
            "CLI-02", "PED-102",
            "CLI-03", "PED-103"
        );
        return clientes.getOrDefault(customerId.toUpperCase(), "CLIENTE_NAO_ENCONTRADO");
    }

    @Tool(description = "Calcula valor de reembolso para pedidos cancelados")
    public String calculateRefund(@ToolParam(description = "Código do pedido") String orderId) {
        if ("PED-103".equalsIgnoreCase(orderId)) {
            return "Reembolso integral aprovado: R$ 249,90 (estorno em até 2 dias úteis).";
        }
        return "Pedido não elegível para reembolso automático.";
    }
}
```

### `order-agent-service/src/main/java/com/portfolio/agent/telemetry/AgentTelemetryAdvisor.java`

```java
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
```

### `order-agent-service/src/main/java/com/portfolio/agent/telemetry/TextToolCallAdapterAdvisor.java`

```java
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
```

### `order-agent-service/src/main/java/com/portfolio/agent/api/AgentController.java`

```java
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
```

### Endpoints

| Método | Rota | Descrição |
|---|---|---|
| `POST` | `/api/agent/ask` | Corpo `{"sessionId": "...", "question": "..."}` → `{"traceId", "sessionId", "answer"}` |
| `DELETE` | `/api/agent/session/{sessionId}` | Apaga o histórico conversacional da sessão |

---

## 2. Projeto `ai-analyzer-api` (Porta `8081`)

### Estrutura de arquivos

```text
ai-analyzer-api/
├── pom.xml
├── .mvn/
│   └── jvm.config
└── src/main/
    ├── resources/
    │   └── application.yml
    └── java/com/portfolio/analyzer/
        ├── AiAnalyzerApplication.java
        ├── api/
        │   └── AnalyzerController.java
        └── domain/
            ├── AgentEventEntity.java
            └── AgentEventRepository.java
```

### Regras de anomalia

| Alerta | Regra (por `traceId`) |
|---|---|
| `LOOP_RISK` | mais de **3** iterações LLM/tool no mesmo fluxo |
| `MEMORY_PRESSURE` | pico de heap da JVM acima de **80%** do máximo |
| `CONTEXT_BLOAT` | mais de **15** mensagens no prompt em alguma etapa |

### `ai-analyzer-api/pom.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>4.2.0</version>
    </parent>

    <groupId>com.portfolio</groupId>
    <artifactId>ai-analyzer-api</artifactId>
    <version>0.0.1-SNAPSHOT</version>

    <properties>
        <java.version>21</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>com.h2database</groupId>
            <artifactId>h2</artifactId>
            <scope>runtime</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

### `ai-analyzer-api/.mvn/jvm.config`

```text
-Djavax.net.ssl.trustStoreType=Windows-ROOT
```

### `ai-analyzer-api/src/main/resources/application.yml`

```yaml
server:
  port: 8081

spring:
  datasource:
    url: jdbc:h2:mem:analyzerdb;DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
  jpa:
    hibernate:
      ddl-auto: update
```

### `ai-analyzer-api/src/main/java/com/portfolio/analyzer/AiAnalyzerApplication.java`

```java
package com.portfolio.analyzer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AiAnalyzerApplication {
    public static void main(String[] args) {
        SpringApplication.run(AiAnalyzerApplication.class, args);
    }
}
```

### `ai-analyzer-api/src/main/java/com/portfolio/analyzer/domain/AgentEventEntity.java`

```java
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
```

### `ai-analyzer-api/src/main/java/com/portfolio/analyzer/domain/AgentEventRepository.java`

```java
package com.portfolio.analyzer.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AgentEventRepository extends JpaRepository<AgentEventEntity, Long> {
    List<AgentEventEntity> findTop50ByOrderByTimestampDesc();
    List<AgentEventEntity> findByTraceIdOrderByTimestampAsc(String traceId);
}
```

### `ai-analyzer-api/src/main/java/com/portfolio/analyzer/api/AnalyzerController.java`

```java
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
```

---

## 3. Projeto `ai-monitor-ui` (Angular 22 — Porta `4200`)

### Estrutura de arquivos (além do que o `ng new` gera)

```text
ai-monitor-ui/
├── proxy.conf.json
├── angular.json                 (serve.options.proxyConfig)
└── src/app/
    ├── app.config.ts
    ├── app.ts
    ├── app.html
    ├── app.css
    ├── app.spec.ts
    ├── models/
    │   └── dashboard.model.ts
    └── charts/
        ├── chart-utils.ts
        ├── chart.css
        ├── hbar-chart.ts
        └── line-chart.ts
```

O título da aba e o cabeçalho do dashboard usam o nome **"Painel de Monitoramento de IA e Recursos do Sistema"**, e a descrição aparece como subtítulo e como `<meta name="description">`.

### `ai-monitor-ui/src/index.html`

```html
<!doctype html>
<html lang="pt-BR">
<head>
  <meta charset="utf-8">
  <title>Painel de Monitoramento de IA e Recursos do Sistema</title>
  <meta name="description" content="Acompanhe o que os assistentes de IA estão fazendo, quanto consomem e se o sistema está ficando pesado. Veja o consumo de mensagens/tokens, gastos estimados, memória usada e alertas se algum robô entrar em loop.">
  <base href="/">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <link rel="icon" type="image/x-icon" href="favicon.ico">
</head>
<body>
  <app-root></app-root>
</body>
</html>
```

### Gráficos do dashboard

| Gráfico | Tipo | O que mostra | Limite desenhado |
|---|---|---|---|
| Tokens por fluxo | barras horizontais empilhadas | input vs output, top 8 fluxos | — |
| Iterações do loop por fluxo | barras horizontais | chamadas LLM/tool por trace | 3 (`LOOP_RISK`) |
| JVM Heap por etapa | linha + área | % do heap após cada chamada ao LLM | 80% (`MEMORY_PRESSURE`) |
| Mensagens no contexto por etapa | linha + área | tamanho do histórico enviado ao modelo | 15 (`CONTEXT_BLOAT`) |
| Latência por etapa | linha + área | duração de cada chamada ao LLM (ms) | — |
| Alertas por tipo | barras horizontais | quantidade de Loop / Memória / Contexto | — |

Todos têm tooltip ao passar o mouse (trace, etapa, tools, valores). Os gráficos de linha têm cursor vertical (_crosshair_). As cores das séries (azul `#3987e5`, laranja `#d95926`) foram validadas quanto a contraste e daltonismo contra o fundo dos cards (`#1e293b`). O vermelho (`#d03b3b`) é reservado para limites/alertas e sempre aparece com ⚠ e texto. Os gráficos por etapa usam os 50 eventos mais recentes devolvidos por `/api/dashboard`.

### `ai-monitor-ui/angular.json` (trecho — alvo `serve`)

```json
"serve": {
  "builder": "@angular/build:dev-server",
  "options": {
    "proxyConfig": "proxy.conf.json"
  },
  "configurations": {
    "production": { "buildTarget": "ai-monitor-ui:build:production" },
    "development": { "buildTarget": "ai-monitor-ui:build:development" }
  },
  "defaultConfiguration": "development"
}
```

### `ai-monitor-ui/proxy.conf.json`

```json
{
  "/api": {
    "target": "http://localhost:8081",
    "secure": false,
    "changeOrigin": true
  }
}
```

### `ai-monitor-ui/src/app/app.config.ts`

```typescript
import { ApplicationConfig, provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';

export const appConfig: ApplicationConfig = {
  providers: [
    provideZonelessChangeDetection(),
    provideHttpClient()
  ]
};
```

### `ai-monitor-ui/src/app/models/dashboard.model.ts`

```typescript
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
```

### `ai-monitor-ui/src/app/app.ts`

```typescript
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
```

### `ai-monitor-ui/src/app/app.html`

```html
<div class="container">
  <header class="topbar">
    <div>
      <h1>Painel de Monitoramento de IA e Recursos do Sistema</h1>
      <p class="subtitle">
        Acompanhe o que os assistentes de IA estão fazendo, quanto consomem e se o sistema está ficando pesado.
        Veja o consumo de mensagens/tokens, gastos estimados, memória usada e alertas se algum robô entrar em loop.
      </p>
    </div>
    <button (click)="fetchMetrics()" class="btn-refresh">Atualizar Agora</button>
  </header>

  @if (error()) {
    <div class="banner-error">{{ error() }}</div>
  }

  @if (data(); as d) {
    <section class="kpi-grid">
      <div class="card">
        <span class="label">Fluxos Agênticos</span>
        <strong class="value">{{ d.totalFlows }}</strong>
      </div>
      <div class="card">
        <span class="label">Total de Tokens</span>
        <strong class="value">{{ totalTokens() | number }}</strong>
        <small>In: {{ d.totalInputTokens | number }} | Out: {{ d.totalOutputTokens | number }}</small>
      </div>
      <div class="card">
        <span class="label">Custo Estimado (USD)</span>
        <strong class="value">${{ d.estimatedCostUsd | number:'1.4-4' }}</strong>
      </div>
      <div class="card">
        <span class="label">Pico JVM Heap</span>
        <strong class="value" [class.danger]="d.maxHeapUsagePercent > 80">
          {{ d.maxHeapUsagePercent | number:'1.1-1' }}%
        </strong>
      </div>
      <div class="card">
        <span class="label">Latência Média / Etapa</span>
        <strong class="value">{{ d.avgLatencyMs | number:'1.0-0' }} ms</strong>
      </div>
    </section>

    <section class="chart-grid">
      <div class="panel chart-card">
        <h3>Tokens por fluxo</h3>
        <p class="chart-sub">Input vs output, top 8 fluxos recentes</p>
        <app-hbar-chart [series]="tokenSeries" [rows]="tokensByTrace()"
                        ariaLabel="Tokens de input e output por fluxo agêntico" />
      </div>

      <div class="panel chart-card">
        <h3>Iterações do loop por fluxo</h3>
        <p class="chart-sub">Chamadas LLM/tool por trace; acima de 3 gera LOOP_RISK</p>
        <app-hbar-chart [series]="iterationSeries" [rows]="iterationsByTrace()" [format]="int"
                        [threshold]="{ value: 3, label: 'LOOP_RISK > 3' }"
                        ariaLabel="Iterações do loop agêntico por fluxo" />
      </div>

      <div class="panel chart-card">
        <h3>JVM Heap por etapa</h3>
        <p class="chart-sub">% do heap máximo usado após cada chamada ao LLM</p>
        <app-line-chart [points]="heapSeries()" seriesLabel="Heap usado" unit="%" tickUnit="%"
                        [fixedMax]="100" [format]="pct1"
                        [threshold]="{ value: 80, label: 'MEMORY_PRESSURE > 80%' }"
                        ariaLabel="Uso de heap da JVM por etapa" />
      </div>

      <div class="panel chart-card">
        <h3>Mensagens no contexto por etapa</h3>
        <p class="chart-sub">Tamanho do histórico enviado ao modelo</p>
        <app-line-chart [points]="contextSeries()" seriesLabel="Mensagens" [format]="int"
                        [threshold]="{ value: 15, label: 'CONTEXT_BLOAT > 15' }"
                        ariaLabel="Mensagens no contexto por etapa" />
      </div>

      <div class="panel chart-card">
        <h3>Latência por etapa</h3>
        <p class="chart-sub">Duração de cada chamada ao LLM</p>
        <app-line-chart [points]="latencySeries()" seriesLabel="Duração" unit=" ms" [format]="int"
                        ariaLabel="Latência de cada chamada ao LLM" />
      </div>

      <div class="panel chart-card">
        <h3>Alertas por tipo</h3>
        <p class="chart-sub">Anomalias detectadas pela ai-analyzer-api</p>
        <app-hbar-chart [series]="alertSeries" [rows]="alertsByType()" [format]="int"
                        ariaLabel="Quantidade de alertas por tipo" />
      </div>
    </section>

    <section class="panel">
      <h2>Diagnóstico e Alertas ({{ d.alerts.length }})</h2>
      @if (d.alerts.length === 0) {
        <p class="empty">Nenhuma anomalia de loop, memória ou contexto detectada.</p>
      } @else {
        <ul class="alert-list">
          @for (alert of d.alerts; track alert.traceId + alert.type) {
            <li class="alert-item">
              <span class="badge">{{ alert.type }}</span>
              <span><strong>Trace:</strong> {{ alert.traceId | slice:0:8 }}... — {{ alert.message }}</span>
            </li>
          }
        </ul>
      }
    </section>

    <section class="panel">
      <h2>Análise por Fluxo Agêntico (Trace)</h2>
      <table>
        <thead>
          <tr>
            <th>Trace ID</th>
            <th>Iterações Loop</th>
            <th>Tools Acionadas</th>
            <th>Tokens</th>
            <th>Latência Total</th>
            <th>Pico Heap</th>
          </tr>
        </thead>
        <tbody>
          @for (t of d.traces; track t.traceId) {
            <tr>
              <td><code>{{ t.traceId | slice:0:12 }}...</code></td>
              <td>{{ t.iterations }}</td>
              <td>{{ t.toolsExecuted.length ? t.toolsExecuted.join(' -> ') : 'Nenhuma' }}</td>
              <td>{{ t.totalTokens | number }}</td>
              <td>{{ t.totalLatencyMs }} ms</td>
              <td>
                <div class="progress-bar">
                  <div class="fill" [style.width.%]="t.peakHeapPercent" [class.high]="t.peakHeapPercent > 80"></div>
                </div>
                <small>{{ t.peakHeapPercent | number:'1.1-1' }}%</small>
              </td>
            </tr>
          }
        </tbody>
      </table>
    </section>

    <section class="panel">
      <h2>Eventos de Telemetria Recentes</h2>
      <table>
        <thead>
          <tr>
            <th>Horário</th>
            <th>Etapa</th>
            <th>Msgs Contexto</th>
            <th>Tokens (In/Out)</th>
            <th>Heap Usado</th>
            <th>Duração</th>
          </tr>
        </thead>
        <tbody>
          @for (ev of d.recentEvents; track ev.id) {
            <tr>
              <td>{{ ev.timestamp | date:'HH:mm:ss' }}</td>
              <td>{{ ev.stepType }}</td>
              <td>{{ ev.contextMessagesCount }}</td>
              <td>{{ ev.inputTokens }} / {{ ev.outputTokens }}</td>
              <td>{{ formatMb(ev.heapUsedBytes) }}</td>
              <td>{{ ev.durationMs }} ms</td>
            </tr>
          }
        </tbody>
      </table>
    </section>
  }
</div>
```

### `ai-monitor-ui/src/app/app.css`

```css
:host {
  /* tokens dos graficos (paleta validada contra a superficie dos cards #1e293b) */
  --surface: #1e293b;
  --tooltip-bg: #0f172a;
  --border: rgba(255, 255, 255, 0.10);
  --grid: #2b3a50;
  --axis: #475569;
  --text-primary: #f1f5f9;
  --text-secondary: #cbd5e1;
  --text-muted: #94a3b8;
  --series-1: #3987e5;
  --series-2: #d95926;
  --status-critical: #d03b3b;

  font-family: system-ui, -apple-system, sans-serif;
  background: #0f172a;
  color: #e2e8f0;
  display: block;
  min-height: 100vh;
}
.container { max-width: 1200px; margin: 0 auto; padding: 24px; }
.topbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 24px; }
.subtitle { color: #94a3b8; margin: 4px 0 0; max-width: 760px; line-height: 1.5; }
.btn-refresh {
  background: #3b82f6; color: #fff; border: none; padding: 10px 16px;
  border-radius: 8px; cursor: pointer; font-weight: 600;
}
.kpi-grid {
  display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 16px; margin-bottom: 24px;
}
.card, .panel {
  background: #1e293b; border: 1px solid #334155; border-radius: 12px; padding: 16px;
}
.panel { margin-bottom: 20px; }
.label { font-size: 0.85rem; color: #94a3b8; display: block; }
.value { font-size: 1.75rem; display: block; margin: 6px 0; }
.value.danger { color: #f87171; }
table { width: 100%; border-collapse: collapse; margin-top: 12px; font-size: 0.9rem; }
th, td { text-align: left; padding: 10px; border-bottom: 1px solid #334155; }
th { color: #94a3b8; }
.alert-list { list-style: none; padding: 0; margin: 12px 0 0; }
.alert-item {
  background: rgba(239, 68, 68, 0.15); border-left: 4px solid #ef4444;
  padding: 10px 14px; border-radius: 6px; margin-bottom: 8px;
}
.badge {
  background: #ef4444; color: #fff; padding: 2px 8px; border-radius: 4px;
  font-size: 0.75rem; font-weight: bold; margin-right: 10px;
}
.progress-bar { background: #334155; height: 8px; border-radius: 4px; width: 100px; overflow: hidden; }
.fill { background: #22c55e; height: 100%; }
.fill.high { background: #ef4444; }
.chart-grid {
  display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 460px), 1fr));
  gap: 16px; margin-bottom: 20px;
}
.chart-grid .panel { margin-bottom: 0; }
.chart-card { min-width: 0; padding-bottom: 12px; }
.chart-card h3 { margin: 0; font-size: 1rem; font-weight: 600; }
.chart-sub { margin: 2px 0 20px; font-size: 0.8rem; color: #94a3b8; }
app-hbar-chart { margin-top: 16px; }

/* responsivo: sem rolagem horizontal da pagina em telas estreitas */
.topbar { flex-wrap: wrap; gap: 12px; }
.kpi-grid { grid-template-columns: repeat(auto-fit, minmax(min(100%, 170px), 1fr)); }
.panel:has(table) { overflow-x: auto; }
@media (max-width: 600px) {
  .container { padding: 16px; }
  h1 { font-size: 1.5rem; }
}
.banner-error { background: #7f1d1d; padding: 12px; border-radius: 8px; margin-bottom: 16px; }
```

### `ai-monitor-ui/src/app/app.spec.ts`

```typescript
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should render title', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('h1')?.textContent).toContain('Painel de Monitoramento de IA e Recursos do Sistema');
  });
});
```

### `ai-monitor-ui/src/app/charts/chart-utils.ts`

```typescript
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
```

### `ai-monitor-ui/src/app/charts/hbar-chart.ts`

```typescript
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
```

### `ai-monitor-ui/src/app/charts/line-chart.ts`

```typescript
import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { compact, hostWidth, niceScale } from './chart-utils';
import { Threshold } from './hbar-chart';

export interface LinePoint { x: string; y: number; detail?: string; }

/**
 * Serie unica ao longo das etapas: linha 2px, area com 10% de opacidade, marcador final com anel,
 * valor rotulado so na ponta, linha de limite opcional e crosshair + tooltip no hover.
 */
@Component({
  selector: 'app-line-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (threshold(); as th) {
      <ul class="legend">
        <li><span class="key-line"></span>⚠ Limite: {{ th.label }}</li>
      </ul>
    }
    @if (points().length === 0) {
      <p class="empty">Sem dados ainda.</p>
    } @else {
      <div class="plot">
        <svg [attr.width]="width()" [attr.height]="H" role="img" [attr.aria-label]="ariaLabel()"
             (mousemove)="onMove($event)" (mouseleave)="hover.set(-1)">
          @for (t of scale().ticks; track t) {
            <line class="grid" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(t)" [attr.y2]="y(t)" />
            <text class="tick" [attr.x]="padL - 8" [attr.y]="y(t) + 4" text-anchor="end">{{ tick(t) }}{{ tickUnit() }}</text>
          }
          <line class="axis" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(0)" [attr.y2]="y(0)" />

          <path class="area" [attr.d]="areaPath()" [attr.fill]="color()" />
          <path class="line" [attr.d]="linePath()" [attr.stroke]="color()" />

          @if (threshold(); as th) {
            <!-- o rotulo do limite fica na legenda acima do grafico, sem disputar espaco com os dados -->
            <line class="threshold" [attr.x1]="padL" [attr.x2]="width() - padR" [attr.y1]="y(th.value)" [attr.y2]="y(th.value)" />
          }

          <!-- pontos acima do limite: marcador critico (o rotulo do limite da o significado) -->
          @for (p of coords(); track $index) {
            @if (p.over) {
              <circle class="dot" [attr.cx]="p.cx" [attr.cy]="p.cy" r="4" fill="var(--status-critical)" />
            }
          }

          <!-- ponta: marcador + valor -->
          @if (coords().at(-1); as last) {
            <circle class="dot" [attr.cx]="last.cx" [attr.cy]="last.cy" r="4" [attr.fill]="color()" />
            <text class="value" [attr.x]="last.cx + 8" [attr.y]="last.cy + 4">{{ fmt(last.y) }}{{ unit() }}</text>
          }

          <text class="tick" [attr.x]="padL" [attr.y]="H - 4">{{ points()[0].x }}</text>
          <text class="tick" [attr.x]="width() - padR" [attr.y]="H - 4" text-anchor="end">{{ points().at(-1)!.x }}</text>

          @if (hover() >= 0 && coords()[hover()]; as h) {
            <line class="crosshair" [attr.x1]="h.cx" [attr.x2]="h.cx" [attr.y1]="padT" [attr.y2]="y(0)" />
            <circle class="dot" [attr.cx]="h.cx" [attr.cy]="h.cy" r="5" [attr.fill]="h.over ? 'var(--status-critical)' : color()" />
          }
        </svg>
        @if (hover() >= 0 && coords()[hover()]; as h) {
          <div class="tooltip" [style.left.px]="tooltipLeft(h.cx)" [style.top.px]="padT">
            <strong>{{ h.x }}</strong>
            <div class="tt-row"><span>{{ seriesLabel() }}</span><b>{{ fmt(h.y) }}{{ unit() }}</b></div>
            @if (h.detail) { <div class="tt-detail">{{ h.detail }}</div> }
            @if (h.over) { <div class="tt-detail warn">⚠ acima do limite</div> }
          </div>
        }
      </div>
    }
  `,
  styleUrl: './chart.css'
})
export class LineChart {
  points = input.required<LinePoint[]>();
  color = input<string>('var(--series-1)');
  seriesLabel = input<string>('Valor');
  unit = input<string>('');
  tickUnit = input<string>('');
  fixedMax = input<number | null>(null);
  threshold = input<Threshold | null>(null);
  ariaLabel = input<string>('');
  format = input<(n: number) => string>(compact);

  readonly H = 190;
  readonly padL = 52;
  readonly padR = 64;
  readonly padT = 16;
  private readonly padB = 24;

  width = hostWidth();
  hover = signal(-1);

  scale = computed(() => {
    if (this.fixedMax() != null) return niceScale(this.fixedMax()!);
    const max = Math.max(0, ...this.points().map(p => p.y));
    return niceScale(Math.max(max, (this.threshold()?.value ?? 0) * 1.2));
  });

  y = (v: number) => this.padT + (1 - v / this.scale().max) * (this.H - this.padT - this.padB);

  private step = computed(() => {
    const n = this.points().length;
    return n > 1 ? (this.width() - this.padL - this.padR) / (n - 1) : 0;
  });

  coords = computed(() => {
    const th = this.threshold()?.value;
    const n = this.points().length;
    return this.points().map((p, i) => ({
      ...p,
      cx: n > 1 ? this.padL + i * this.step() : (this.padL + this.width() - this.padR) / 2,
      cy: this.y(p.y),
      over: th != null && p.y > th
    }));
  });

  linePath = computed(() => this.coords().map((c, i) => `${i ? 'L' : 'M'}${c.cx},${c.cy}`).join(''));
  areaPath = computed(() => {
    const c = this.coords();
    if (!c.length) return '';
    return `${this.linePath()}L${c.at(-1)!.cx},${this.y(0)}L${c[0].cx},${this.y(0)}Z`;
  });

  fmt = (n: number) => this.format()(n);
  /** Ticks sempre numeros redondos (0 / 50 / 100, 0 / 5.000 / 10.000), sem casas decimais. */
  tick = (n: number) => compact(n);

  onMove(ev: MouseEvent) {
    const rect = (ev.currentTarget as SVGElement).getBoundingClientRect();
    const mx = ev.clientX - rect.left;
    const n = this.points().length;
    const i = n > 1 ? Math.round((mx - this.padL) / this.step()) : 0;
    this.hover.set(Math.max(0, Math.min(n - 1, i)));
  }

  tooltipLeft(cx: number): number {
    return cx > this.width() / 2 ? cx - 200 : cx + 12;
  }
}
```

### `ai-monitor-ui/src/app/charts/chart.css`

```css
:host { display: block; position: relative; min-width: 0; }

.plot { position: relative; }
svg { display: block; overflow: visible; font-family: inherit; }

.grid { stroke: var(--grid); stroke-width: 1; }
.axis { stroke: var(--axis); stroke-width: 1; }
.tick { fill: var(--text-muted); font-size: 11px; font-variant-numeric: tabular-nums; }
.row-label { fill: var(--text-secondary); font-size: 12px; font-family: ui-monospace, Consolas, monospace; }
.value { fill: var(--text-primary); font-size: 12px; font-weight: 600; }

.line { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
.area { opacity: 0.1; }
.dot { stroke: var(--surface); stroke-width: 2; }
.crosshair { stroke: var(--text-muted); stroke-width: 1; }

.threshold { stroke: var(--status-critical); stroke-width: 1; }
.th-text { fill: var(--text-secondary); font-size: 11px; }
.th-label {
  position: absolute; top: -20px; transform: translateX(-50%);
  font-size: 11px; color: var(--text-secondary); white-space: nowrap; pointer-events: none;
}

.hit { fill: transparent; }
.hit.on { fill: rgba(255, 255, 255, 0.04); }

.legend { display: flex; gap: 16px; list-style: none; margin: 0 0 12px; padding: 0; font-size: 12px; color: var(--text-secondary); }
.legend li { display: flex; align-items: center; gap: 6px; }
.key-line { width: 14px; height: 0; border-top: 1px solid var(--status-critical); display: inline-block; }
.swatch { width: 10px; height: 10px; border-radius: 3px; display: inline-block; flex: none; }

.tooltip {
  position: absolute; z-index: 5; min-width: 170px; max-width: 220px; pointer-events: none;
  background: var(--tooltip-bg); border: 1px solid var(--border); border-radius: 8px;
  padding: 8px 10px; font-size: 12px; color: var(--text-primary);
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.35);
}
.tooltip strong { display: block; margin-bottom: 4px; font-family: ui-monospace, Consolas, monospace; font-weight: 600; }
.tt-row { display: flex; align-items: center; gap: 6px; color: var(--text-secondary); }
.tt-row b { margin-left: auto; color: var(--text-primary); font-variant-numeric: tabular-nums; }
.tt-row.total { border-top: 1px solid var(--border); margin-top: 4px; padding-top: 4px; }
.tt-detail { color: var(--text-muted); margin-top: 4px; word-break: break-word; }
.tt-detail.warn { color: var(--text-secondary); }

.empty { color: var(--text-muted); font-size: 0.9rem; margin: 24px 0; }
```

---

## Execução Local

Pré-requisitos: Java 21, Maven 3.9+, Node.js 24+ e Ollama com o modelo baixado:

```powershell
ollama pull qwen2.5-coder:3b
```

Abra **um terminal para cada serviço**, a partir da pasta `java-ai-observability-suite`:

1. `ai-analyzer-api`:
   ```powershell
   cd ai-analyzer-api
   mvn spring-boot:run
   ```
2. `order-agent-service` (usa o Ollama em `http://localhost:11434`):
   ```powershell
   cd order-agent-service
   mvn spring-boot:run
   ```
   Para usar outro modelo ou outro host:
   ```powershell
   $env:OLLAMA_MODEL = "qwen2.5:3b"
   $env:OLLAMA_BASE_URL = "http://localhost:11434"
   mvn spring-boot:run
   ```
3. `ai-monitor-ui`:
   ```powershell
   cd ai-monitor-ui
   npm install
   npx ng serve
   ```
   Abra **http://localhost:4200**.
4. Teste um fluxo multi-tool:
   ```powershell
   curl.exe -X POST http://localhost:8080/api/agent/ask `
     -H "Content-Type: application/json" `
     -d '{\"sessionId\":\"cliente-01\",\"question\":\"Verifique o pedido PED-103 e, se estiver cancelado, calcule o reembolso.\"}'
   ```
   Em bash:
   ```bash
   curl -X POST http://localhost:8080/api/agent/ask \
     -H "Content-Type: application/json" \
     -d '{"sessionId":"cliente-01","question":"Verifique o pedido PED-103 e, se estiver cancelado, calcule o reembolso."}'
   ```

Testes da UI: `npx ng test --watch=false`.

---

## Demonstração

Dois roteiros, na pasta `demo/`. Rode a partir de `java-ai-observability-suite`, com a `ai-analyzer-api` e a `ai-monitor-ui` no ar, e acompanhe em http://localhost:4200 (atualiza a cada 5 s).

> O H2 é **em memória**: cada execução **soma** fluxos aos existentes. Para começar uma apresentação do zero, reinicie a `ai-analyzer-api`.

### A) Telemetria simulada — `demo/demo-telemetria.ps1`

Não precisa de LLM nem do `order-agent-service`. Envia para `POST /api/telemetry` eventos no mesmo formato do `AgentTelemetryAdvisor`, em 6 cenários que cobrem **todos** os alertas:

| # | Cenário | Iterações | Alerta esperado |
|---|---|---|---|
| 1 | Fluxo saudável (PED-101) | 2 | nenhum |
| 2 | Multi-tool (PED-103: status → reembolso) | 3 | nenhum |
| 3 | Agente repetindo a mesma tool | 7 | `LOOP_RISK` |
| 4 | Heap subindo até 92% | 3 | `MEMORY_PRESSURE` |
| 5 | Histórico com 22 mensagens | 2 | `CONTEXT_BLOAT` |
| 6 | Tempestade (tudo junto) | 6 | os três |

```powershell
powershell -ExecutionPolicy Bypass -File .\demo\demo-telemetria.ps1              # 6 cenários
powershell -ExecutionPolicy Bypass -File .\demo\demo-telemetria.ps1 -Pausa 1500  # mais devagar, para ver o painel mudando
powershell -ExecutionPolicy Bypass -File .\demo\demo-telemetria.ps1 -Continuo    # + um fluxo aleatório a cada 5 s (Ctrl+C para parar)
```

Resultado de referência (banco vazio): 6 fluxos, ~67 mil tokens, 6 alertas.

### `demo/demo-telemetria.ps1`

```powershell
<#
.SYNOPSIS
  Demonstracao do AI Agent & JVM Memory Monitor sem precisar de chave da OpenAI.

.DESCRIPTION
  Envia telemetria simulada (no mesmo formato que o AgentTelemetryAdvisor do
  order-agent-service envia) para POST /api/telemetry da ai-analyzer-api.
  Cada cenario representa um fluxo agentico (traceId) e foi montado para
  acionar uma regra especifica do painel "Diagnostico e Alertas":

    1. Fluxo saudavel           -> 2 iteracoes, sem alertas
    2. Fluxo multi-tool         -> 3 iteracoes (PED-103: status + reembolso), sem alertas
    3. LOOP_RISK                -> 7 iteracoes repetindo a mesma tool
    4. MEMORY_PRESSURE          -> heap da JVM sobe ate ~92%
    5. CONTEXT_BLOAT            -> historico cresce ate 22 mensagens no prompt
    6. Tempestade (combinado)   -> os tres alertas no mesmo trace

.PARAMETER Url
  Endpoint de telemetria da ai-analyzer-api.

.PARAMETER Pausa
  Milissegundos entre cada etapa enviada (para ver o painel se atualizando).

.PARAMETER Continuo
  Depois dos cenarios, continua gerando fluxos aleatorios a cada 5 s (Ctrl+C para parar).

.EXAMPLE
  .\demo\demo-telemetria.ps1
  .\demo\demo-telemetria.ps1 -Pausa 1500
  .\demo\demo-telemetria.ps1 -Continuo
#>
param(
    [string]$Url = "http://localhost:8081/api/telemetry",
    [int]$Pausa = 400,
    [switch]$Continuo
)

$ErrorActionPreference = "Stop"
$HeapMax = 1024MB

function Send-Step {
    param(
        [string]$TraceId,
        [string]$SessionId,
        [string[]]$Tools,
        [int]$ContextMsgs,
        [int]$InTokens,
        [int]$OutTokens,
        [int]$DurationMs,
        [double]$HeapPct
    )
    $stepType = if ($Tools -and $Tools.Count -gt 0) { "LLM_TOOL_DECISION" } else { "LLM_FINAL_RESPONSE" }
    $body = [ordered]@{
        traceId              = $TraceId
        sessionId            = $SessionId
        serviceName          = "order-agent-service"
        framework            = "SPRING_AI"
        stepType             = $stepType
        toolNames            = @($Tools | Where-Object { $_ })
        contextMessagesCount = $ContextMsgs
        inputTokens          = $InTokens
        outputTokens         = $OutTokens
        durationMs           = $DurationMs
        heapUsedBytes        = [long]($HeapMax * $HeapPct / 100)
        heapMaxBytes         = [long]$HeapMax
        timestamp            = (Get-Date).ToUniversalTime().ToString("o")
    } | ConvertTo-Json -Compress

    Invoke-RestMethod -Method Post -Uri $Url -ContentType "application/json" -Body $body | Out-Null
    Start-Sleep -Milliseconds $Pausa
}

function Invoke-Scenario {
    param([string]$Nome, [string]$Sessao, [object[]]$Steps)
    $trace = [guid]::NewGuid().ToString()
    Write-Host ("  > {0,-34} trace {1}..." -f $Nome, $trace.Substring(0, 8)) -ForegroundColor Cyan
    foreach ($s in $Steps) {
        Send-Step -TraceId $trace -SessionId $Sessao -Tools $s.t -ContextMsgs $s.c `
                  -InTokens $s.i -OutTokens $s.o -DurationMs $s.d -HeapPct $s.h
    }
}

# --- verifica se a API esta no ar --------------------------------------------
$dashboardUrl = $Url -replace "/telemetry$", "/dashboard"
try { Invoke-RestMethod $dashboardUrl | Out-Null }
catch {
    Write-Host "ai-analyzer-api nao respondeu em $dashboardUrl" -ForegroundColor Red
    Write-Host "Inicie antes: cd ai-analyzer-api ; mvn spring-boot:run" -ForegroundColor Yellow
    exit 1
}

Write-Host "`nEnviando cenarios de demonstracao para $Url`n" -ForegroundColor Green

# 1. Fluxo saudavel: pergunta simples, 1 tool + resposta final
Invoke-Scenario "1. Fluxo saudavel (PED-101)" "cliente-01" @(
    @{ t = @("checkOrderStatus"); c = 2; i = 310; o = 28;  d = 640;  h = 34 },
    @{ t = @();                   c = 4; i = 395; o = 74;  d = 910;  h = 36 }
)

# 2. Multi-tool: exemplo do curl da spec (status -> reembolso -> resposta)
Invoke-Scenario "2. Multi-tool (PED-103 reembolso)" "cliente-02" @(
    @{ t = @("checkOrderStatus"); c = 2; i = 330; o = 30;  d = 700;  h = 41 },
    @{ t = @("calculateRefund");  c = 4; i = 420; o = 32;  d = 680;  h = 44 },
    @{ t = @();                   c = 6; i = 520; o = 96;  d = 1150; h = 47 }
)

# 3. LOOP_RISK: agente fica repetindo a mesma ferramenta (> 3 iteracoes)
$loop = @()
for ($n = 0; $n -lt 6; $n++) {
    $loop += @{ t = @("checkOrderStatus"); c = 2 + 2 * $n; i = 330 + 140 * $n; o = 30; d = 650 + 40 * $n; h = 50 + $n }
}
$loop += @{ t = @(); c = 14; i = 1200; o = 110; d = 1400; h = 57 }
Invoke-Scenario "3. LOOP_RISK (tool repetida)" "cliente-03" $loop

# 4. MEMORY_PRESSURE: respostas grandes enchendo o heap (> 80%)
Invoke-Scenario "4. MEMORY_PRESSURE (heap 92%)" "cliente-04" @(
    @{ t = @("checkOrderStatus"); c = 2; i = 350;  o = 40;  d = 900;  h = 71 },
    @{ t = @("calculateRefund");  c = 4; i = 2800; o = 60;  d = 1800; h = 86 },
    @{ t = @();                   c = 6; i = 4100; o = 650; d = 3200; h = 92 }
)

# 5. CONTEXT_BLOAT: sessao longa sem resumo/limite de memoria (> 15 msgs)
Invoke-Scenario "5. CONTEXT_BLOAT (22 mensagens)" "cliente-05" @(
    @{ t = @("checkOrderStatus"); c = 18; i = 5200; o = 45;  d = 1500; h = 55 },
    @{ t = @();                   c = 22; i = 6400; o = 180; d = 2100; h = 58 }
)

# 6. Tudo junto: loop + heap alto + contexto inchado
$storm = @()
for ($n = 0; $n -lt 5; $n++) {
    $tool = if ($n % 2 -eq 0) { "checkOrderStatus" } else { "calculateRefund" }
    $storm += @{ t = @($tool); c = 12 + 2 * $n; i = 4000 + 900 * $n; o = 50; d = 1200 + 300 * $n; h = 70 + 5 * $n }
}
$storm += @{ t = @(); c = 24; i = 9800; o = 420; d = 4200; h = 95 }
Invoke-Scenario "6. Tempestade (3 alertas)" "cliente-06" $storm

Write-Host "`nPronto! Abra http://localhost:4200 (atualiza a cada 5 s)." -ForegroundColor Green
Write-Host "Esperado: 6 fluxos, alertas LOOP_RISK, MEMORY_PRESSURE e CONTEXT_BLOAT." -ForegroundColor Green

# --- modo continuo: fluxos aleatorios para o painel ficar 'vivo' ------------
if ($Continuo) {
    Write-Host "`nModo continuo: um fluxo aleatorio a cada 5 s (Ctrl+C para parar)`n" -ForegroundColor Yellow
    $tools = @("checkOrderStatus", "calculateRefund")
    $i = 0
    while ($true) {
        $i++
        $iter = Get-Random -Minimum 1 -Maximum 6
        $heapBase = Get-Random -Minimum 30 -Maximum 75
        $steps = @()
        for ($n = 0; $n -lt $iter; $n++) {
            $steps += @{ t = @($tools | Get-Random); c = 2 + 2 * $n; i = (Get-Random -Minimum 300 -Maximum 900) + 250 * $n
                         o = Get-Random -Minimum 20 -Maximum 60; d = Get-Random -Minimum 400 -Maximum 1500; h = $heapBase + 3 * $n }
        }
        $steps += @{ t = @(); c = 2 + 2 * $iter; i = 600 + 300 * $iter; o = Get-Random -Minimum 60 -Maximum 200
                     d = Get-Random -Minimum 700 -Maximum 2000; h = $heapBase + 3 * $iter }
        Invoke-Scenario ("Aleatorio #{0} ({1} iteracoes)" -f $i, ($iter + 1)) ("cliente-r{0}" -f $i) $steps
        Start-Sleep -Seconds 5
    }
}
```

### B) Execuções reais com Ollama — `demo/demo-agente-real.ps1`

Precisa do Ollama e do `order-agent-service` rodando. Envia perguntas reais para `POST /api/agent/ask`; o agente chama as tools e cada iteração aparece no dashboard com tokens, latência e heap **reais**.

| Cenário | O que acontece | Alerta típico |
|---|---|---|
| 1. Perguntas simples (PED-101/102/103) | tool + resposta final (2 iterações) | nenhum |
| 2. Cadeia de tools ("liste os pedidos do CLI-01, consulte e reembolse") | listar → consultar → reembolsar → responder | `LOOP_RISK` (ex.: 6 iterações) |
| 3. Sessão longa (9 perguntas na mesma sessão) | o histórico cresce a cada pergunta | `CONTEXT_BLOAT` (16–18 mensagens) |

```powershell
powershell -ExecutionPolicy Bypass -File .\demo\demo-agente-real.ps1
powershell -ExecutionPolicy Bypass -File .\demo\demo-agente-real.ps1 -PerguntasSessaoLonga 12
```

Observações:
- Modelos pequenos são **não determinísticos**: o número de iterações varia entre execuções, então o `LOOP_RISK` pode não aparecer toda vez.
- Na sessão longa, depois de algumas perguntas o modelo tende a responder a partir do histórico **sem chamar as tools** e a inventar dados (ex.: "PED-103 entregue"). É um bom exemplo, numa apresentação, do problema que o alerta `CONTEXT_BLOAT` existe para apontar.
- `MEMORY_PRESSURE` real raramente aparece: o heap fica em torno de 50% mesmo com `-Xmx64m`, e sem `-Xmx` (heap máximo de vários GB) fica perto de 0%. Para mostrar esse alerta, use o roteiro A.

### `demo/demo-agente-real.ps1`

```powershell
<#
.SYNOPSIS
  Demonstracao com execucoes REAIS do agente (Spring AI + Ollama) aparecendo no dashboard.

.DESCRIPTION
  Envia perguntas reais para POST /api/agent/ask do order-agent-service. O agente usa o
  modelo local do Ollama, chama as tools (@Tool) e o AgentTelemetryAdvisor envia cada
  iteracao do loop agentico (tokens reais, latencia, heap da JVM) para a ai-analyzer-api.

  Cenarios:
    1. Perguntas simples      -> fluxos curtos (tool + resposta final)
    2. Cadeia de tools        -> listar pedidos do cliente -> consultar -> reembolsar (tende a LOOP_RISK)
    3. Sessao longa           -> varias perguntas na mesma sessao; a memoria conversacional
                                 cresce a cada pergunta ate passar de 15 mensagens (CONTEXT_BLOAT)

  MEMORY_PRESSURE depende do heap real da JVM passar de 80%, o que normalmente nao acontece
  neste servico; para esse alerta use demo-telemetria.ps1 (telemetria simulada).

  Modelos pequenos sao nao-deterministicos: o numero de iteracoes pode variar entre execucoes.

.PARAMETER Url
  Endpoint do agente.

.PARAMETER PerguntasSessaoLonga
  Quantas perguntas enviar na sessao longa (cenario 3).

.EXAMPLE
  .\demo\demo-agente-real.ps1
  .\demo\demo-agente-real.ps1 -PerguntasSessaoLonga 12
#>
param(
    [string]$Url = "http://localhost:8080/api/agent/ask",
    [int]$PerguntasSessaoLonga = 9
)

$ErrorActionPreference = "Stop"
$base = $Url -replace "/ask$", ""
$dashboard = "http://localhost:8081/api/dashboard"

function Ask {
    param([string]$Sessao, [string]$Pergunta)
    $json = @{ sessionId = $Sessao; question = $Pergunta } | ConvertTo-Json -Compress
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $sw = [Diagnostics.Stopwatch]::StartNew()
    try {
        # Le a resposta como UTF-8 explicitamente (o PowerShell 5.1 erra os acentos por padrao)
        $resp = Invoke-WebRequest -UseBasicParsing -Method Post -Uri $Url -ContentType "application/json; charset=utf-8" -Body $bytes -TimeoutSec 300
        $r = [Text.Encoding]::UTF8.GetString($resp.RawContentStream.ToArray()) | ConvertFrom-Json
        Write-Host ("    [{0,4:n1}s] trace {1}..." -f $sw.Elapsed.TotalSeconds, $r.traceId.Substring(0, 8)) -ForegroundColor DarkGray -NoNewline
        $answer = ($r.answer -replace "\s+", " ").Trim()
        if ($answer.Length -gt 110) { $answer = $answer.Substring(0, 110) + "..." }
        Write-Host " $answer"
    } catch {
        Write-Host "    erro: $($_.Exception.Message)" -ForegroundColor Red
    }
}

# --- pre-requisitos ----------------------------------------------------------
foreach ($check in @(@{ n = "ai-analyzer-api"; u = $dashboard; cmd = "cd ai-analyzer-api ; mvn spring-boot:run" },
                     @{ n = "Ollama"; u = "http://localhost:11434/api/tags"; cmd = "ollama serve" })) {
    try { Invoke-RestMethod $check.u -TimeoutSec 5 | Out-Null }
    catch { Write-Host "$($check.n) nao respondeu em $($check.u). Inicie: $($check.cmd)" -ForegroundColor Red; exit 1 }
}
try { Invoke-WebRequest -UseBasicParsing -Method Post -Uri $Url -ContentType "application/json" -Body "{}" -TimeoutSec 5 | Out-Null }
catch {
    if (-not $_.Exception.Response) {
        Write-Host "order-agent-service nao respondeu em $Url. Inicie: cd order-agent-service ; mvn spring-boot:run" -ForegroundColor Red; exit 1
    }
}

Write-Host "`nExecucoes reais do agente em $Url (modelo do Ollama)`n" -ForegroundColor Green

# 1. Perguntas simples, cada uma em sua propria sessao
Write-Host "  > 1. Perguntas simples" -ForegroundColor Cyan
Ask "cliente-01" "Qual o status do pedido PED-101?"
Ask "cliente-02" "O pedido PED-102 ja foi pago?"
Ask "cliente-03" "Verifique o pedido PED-103 e, se estiver cancelado, calcule o reembolso."

# 2. Cadeia de tools dependentes: listar -> consultar -> reembolsar -> responder
Write-Host "`n  > 2. Cadeia de tools (tende a LOOP_RISK: mais de 3 iteracoes)" -ForegroundColor Cyan
Ask "cliente-04" "Liste os pedidos do cliente CLI-01, consulte o status de cada um e calcule o reembolso dos que estiverem cancelados."
Ask "cliente-05" "Quais pedidos o cliente CLI-03 tem? Consulte o status e, se algum estiver cancelado, calcule o reembolso."

# 3. Sessao longa: o historico cresce a cada pergunta (CONTEXT_BLOAT acima de 15 mensagens)
Write-Host "`n  > 3. Sessao longa '$("sessao-longa")' ($PerguntasSessaoLonga perguntas, contexto crescendo)" -ForegroundColor Cyan
try { Invoke-RestMethod -Method Delete "$base/session/sessao-longa" | Out-Null } catch {}
$perguntas = @(
    "Ola! Qual o status do pedido PED-101?",
    "E o pedido PED-102?",
    "E o PED-103?",
    "O PED-103 tem direito a reembolso?",
    "Quanto vou receber de reembolso do PED-103?",
    "Quais pedidos o cliente CLI-01 tem?",
    "O PED-102 ja foi pago?",
    "Pode verificar o PED-101 de novo?",
    "Resuma tudo o que conversamos ate agora.",
    "O pedido PED-104 existe?",
    "E o PED-105?",
    "Obrigado! Qual era mesmo o status do PED-101?"
)
for ($i = 0; $i -lt $PerguntasSessaoLonga; $i++) {
    Ask "sessao-longa" $perguntas[$i % $perguntas.Count]
}

# --- resumo ------------------------------------------------------------------
$d = Invoke-RestMethod $dashboard
Write-Host "`nDashboard agora: $($d.totalFlows) fluxos, $($d.totalInputTokens + $d.totalOutputTokens) tokens, $($d.alerts.Count) alertas" -ForegroundColor Green
$d.alerts | Group-Object type | ForEach-Object { Write-Host ("  {0,-16} {1}" -f $_.Name, $_.Count) -ForegroundColor Yellow }
Write-Host "`nAbra http://localhost:4200 para ver os fluxos reais." -ForegroundColor Green
if (-not ($d.alerts | Where-Object type -eq "MEMORY_PRESSURE")) {
    Write-Host "`nMEMORY_PRESSURE so aparece se o heap real passar de 80% (neste servico fica ~50%, mesmo com -Xmx64m)." -ForegroundColor DarkYellow
    Write-Host "Para mostrar esse alerta, use a telemetria simulada: .\demo\demo-telemetria.ps1" -ForegroundColor DarkYellow
}
```

### Roteiro sugerido de apresentação

1. Reinicie a `ai-analyzer-api` (dashboard zerado) e abra http://localhost:4200.
2. Rode `demo-agente-real.ps1` e mostre, ao vivo, fluxos reais aparecendo: tokens por fluxo, iterações e o histórico crescendo no gráfico de contexto.
3. Mostre o `LOOP_RISK` e o `CONTEXT_BLOAT` reais no painel de alertas e na tabela "Análise por Fluxo Agêntico".
4. Rode `demo-telemetria.ps1` para completar com `MEMORY_PRESSURE` e o cenário "tempestade".

---

## Solução de problemas

| Sintoma | Causa | Solução |
|---|---|---|
| `Web server failed to start. Port 8081 was already in use.` (ou 8080/4200) | Outra instância do serviço já está rodando | `Get-NetTCPConnection -LocalPort 8081 -State Listen` para achar o PID e `Stop-Process -Id <PID>` |
| `Process terminated with exit code: 1` no Maven | Mensagem genérica; a causa real está algumas linhas acima no log | Procure o bloco `APPLICATION FAILED TO START` |
| `PKIX path building failed` ao baixar dependências | A JVM não confia no certificado HTTPS (antivírus/proxy) | Já resolvido pelo `.mvn/jvm.config` (`Windows-ROOT`); em outro SO, importe o certificado no `cacerts` |
| Dashboard: "Não foi possível conectar à API de análise" | `ai-analyzer-api` fora do ar, ou `ng serve` iniciado antes do proxy existir | Suba a API; reinicie o `ng serve` (o proxy só é lido na inicialização) |
| `POST /api/agent/ask` retorna 500 | Ollama fora do ar ou modelo não baixado | `ollama serve` e `ollama pull qwen2.5-coder:3b` |
| Resposta do agente é um JSON `{"name": ..., "arguments": ...}` | Modelo escreveu a tool call como texto | Confirme que o `TextToolCallAdapterAdvisor` está registrado nos `defaultAdvisors` |
| Acentos estranhos (`Ã©`) na saída do PowerShell | O PowerShell 5.1 decodifica a resposta sem UTF-8 | Só na exibição; os dados estão corretos (os scripts de demo já decodificam em UTF-8) |
