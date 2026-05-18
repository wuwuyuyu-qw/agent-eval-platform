param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$Username = "test2",
    [string]$Password = "123456",
    [Nullable[long]]$TaskId = $null,
    [int]$WaitSeconds = 20,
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

function Invoke-MySqlNonQuery {
    param(
        [string]$Sql,
        [string]$Exe,
        [string]$DbHost,
        [int]$Port,
        [string]$User,
        [string]$Pass,
        [string]$Database
    )

    [void](Invoke-MySqlQuery -Sql $Sql -Exe $Exe -DbHost $DbHost -DbPort $Port -DbUser $User -DbPassword $Pass -DbName $Database)
}

Write-Host "=== Lease recovery check start ==="
Write-Host "Expected backend args: --worker.enabled=true --worker.recover-expired-enabled=true"

$mysqlCommand = Resolve-MySqlExecutable -PreferredExe $MySqlExe
if (-not $mysqlCommand) {
    Write-Host "[FAIL] mysql command not found, lease recovery check needs SQL updates"
    return
}

if ($null -eq $TaskId) {
    Write-Host "No taskId provided, creating a new task for this check..."
    $token = Get-AccessToken -ApiBase $BaseUrl -User $Username -Pass $Password
    $headers = @{ Authorization = "Bearer $token" }
    $requestId = "lease-recovery-check-" + [guid]::NewGuid().ToString("N")
    $createBody = @{
        requestId = $requestId
        repoUrl = $RepoUrl
        branchName = $BranchName
        taskType = $TaskType
    } | ConvertTo-Json -Compress

    $createResp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/tasks" -Headers $headers -ContentType "application/json" -Body $createBody
    $TaskId = [long]$createResp.data.id
    if (-not $TaskId) { throw "Create task failed: taskId not found" }
    Write-Host "Created taskId=$TaskId"
}

$prepareSql = @"
UPDATE agent_task
SET status='RUNNING',
    worker_id='test-expired-worker',
    lease_until=DATE_SUB(NOW(), INTERVAL 10 SECOND),
    heartbeat_at=DATE_SUB(NOW(), INTERVAL 20 SECOND),
    attempt_count=1,
    error_message=NULL
WHERE id=$TaskId;
"@

Invoke-MySqlNonQuery -Sql $prepareSql -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName
Write-Host "Forced task to expired RUNNING state for taskId=$TaskId"
Write-Host "Waiting $WaitSeconds seconds for recovery scheduler..."
Start-Sleep -Seconds $WaitSeconds

$row = Invoke-MySqlScalar -Sql "SELECT CONCAT(COALESCE(status,''),'|',COALESCE(worker_id,''),'|',IFNULL(DATE_FORMAT(lease_until,'%Y-%m-%d %H:%i:%s'),''),'|',IFNULL(DATE_FORMAT(heartbeat_at,'%Y-%m-%d %H:%i:%s'),''),'|',COALESCE(error_message,''),'|',COALESCE(attempt_count,0)) FROM agent_task WHERE id=$TaskId LIMIT 1;" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName
$parts = $row -split "\|", 6

$status = $parts[0]
$workerId = $parts[1]
$leaseUntilText = $parts[2]
$heartbeatText = $parts[3]
$errorMessage = $parts[4]
$attemptCount = [int]$parts[5]

Write-Host "Final status=$status"
Write-Host "workerId='$workerId' leaseUntil='$leaseUntilText' heartbeatAt='$heartbeatText' attemptCount=$attemptCount"
Write-Host "errorMessage=$errorMessage"

$queuedRecovered = ($status -eq "QUEUED" -and [string]::IsNullOrWhiteSpace($workerId) -and [string]::IsNullOrWhiteSpace($leaseUntilText) -and [string]::IsNullOrWhiteSpace($heartbeatText) -and ($errorMessage -match "lease expired"))
$timedOutRecovered = ($status -eq "TIMEOUT" -and ($errorMessage -match "lease expired"))

if ($queuedRecovered -or $timedOutRecovered) {
    Write-Host "[PASS] Lease recovery check passed"
} else {
    Write-Host "[FAIL] Lease recovery check failed"
}

Write-Host "=== Lease recovery check end ==="
