$ErrorActionPreference = "SilentlyContinue"
$Root = "E:\GUARDIAN"
$domainFile = Join-Path $Root "scripts\ngrok-domain.txt"
$domain = ""
if (Test-Path $domainFile) {
    $domain = (Get-Content $domainFile -Raw).Trim()
}
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Test-Port([int]$Port) {
    return [bool](Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue)
}

function Test-Health([string]$Url) {
    try {
        $headers = @{ "ngrok-skip-browser-warning" = "true" }
        $response = Invoke-WebRequest -UseBasicParsing -Uri $Url -Headers $headers -TimeoutSec 8
        return $response.StatusCode -eq 200
    } catch {
        return $false
    }
}

function Wait-Health([string]$Url, [int]$Attempts = 3) {
    for ($i = 0; $i -lt $Attempts; $i++) {
        if (Test-Health $Url) { return $true }
        Start-Sleep -Seconds 2
    }
    return $false
}

if (-not (Test-Port 8000)) {
    $env:PYTHONPATH = Join-Path $Root "backend"
    Start-Process -FilePath "python" `
        -ArgumentList "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", "8000" `
        -WorkingDirectory $Root `
        -WindowStyle Hidden
}

if (-not (Test-Port 4040)) {
    $ngrok = Join-Path $env:APPDATA "npm\node_modules\ngrok\bin\ngrok.exe"
    $ngrokArgs = @("http", "8000", "--log=stdout", "--log-format=logfmt")
    if ($domain) {
        $ngrokArgs += @("--url", "https://$domain")
    }
    Start-Process -FilePath $ngrok -ArgumentList $ngrokArgs -WorkingDirectory $Root `
        -WindowStyle Hidden
}

if (-not (Test-Port 3000)) {
    Start-Process -FilePath "cmd.exe" -ArgumentList "/c", "npm run start" -WorkingDirectory (Join-Path $Root "dashboard") `
        -WindowStyle Hidden
}

[void](Wait-Health "http://127.0.0.1:8000/health")

$publicUrl = $null
try {
    $tunnels = Invoke-RestMethod -Uri "http://127.0.0.1:4040/api/tunnels" -TimeoutSec 5
    $publicUrl = ($tunnels.tunnels | Where-Object { $_.public_url } | Select-Object -First 1).public_url
} catch {
}
if ($publicUrl) {
    [void](Wait-Health "$publicUrl/health")
}
