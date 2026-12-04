# Painel de Monitoramento de IA e Recursos do Sistema

> Acompanhe o que os assistentes de IA estão fazendo, quanto consomem e se o sistema está ficando pesado.
> Veja o consumo de mensagens/tokens, gastos estimados, memória usada e alertas se algum robô entrar em loop.

**AI Agent & JVM Memory Monitor:** observabilidade para **agentes de IA em Java**: acompanha cada iteração do loop agêntico (LLM → tool → LLM), o **consumo de tokens e custo**, o **tamanho do contexto** e o **uso de memória da JVM**, e detecta anomalias automaticamente.

O projeto tem um agente de pedidos com **Spring AI** rodando num modelo local (**Ollama**), uma API que recebe a telemetria e aplica regras de diagnóstico, e um dashboard em **Angular** com KPIs, gráficos e alertas.

![Visão geral da arquitetura](JVM-Memory-Monitor-AI.png)

<sub>Ilustração conceitual. Na versão atual, o agente usa um modelo local via Ollama em vez do GPT-4o-mini. As telas reais estão em [Telas](#telas).</sub>

## Arquitetura

```text
                 POST /api/agent/ask
  cliente ───────────────────────────▶ order-agent-service :8080 ──────▶ Ollama :11434
                                        (Spring AI + @Tool)              qwen2.5-coder:3b
                                              │
                                              │ POST /api/telemetry (assíncrono, 1 evento por iteração)
                                              ▼
  navegador ◀── ai-monitor-ui :4200 ──▶ ai-analyzer-api :8081
                (Angular, proxy /api)   GET /api/dashboard   (H2 + regras de anomalia)
```

| Módulo | Stack | Papel |
|---|---|---|
| [`order-agent-service`](order-agent-service) | Spring Boot 4.2, Spring AI 2.1, Java 21 | Agente de pedidos com tools, memória por sessão e um `CallAdvisor` que mede cada chamada ao LLM |
| [`ai-analyzer-api`](ai-analyzer-api) | Spring Boot 4.2, JPA, H2 | Recebe a telemetria, agrega por `traceId` e gera alertas |
| [`ai-monitor-ui`](ai-monitor-ui) | Angular 22 (standalone, Signals, zoneless) | Dashboard com KPIs, 6 gráficos SVG, alertas e tabelas, atualizado a cada 5 s |
| [`demo`](demo) | PowerShell | Scripts de demonstração (telemetria simulada e execuções reais) |

## Telas

**KPIs e gráficos:** tokens por fluxo e iterações do loop, com o limite de `LOOP_RISK` marcado.

![KPIs e gráficos de tokens e iterações](imgTelaExemplo001.png)

**Heap, contexto e latência por etapa:** linhas de limite para `MEMORY_PRESSURE` e `CONTEXT_BLOAT`, contagem de alertas por tipo e o painel de diagnóstico.

![Gráficos por etapa e alertas](imgTelaExemplo002.png)

**Análise por fluxo agêntico:** iterações, sequência de tools, tokens, latência e pico de heap de cada trace.

![Tabela de análise por fluxo](imgTelaExemplo003.png)

**Eventos de telemetria recentes:** uma linha por chamada ao LLM. Dá para ver as mensagens no contexto crescendo ao longo de uma sessão.

![Eventos de telemetria recentes](imgTelaExemplo004.png)

## Alertas

| Alerta | Dispara quando (por fluxo/`traceId`) |
|---|---|
| `LOOP_RISK` | mais de **3** iterações LLM/tool, sinal de um possível loop agêntico |
| `MEMORY_PRESSURE` | o heap da JVM passa de **80%** do máximo |
| `CONTEXT_BLOAT` | mais de **15** mensagens no prompt (histórico inchado) |

## Como o loop fica visível

```text
MessageChatMemoryAdvisor → ToolCallingAdvisor → AgentTelemetryAdvisor → TextToolCallAdapterAdvisor → Ollama
   histórico da sessão      loop LLM ↔ tools     mede cada iteração      corrige tool calls "em texto"
```

- **`ToolCallingAdvisor`:** o loop de tools roda na cadeia de advisors, e não escondido dentro do ChatModel. Assim a telemetria registra **cada** chamada ao LLM.
- **`AgentTelemetryAdvisor`:** a cada chamada coleta tokens, latência, número de mensagens, tools pedidas e heap, e envia para a API de forma assíncrona. Se a API estiver fora do ar, o agente não é afetado.
- **`TextToolCallAdapterAdvisor`:** modelos locais pequenos às vezes escrevem a chamada de tool como texto JSON. Este advisor converte esse texto numa chamada real.

## Pré-requisitos

- Java 21 e Maven 3.9+
- Node.js 24+
- [Ollama](https://ollama.com) com um modelo que suporte tools:
  ```powershell
  ollama pull qwen2.5-coder:3b
  ```

## Como rodar

Abra um terminal para cada serviço:

```powershell
# 1. API de análise (porta 8081)
cd ai-analyzer-api
mvn spring-boot:run

# 2. Agente (porta 8080), usando o Ollama em localhost:11434
cd order-agent-service
mvn spring-boot:run

# 3. Dashboard (porta 4200)
cd ai-monitor-ui
npm install
npx ng serve
```

Abra **http://localhost:4200** e faça uma pergunta ao agente:

```bash
curl -X POST http://localhost:8080/api/agent/ask \
  -H "Content-Type: application/json" \
  -d '{"sessionId":"cliente-01","question":"Verifique o pedido PED-103 e, se estiver cancelado, calcule o reembolso."}'
```

Para usar outro modelo ou outro host do Ollama:

```powershell
$env:OLLAMA_MODEL = "qwen2.5:3b"
$env:OLLAMA_BASE_URL = "http://localhost:11434"
```

### API do agente

| Método | Rota | Descrição |
|---|---|---|
| `POST` | `/api/agent/ask` | `{"sessionId", "question"}` → `{"traceId", "sessionId", "answer"}` |
| `DELETE` | `/api/agent/session/{sessionId}` | Apaga o histórico da sessão |

Tools disponíveis: `checkOrderStatus`, `calculateRefund` e `listCustomerOrders`. Dados de exemplo: pedidos `PED-101` a `PED-103` e clientes `CLI-01` a `CLI-03`.

## Demonstração

Com a API e o dashboard no ar, rode a partir desta pasta:

```powershell
# Telemetria simulada: não precisa de LLM e gera os 3 tipos de alerta
powershell -ExecutionPolicy Bypass -File .\demo\demo-telemetria.ps1
powershell -ExecutionPolicy Bypass -File .\demo\demo-telemetria.ps1 -Continuo   # fluxos aleatórios a cada 5 s

# Execuções reais do agente com Ollama (precisa do order-agent-service)
powershell -ExecutionPolicy Bypass -File .\demo\demo-agente-real.ps1
```

| Script | O que mostra |
|---|---|
| `demo-telemetria.ps1` | 6 cenários: fluxo saudável, multi-tool, `LOOP_RISK`, `MEMORY_PRESSURE`, `CONTEXT_BLOAT` e todos juntos |
| `demo-agente-real.ps1` | Perguntas simples, uma cadeia de tools (tende a `LOOP_RISK`) e uma sessão longa (`CONTEXT_BLOAT` real) |

> O banco H2 fica em memória: cada execução soma fluxos aos que já existem. Para começar do zero, reinicie a `ai-analyzer-api`.
>
> `MEMORY_PRESSURE` raramente acontece com execuções reais (o heap fica bem abaixo de 80%). Para mostrar esse alerta, use a telemetria simulada.

## Testes

```powershell
cd ai-monitor-ui
npx ng test --watch=false
```

## Solução de problemas

| Sintoma | Solução |
|---|---|
| `Port 8081 was already in use` (ou 8080/4200) | Já existe uma instância rodando. Ache o processo com `Get-NetTCPConnection -LocalPort 8081 -State Listen` e pare com `Stop-Process -Id <PID>` |
| `PKIX path building failed` no Maven | Os arquivos `.mvn/jvm.config` já fazem a JVM usar os certificados do Windows. Em outro sistema, importe o certificado no `cacerts` |
| Dashboard mostra "Não foi possível conectar à API de análise" | Suba a `ai-analyzer-api`. Se o `ng serve` já estava aberto antes do `proxy.conf.json` existir, reinicie-o |
| `POST /api/agent/ask` retorna 500 | Confira se o Ollama está no ar (`ollama serve`) e se o modelo foi baixado |
| Acentos estranhos (`Ã©`) no PowerShell | Problema só de exibição do PowerShell 5.1; os dados estão corretos |

## Documentação completa

A especificação completa, com todo o código-fonte, o histórico de ajustes e o roteiro de apresentação, está em [`JVM-Memory-Monitor-AI.md`](JVM-Memory-Monitor-AI.md).
