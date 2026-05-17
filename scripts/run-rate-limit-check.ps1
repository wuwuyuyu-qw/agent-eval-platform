param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [string]$Username = "test2",
    [string]$Password = "123456"
)

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Invoke-And-GetStatus {
    param(
        [string]$Method,
        [string]$Url,
        [hashtable]$Headers,
        [string]$Body
    )
    try {
        if ($Body) {
            $resp = Invoke-WebRequest -Method $Method -Uri $Url -Headers $Headers -ContentType "application/json" -Body $Body -UseBasicParsing -ErrorAction Stop
        } else {
            $resp = Invoke-WebRequest -Method $Method -Uri $Url -Headers $Headers -UseBasicParsing -ErrorAction Stop
        }
        return [int]$resp.StatusCode
    } catch {
        $responseProp = $_.Exception.PSObject.Properties["Response"]
        if ($responseProp -and $responseProp.Value) {
            return [int]$responseProp.Value.StatusCode.value__
        }
        throw
    }
}

Write-Host "=== Rate limit check start ==="

# Define login body once and reuse
$loginBody = @{ username = $Username; password = $Password } | ConvertTo-Json

# Bootstrap token for fallback (in case re-login is blocked by auth-login rate limit)
$bootstrapToken = $null
try {
    $loginBootstrap = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" -ContentType "application/json" -Body $loginBody -ErrorAction Stop
    $bootstrapToken = $loginBootstrap.data.accessToken
} catch {
    # Continue; we will still run login loop and re-login later.
}

Write-Host "--- Login rate-limit loop (15 times) ---"
for ($i = 1; $i -le 15; $i++) {
    $status = Invoke-And-GetStatus -Method "Post" -Url "$BaseUrl/api/auth/login" -Headers @{} -Body $loginBody
    Write-Host ("login[{0}] HTTP={1}" -f $i, $status)
}

# Re-login before create loop, as required
$token = $null
try {
    $relogin = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" -ContentType "application/json" -Body $loginBody -ErrorAction Stop
    $token = $relogin.data.accessToken
    Write-Host "Re-login success before create loop"
} catch {
    if ($bootstrapToken) {
        $token = $bootstrapToken
        Write-Host "Re-login blocked, fallback to bootstrap token"
    } else {
        throw "Re-login failed and no fallback token available"
    }
}

$headers = @{ Authorization = "Bearer $token" }

Write-Host "--- Create-task rate-limit loop (15 times) ---"
for ($i = 1; $i -le 15; $i++) {
    $body = @{
        requestId = "rl-" + $i + "-" + [guid]::NewGuid().ToString("N")
        repoUrl = "https://github.com/example/demo"
        branchName = "main"
        taskType = "JAVA_MAVEN_TEST"
    } | ConvertTo-Json
    $status = Invoke-And-GetStatus -Method "Post" -Url "$BaseUrl/api/tasks" -Headers $headers -Body $body
    Write-Host ("create[{0}] HTTP={1}" -f $i, $status)
}

Write-Host "=== Rate limit check done (expect 429 in later requests) ==="
