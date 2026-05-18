param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$Username = "test2",
    [string]$Password = "123456",
    [int]$Concurrent = 20,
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
    param(
        [string]$ApiBase,
        [string]$User,
        [string]$Pass
    )
    $loginBody = @{ username = $User; password = $Pass } | ConvertTo-Json
    $loginResp = Invoke-RestMethod -Method Post -Uri "$ApiBase/api/auth/login" -ContentType "application/json" -Body $loginBody
    $token = $loginResp.data.accessToken
    if (-not $token) {
        throw "Login failed: accessToken not found"
    }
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

Write-Host "=== Idempotency concurrency check start ==="
Write-Host "Tip: run backend in safe mode to avoid rate-limit interference."

$token = Get-AccessToken -ApiBase $BaseUrl -User $Username -Pass $Password
$headers = @{ Authorization = "Bearer $token" }

$requestId = "idem-conc-" + [guid]::NewGuid().ToString("N")
$createBody = @{
    requestId = $requestId
    repoUrl = $RepoUrl
    branchName = $BranchName
    taskType = $TaskType
} | ConvertTo-Json -Compress

$jobs = @()
for ($i = 1; $i -le $Concurrent; $i++) {
    $jobs += Start-Job -ScriptBlock {
        param($ApiBase, $AuthHeaders, $Body, $Index)
        $statusCode = -1
        $taskId = $null
        $bodyText = $null
        $err = $null

        try {
            $resp = Invoke-WebRequest -Method Post -Uri "$ApiBase/api/tasks" -Headers $AuthHeaders -ContentType "application/json" -Body $Body -UseBasicParsing -ErrorAction Stop
            $statusCode = [int]$resp.StatusCode
            $bodyText = $resp.Content
            if ($resp.Content) {
                try {
                    $json = $resp.Content | ConvertFrom-Json
                    $taskId = $json.data.id
                } catch {
                }
            }
        } catch {
            $responseProp = $_.Exception.PSObject.Properties["Response"]
            if ($responseProp -and $responseProp.Value) {
                $statusCode = [int]$responseProp.Value.StatusCode.value__
                try {
                    $stream = $responseProp.Value.GetResponseStream()
                    if ($stream) {
                        $reader = New-Object System.IO.StreamReader($stream)
                        $raw = $reader.ReadToEnd()
                        $reader.Close()
                        if ($raw) {
                            $bodyText = $raw
                            try {
                                $json = $raw | ConvertFrom-Json
                                $taskId = $json.data.id
                            } catch {
                            }
                            $err = $raw
                        }
                    }
                } catch {
                }
            }

            if (-not $err) {
                $err = $_.Exception.Message
            }
        }

        [PSCustomObject]@{
            Index = $Index
            StatusCode = $statusCode
            TaskId = $taskId
            Body = $bodyText
            Error = $err
        }
    } -ArgumentList $BaseUrl, $headers, $createBody, $i
}

$results = @($jobs | Wait-Job | Receive-Job -ErrorAction SilentlyContinue)
$jobs | Remove-Job -Force | Out-Null

$http200Count = @($results | Where-Object { $_.StatusCode -eq 200 }).Count
$http409Count = @($results | Where-Object { $_.StatusCode -eq 409 }).Count
$failedResults = @($results | Where-Object { $_.StatusCode -ne 200 -and $_.StatusCode -ne 409 })
$otherCount = $failedResults.Count

$successTaskIds = @($results | Where-Object { $_.StatusCode -eq 200 -and $_.TaskId } | Select-Object -ExpandProperty TaskId -Unique)
$uniqueTaskIds = @($results | Where-Object { $_.TaskId } | Select-Object -ExpandProperty TaskId -Unique)
$allSuccessPointToSameTask = ($successTaskIds.Count -eq 1 -and $http200Count -ge 1)

Write-Host "requestId=$requestId"
Write-Host "HTTP 200 count=$http200Count"
Write-Host "HTTP 409 count=$http409Count"
Write-Host "HTTP other count=$otherCount"
Write-Host "unique taskIds from all responses=$($uniqueTaskIds -join ',')"
Write-Host "taskIds from HTTP 200 responses=$($successTaskIds -join ',')"

if ($failedResults.Count -gt 0) {
    Write-Host "failed/non-200-non-409 result count=$($failedResults.Count)"
}

$dbCount = $null
$mysqlCommand = Resolve-MySqlExecutable -PreferredExe $MySqlExe
if ($mysqlCommand) {
    try {
        $dbCountText = Invoke-MySqlScalar -Sql "SELECT COUNT(*) FROM agent_task WHERE request_id='$requestId';" -Exe $MySqlExe -DbHost $DbHost -Port $DbPort -User $DbUser -Pass $DbPassword -Database $DbName
        $dbCountParsed = 0
        if (-not [int]::TryParse(($dbCountText -as [string]), [ref]$dbCountParsed)) {
            throw "invalid count result: $dbCountText"
        }
        $dbCount = $dbCountParsed
        Write-Host "DB count for requestId=$dbCount"
    } catch {
        Write-Host "[WARN] SQL verification failed: $($_.Exception.Message)"
    }
} else {
    Write-Host "[WARN] mysql command not found, skip automatic DB verification"
}

if ($null -eq $dbCount) {
    Write-Host "[FAIL] SQL verification unavailable for requestId=$requestId"
    Write-Host "Manual SQL: SELECT COUNT(*) FROM agent_task WHERE request_id='$requestId';"
} else {
    if ($dbCount -eq 1 -and $allSuccessPointToSameTask) {
        Write-Host "[PASS] Idempotency concurrency check passed"
    } else {
        Write-Host "[FAIL] Idempotency concurrency check failed"
    }
}

Write-Host "=== Idempotency concurrency check end ==="
