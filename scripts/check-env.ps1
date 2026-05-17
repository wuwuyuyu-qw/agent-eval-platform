Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Test-TcpPort {
    param(
        [Parameter(Mandatory = $true)][string]$TargetHost,
        [Parameter(Mandatory = $true)][int]$Port,
        [int]$TimeoutMs = 1500
    )
    try {
        $client = New-Object System.Net.Sockets.TcpClient
        $asyncResult = $client.BeginConnect($TargetHost, $Port, $null, $null)
        $ok = $asyncResult.AsyncWaitHandle.WaitOne($TimeoutMs)
        if (-not $ok) {
            $client.Close()
            return $false
        }
        $client.EndConnect($asyncResult)
        $client.Close()
        return $true
    } catch {
        return $false
    }
}

function Write-Check {
    param(
        [string]$Name,
        [bool]$Passed,
        [string]$Detail
    )
    $status = if ($Passed) { "OK" } else { "FAIL" }
    Write-Host ("[{0}] {1} - {2}" -f $status, $Name, $Detail)
}

function Get-NativeOutput {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @()
    )
    $previousErrorAction = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        return & $FilePath @Arguments 2>&1
    } finally {
        $ErrorActionPreference = $previousErrorAction
    }
}

Write-Host "=== agent-eval-platform 环境检查 ==="

# Java
$javaOk = $false
$javaDetail = "java not found"

$javaCmd = Get-Command java -ErrorAction SilentlyContinue
if ($javaCmd) {
    $javaVersionOutput = Get-NativeOutput -FilePath "java" -Arguments @("-version")
    $javaVersionLine = $javaVersionOutput | ForEach-Object { "$_" } | Where-Object { $_.Trim().Length -gt 0 } | Select-Object -First 1
    $javaOk = $true
    if ($javaVersionLine) {
        $javaDetail = "$javaVersionLine"
    } else {
        $javaDetail = "java command found: $($javaCmd.Source)"
    }
}

if (-not $javaOk -and $env:JAVA_HOME) {
    $javaHomeJava = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (Test-Path -LiteralPath $javaHomeJava) {
        $javaVersionOutput = Get-NativeOutput -FilePath $javaHomeJava -Arguments @("-version")
        $javaVersionLine = $javaVersionOutput | ForEach-Object { "$_" } | Where-Object { $_.Trim().Length -gt 0 } | Select-Object -First 1
        $javaOk = $true
        if ($javaVersionLine) {
            $javaDetail = "$javaVersionLine (from JAVA_HOME)"
        } else {
            $javaDetail = "java found by JAVA_HOME: $javaHomeJava"
        }
    }
}

if (-not $javaOk) {
    try {
        $mvnVersionOutput = Get-NativeOutput -FilePath "mvn" -Arguments @("-version")
        $mvnJavaLine = $mvnVersionOutput | ForEach-Object { "$_" } | Where-Object { $_ -match "Java version:" } | Select-Object -First 1
        if ($mvnJavaLine) {
            $javaOk = $true
            $javaDetail = "detected by Maven: $mvnJavaLine"
        }
    } catch {
    }
}
Write-Check -Name "Java" -Passed $javaOk -Detail $javaDetail

# Maven
$mvnOk = $false
$mvnDetail = "mvn not found"
try {
    $mvnVersionLine = (& mvn -v 2>&1 | Select-Object -First 1)
    if ($mvnVersionLine) {
        $mvnOk = $true
        $mvnDetail = $mvnVersionLine
    }
} catch {
}
Write-Check -Name "Maven" -Passed $mvnOk -Detail $mvnDetail

# Ports / services
$mysqlOk = Test-TcpPort -TargetHost "127.0.0.1" -Port 3306
Write-Check -Name "MySQL 3306" -Passed $mysqlOk -Detail "127.0.0.1:3306"

$rabbitAmqpOk = Test-TcpPort -TargetHost "127.0.0.1" -Port 5672
Write-Check -Name "RabbitMQ AMQP 5672" -Passed $rabbitAmqpOk -Detail "127.0.0.1:5672"

$rabbitMgmtOk = Test-TcpPort -TargetHost "127.0.0.1" -Port 15672
Write-Check -Name "RabbitMQ Management 15672" -Passed $rabbitMgmtOk -Detail "127.0.0.1:15672"

$redisOk = Test-TcpPort -TargetHost "127.0.0.1" -Port 6379
Write-Check -Name "Redis 6379" -Passed $redisOk -Detail "127.0.0.1:6379"

# Docker
$dockerOk = $false
$dockerDetail = "docker unavailable"
try {
    $dockerVersion = (& docker version --format "{{.Server.Version}}" 2>$null)
    if ($dockerVersion) {
        $dockerOk = $true
        $dockerDetail = "Server Version: $dockerVersion"
    } else {
        $dockerDetail = "docker command exists, but daemon may be unavailable"
    }
} catch {
    $dockerDetail = "docker command/daemon unavailable"
}
Write-Check -Name "Docker" -Passed $dockerOk -Detail $dockerDetail

# Python coding-agent venv
$agentPython = "S:\coding_agent\.venv\Scripts\python.exe"
$agentPythonOk = Test-Path -LiteralPath $agentPython
Write-Check -Name "coding-agent venv python" -Passed $agentPythonOk -Detail $agentPython

Write-Host "=== 检查完成 ==="
