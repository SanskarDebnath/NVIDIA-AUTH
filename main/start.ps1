$ErrorActionPreference = "Stop"

$Root = $PSScriptRoot
$BackendPath = Join-Path $Root "backend"
$FrontendPath = Join-Path $Root "frontend"
$BackendEnvPath = Join-Path $BackendPath ".env"

function Start-NovaWindow {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Script
    )

    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($Script))
    Start-Process powershell.exe -ArgumentList @(
        "-NoExit",
        "-ExecutionPolicy",
        "Bypass",
        "-EncodedCommand",
        $encoded
    )
}

if (-not (Test-Path $BackendPath)) {
    throw "Backend folder not found: $BackendPath"
}

if (-not (Test-Path $FrontendPath)) {
    throw "Frontend folder not found: $FrontendPath"
}

if (-not (Test-Path $BackendEnvPath)) {
    Write-Warning "backend\.env was not found. Add API keys to backend\.env or root .env."
}

$backendScript = @"
`$Host.UI.RawUI.WindowTitle = "Nova Backend"
Set-Location "$BackendPath"

Write-Host "Starting Nova Spring Boot backend..." -ForegroundColor Cyan
Write-Host "Backend reads API keys from backend\.env or root .env." -ForegroundColor DarkGray

`$machinePath = [Environment]::GetEnvironmentVariable("Path", "Machine")
`$userPath = [Environment]::GetEnvironmentVariable("Path", "User")
`$env:Path = @(`$machinePath, `$userPath) -join ";"

if (Test-Path ".\mvnw.cmd") {
    .\mvnw.cmd spring-boot:run
}
elseif (Get-Command mvnd -ErrorAction SilentlyContinue) {
    mvnd spring-boot:run
}
elseif (Get-Command mvn -ErrorAction SilentlyContinue) {
    mvn spring-boot:run
}
else {
    Write-Host ""
    Write-Host "Maven is not installed and backend\mvnw.cmd was not found." -ForegroundColor Yellow
    Write-Host "Install Maven or Maven Daemon, or ask Codex to add a Maven wrapper." -ForegroundColor Yellow
    Write-Host ""
    Read-Host "Press Enter to close"
}
"@

$frontendScript = @"
`$Host.UI.RawUI.WindowTitle = "Nova Frontend"
Set-Location "$FrontendPath"

Write-Host "Starting Nova React frontend..." -ForegroundColor Cyan

if (-not (Test-Path ".\node_modules")) {
    Write-Host "Installing frontend dependencies..." -ForegroundColor DarkGray
    npm.cmd install
}

npm.cmd run dev
"@

Start-NovaWindow -Script $backendScript
Start-Sleep -Seconds 2
Start-NovaWindow -Script $frontendScript

Write-Host "Nova startup launched." -ForegroundColor Green
Write-Host "Backend:  http://localhost:8080" -ForegroundColor DarkGray
Write-Host "Frontend: http://localhost:5173" -ForegroundColor DarkGray
