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
