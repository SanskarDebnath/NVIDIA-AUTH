$ErrorActionPreference = "Continue"

$Root = $PSScriptRoot
$Ports = @(8080, 5173)
$Stopped = New-Object System.Collections.Generic.HashSet[int]

function Stop-NovaProcess {
    param(
        [Parameter(Mandatory = $true)]
        [int] $ProcessId,

        [string] $Reason = "matched stop rule"
    )

    if ($ProcessId -eq $PID) {
        return
    }

    if ($Stopped.Contains($ProcessId)) {
        return
    }

    $process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if (-not $process) {
        return
    }

    Write-Host ("Stopping PID {0} ({1}) - {2}" -f $ProcessId, $process.ProcessName, $Reason) -ForegroundColor Yellow
    Stop-Process -Id $ProcessId -Force -ErrorAction SilentlyContinue
    [void] $Stopped.Add($ProcessId)
}

function Stop-PortListener {
    param(
        [Parameter(Mandatory = $true)]
        [int] $Port
    )

    $listeners = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    if (-not $listeners) {
        Write-Host ("Port {0} is already free." -f $Port) -ForegroundColor DarkGray
        return
    }

    foreach ($listener in $listeners) {
        Stop-NovaProcess -ProcessId $listener.OwningProcess -Reason ("listening on port {0}" -f $Port)
    }
}

function Stop-ProjectProcesses {
    $escapedRoot = [Regex]::Escape($Root)
    $processes = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |
        Where-Object {
            $_.ProcessId -ne $PID -and
            $_.CommandLine -and
            $_.CommandLine -match $escapedRoot -and
            (
                $_.Name -in @("java.exe", "node.exe", "npm.cmd", "npm.exe", "mvn.cmd", "mvnd.cmd") -or
                $_.CommandLine -match "spring-boot:run|vite|npm(.cmd)? run dev|mvn(d|w)?(.cmd)?"
            )
        }

    foreach ($process in $processes) {
        Stop-NovaProcess -ProcessId $process.ProcessId -Reason "started from this project"
    }
}

function Stop-NovaWindows {
    Get-Process -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowTitle -in @("Nova Backend", "Nova Frontend") } |
        ForEach-Object {
            Stop-NovaProcess -ProcessId $_.Id -Reason ("window title '{0}'" -f $_.MainWindowTitle)
        }
}

Write-Host "Stopping Nova backend/frontend..." -ForegroundColor Cyan

foreach ($port in $Ports) {
    Stop-PortListener -Port $port
}

Stop-ProjectProcesses
Stop-NovaWindows

Start-Sleep -Milliseconds 300

foreach ($port in $Ports) {
    $stillListening = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    if ($stillListening) {
        Write-Host ("Port {0} is still in use." -f $port) -ForegroundColor Red
    }
    else {
        Write-Host ("Port {0} is free." -f $port) -ForegroundColor Green
    }
}

Write-Host "Stop complete." -ForegroundColor Green
