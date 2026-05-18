param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$Username = "test2",
    [string]$Password = "123456",
    [string]$RepoUrl = "https://github.com/example/demo",
    [string]$BranchName = "main",
    [string]$TaskType = "JAVA_MAVEN_TEST",
    [string]$MySqlExe = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
    [string]$DbHost = "127.0.0.1",
    [int]$DbPort = 3306,
    [string]$DbUser = "root",
    [string]$DbPassword = $(if ($env:MYSQL_PASSWORD) { $env:MYSQL_PASSWORD } else { "change-me" }),
    [string]$DbName = "agent_eval_platform"
)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Get-AccessToken {
    param([string]$ApiBase, [string]$User, [string]$Pass)
    $loginBody = @{ username = $User; password = $Pass } | ConvertTo-Json
    $loginResp = Invoke-RestMethod -Method Post -Uri "$ApiBase/api/auth/login" -ContentType "application/json" -Body $loginBody
    $token = $loginResp.data.accessToken
    if (-not $token) { throw "Login failed: accessToken not found" }
    return $token
}

function Resolve-MySqlExecutable {
    param([string]$PreferredExe)

    if ($PreferredExe -and (Test-Path -LiteralPath $PreferredExe -PathType Leaf)) {
        return (Resolve-Path -LiteralPath $PreferredExe).Path
    }

    $mysqlCmd = Get-Command mysql -ErrorAction SilentlyContinue
    if ($mysqlCmd) {
        return $mysqlCmd.Source
    }

    return $null
}

function Invoke-MySqlQuery {
    param(
        [string]$Sql,
        [string]$Exe,
        [string]$DbHost,
        [int]$DbPort,
        [string]$DbUser,
        [string]$DbPassword,
        [string]$DbName
    )

    $mysqlExe = Resolve-MySqlExecutable -PreferredExe $Exe
    if (-not $mysqlExe) {
        throw "mysql command not found"
    }

    $oldPwd = $env:MYSQL_PWD
    $rawOutput = @()
    $exitCode = 0

    try {
        $env:MYSQL_PWD = $DbPassword
        $rawOutput = @(
            & $mysqlExe -h $DbHost -P $DbPort -u $DbUser --batch --raw --skip-column-names -D $DbName -e $Sql 2>&1
        )
        $exitCode = $LASTEXITCODE
    } finally {
        $env:MYSQL_PWD = $oldPwd
    }

    $lines = @(
        $rawOutput |
            ForEach-Object { "$_".TrimEnd() } |
            Where-Object {
                $_ -and ($_ -notmatch 'Using a password on the command line interface can be insecure')
            }
    )

    if ($exitCode -ne 0) {
        $errorText = if ($lines.Count -gt 0) { $lines -join [Environment]::NewLine } else { 'mysql command failed' }
        throw "mysql returned code $($exitCode): $errorText"
    }

    return @($lines)
}

function Invoke-MySqlScalar {
    param(
        [string]$Sql,
        [string]$Exe,
        [string]$DbHost,
        [int]$Port,
        [string]$User,
        [string]$Pass,
        [string]$Database
    )

    $rows = @(Invoke-MySqlQuery -Sql $Sql -Exe $Exe -DbHost $DbHost -DbPort $Port -DbUser $User -DbPassword $Pass -DbName $Database)
    if ($rows.Count -eq 0) {
        return $null
    }
    return [string]$rows[0]
}

Write-Host "=== Outbox transaction check start ==="

$token = Get-AccessToken -ApiBase $BaseUrl -User $Username -Pass $Password
$headers = @{ Authorization = "Bearer $token" }

$requestId = "outbox-check-" + [guid]::NewGuid().ToString("N")
$createBody = @{
    requestId = $requestId
    repoUrl = $RepoUrl
    branchName = $BranchName
    taskType = $TaskType
} | ConvertTo-Json -Compress

$createResp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/tasks" -Headers $headers -ContentType "application/json" -Body $createBody
$taskId = $createResp.data.id
if (-not $taskId) { throw "Create task failed: taskId not found" }

Write-Host "Created taskId=$taskId requestId=$requestId"

$mysqlCommand = Resolve-MySqlExecutable -PreferredExe $MySqlExe
if (-not $mysqlCommand) {
    Write-Host "[WARN] mysql command not found"
    Write-Host "Manual SQL #1: SELECT id,status,request_id FROM agent_task WHERE id=$taskId;"
    Write-Host "Manual SQL #2: SELECT id,status,aggregate_type,aggregate_id,event_type FROM outbox_message WHERE aggregate_type='AGENT_TASK' AND aggregate_id=$taskId AND event_type='TASK_CREATED' ORDER BY id DESC;"
    Write-Host "[INFO] Result is INCONCLUSIVE without DB query"
    Write-Host "=== Outbox transaction check end ==="
    return
}

try {
    $taskCountText = Invoke-MySqlScalar -Sql "SELECT COUNT(*) FROM agent_task WHERE id=$taskId;" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName
    $taskCount = 0
    if (-not [int]::TryParse(($taskCountText -as [string]), [ref]$taskCount)) {
        throw "invalid count result: $taskCountText"
    }
    $taskStatus = Invoke-MySqlScalar -Sql "SELECT status FROM agent_task WHERE id=$taskId LIMIT 1;" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName

    $outboxCountText = Invoke-MySqlScalar -Sql "SELECT COUNT(*) FROM outbox_message WHERE aggregate_type='AGENT_TASK' AND aggregate_id=$taskId AND event_type='TASK_CREATED';" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName
    $outboxCount = 0
    if (-not [int]::TryParse(($outboxCountText -as [string]), [ref]$outboxCount)) {
        throw "invalid count result: $outboxCountText"
    }
    $outboxStatus = Invoke-MySqlScalar -Sql "SELECT status FROM outbox_message WHERE aggregate_type='AGENT_TASK' AND aggregate_id=$taskId AND event_type='TASK_CREATED' ORDER BY id DESC LIMIT 1;" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName

    Write-Host "agent_task count=$taskCount status=$taskStatus"
    Write-Host "outbox_message count=$outboxCount status=$outboxStatus"

    $statusOk = @("PENDING", "SENT") -contains $outboxStatus
    if ($taskCount -eq 1 -and $outboxCount -ge 1 -and $statusOk) {
        Write-Host "[PASS] Outbox transaction check passed"
    } else {
        Write-Host "[FAIL] Outbox transaction check failed"
    }
} catch {
    Write-Host "[FAIL] SQL verification failed: $($_.Exception.Message)"
}

Write-Host "=== Outbox transaction check end ==="
