param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("success", "fail", "timeout")]
    [string]$Mode
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$scriptMap = @{
    success = "S:/agent-eval-platform/docs/scripts/fake_agent_success.py"
    fail    = "S:/agent-eval-platform/docs/scripts/fake_agent_fail.py"
    timeout = "S:/agent-eval-platform/docs/scripts/fake_agent_timeout.py"
}

$targetScript = $scriptMap[$Mode]
$env:AGENT_EXECUTION_COMMAND_TEMPLATE = "{python} $targetScript"

$extraTimeout = ""
if ($Mode -eq "timeout") {
    $extraTimeout = " --agent.execution.timeout-seconds=2"
}

$runArgs = "--outbox.dispatcher.enabled=true --worker.enabled=true --worker.worker-id=local-worker-1 --agent.execution.enabled=true --agent.execution.mode=local-process$extraTimeout"

Write-Host "启动 fake agent 模式: $Mode"
Write-Host "AGENT_EXECUTION_COMMAND_TEMPLATE=$($env:AGENT_EXECUTION_COMMAND_TEMPLATE)"
Write-Host "参数: $runArgs"

mvn spring-boot:run "-Dspring-boot.run.arguments=$runArgs"
