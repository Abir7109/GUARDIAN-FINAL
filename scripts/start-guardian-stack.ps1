$ErrorActionPreference = "SilentlyContinue"
$Root = "E:\GUARDIAN"
$LogDir = Join-Path $Root "backend\logs"
$domainFile = Join-Path $Root "scripts\ngrok-domain.txt"
$domain = ""
if (Test-Path $domainFile) {
    $domain = (Get-Content $domainFile -Raw).Trim()
}
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
$StackLog = Join-Path $LogDir "stack.log"

function Write-StackLog([string]$Message) {
    Add-Content -Path $StackLog -Value "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $Message"
}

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
        -RedirectStandardOutput (Join-Path $LogDir "backend.out.log") `
        -RedirectStandardError (Join-Path $LogDir "backend.err.log") `
        -WindowStyle Hidden
    Write-StackLog "Started local backend on 127.0.0.1:8000"
}

if (-not (Test-Port 4040)) {
    $ngrok = Join-Path $env:APPDATA "npm\node_modules\ngrok\bin\ngrok.exe"
    $ngrokArgs = @("http", "8000", "--log=stdout", "--log-format=logfmt")
    if ($domain) {
        $ngrokArgs += @("--url", "https://$domain")
    }
    Start-Process -FilePath $ngrok -ArgumentList $ngrokArgs -WorkingDirectory $Root `
        -RedirectStandardOutput (Join-Path $LogDir "ngrok.out.log") `
        -RedirectStandardError (Join-Path $LogDir "ngrok.err.log") `
        -WindowStyle Hidden
    Write-StackLog "Started ngrok tunnel (domain: $(if ($domain) { $domain } else { 'random' }))"
    if (-not $domain) {
        Write-StackLog "WARN ngrok static domain not configured; the APK URL breaks if ngrok restarts"
    }
}

if (-not (Test-Port 3000)) {
    Start-Process -FilePath "cmd.exe" -ArgumentList "/c", "npm run start" -WorkingDirectory (Join-Path $Root "dashboard") `
        -RedirectStandardOutput (Join-Path $LogDir "dashboard.out.log") `
        -RedirectStandardError (Join-Path $LogDir "dashboard.err.log") `
        -WindowStyle Hidden
    Write-StackLog "Started dashboard on 127.0.0.1:3000"
}

if (-not (Wait-Health "http://127.0.0.1:8000/health")) {
    Write-StackLog "WARN local backend /health did not respond"
}

$publicUrl = $null
try {
    $tunnels = Invoke-RestMethod -Uri "http://127.0.0.1:4040/api/tunnels" -TimeoutSec 5
    $publicUrl = ($tunnels.tunnels | Where-Object { $_.public_url } | Select-Object -First 1).public_url
} catch {
}
if (-not $publicUrl) {
    Write-StackLog "WARN ngrok tunnel is not registered yet"
} elseif (-not (Wait-Health "$publicUrl/health")) {
    Write-StackLog "WARN public tunnel /health did not respond ($publicUrl); ngrok is reconnecting"
}

Write-StackLog "Stack check complete"
