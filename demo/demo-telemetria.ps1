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
