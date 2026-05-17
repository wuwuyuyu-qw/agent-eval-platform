Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$runArgs = "--agent.execution.enabled=false --outbox.dispatcher.enabled=false --worker.enabled=false"

Write-Host "启动安全开发模式..."
Write-Host "参数: $runArgs"

mvn spring-boot:run "-Dspring-boot.run.arguments=$runArgs"
