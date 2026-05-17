Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

if (-not $env:OPENAI_API_KEY) {
    Write-Host "缺少环境变量 OPENAI_API_KEY，请先设置后再启动。"
    Write-Host '示例: $env:OPENAI_API_KEY="your-key"'
    exit 1
}

$pythonPath = "S:/coding_agent/.venv/Scripts/python.exe"
if (-not (Test-Path -LiteralPath $pythonPath)) {
    Write-Host "未找到 coding-agent venv python: $pythonPath"
    exit 1
}

$env:AGENT_EXECUTION_PYTHON_PATH = $pythonPath
$env:AGENT_EXECUTION_COMMAND_TEMPLATE = "{python} {agentHome}/main.py"

$runArgs = "--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=local-process --agent.execution.env-allow-list[0]=OPENAI_API_KEY --agent.execution.env-allow-list[1]=OPENAI_BASE_URL"

Write-Host "启动真实 coding-agent 模式..."
Write-Host "Python: $pythonPath"
Write-Host "OPENAI_BASE_URL: $($env:OPENAI_BASE_URL)"
Write-Host "参数: $runArgs"

mvn spring-boot:run "-Dspring-boot.run.arguments=$runArgs"
