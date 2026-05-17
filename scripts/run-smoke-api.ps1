param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$Username = "test2",
    [string]$Password = "123456"
)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

Write-Host "=== API smoke test start ==="

$loginBody = @{ username = $Username; password = $Password } | ConvertTo-Json
$loginResp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" -ContentType "application/json" -Body $loginBody
$token = $loginResp.data.accessToken
if (-not $token) {
    throw "Login failed: accessToken not found"
}
Write-Host "Login success"

$headers = @{ Authorization = "Bearer $token" }

$requestId = "smoke-" + [guid]::NewGuid().ToString("N")
$createBody = @{
    requestId = $requestId
    repoUrl = "https://github.com/example/demo"
    branchName = "main"
    taskType = "JAVA_MAVEN_TEST"
} | ConvertTo-Json

$createResp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/tasks" -Headers $headers -ContentType "application/json" -Body $createBody
$taskId = $createResp.data.id
if (-not $taskId) {
    throw "Create task failed: taskId not found"
}
Write-Host "Created taskId=$taskId"

$detailResp = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/tasks/$taskId" -Headers $headers
Write-Host "Task detail status=$($detailResp.data.status)"

$listResp = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/tasks?pageNo=1&pageSize=10" -Headers $headers
Write-Host "List total=$($listResp.data.total)"

$logsResp = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/tasks/$taskId/logs?limit=50" -Headers $headers
$logCount = if ($logsResp.data) { $logsResp.data.Count } else { 0 }
Write-Host "Logs count=$logCount"

$metricsResp = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/tasks/metrics/summary" -Headers $headers
Write-Host "Metrics totalTasks=$($metricsResp.data.totalTasks)"

Write-Host "=== API smoke test done taskId=$taskId ==="
