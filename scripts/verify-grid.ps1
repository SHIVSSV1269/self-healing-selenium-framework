# Post-reboot verification of the Dockerised Grid.
#
#   powershell -ExecutionPolicy Bypass -File scripts\verify-grid.ps1
#
# Starts Docker Desktop if it isn't running, waits for the engine, boots the compose
# Grid, and runs the healing suite against it on Chrome and Firefox.

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'D:\SDET-Tools\jdk-21.0.12+8'
$env:Path = "$env:JAVA_HOME\bin;D:\SDET-Tools\apache-maven-3.9.9\bin;C:\Program Files\Docker\Docker\resources\bin;$env:Path"
Set-Location (Split-Path $PSScriptRoot -Parent)

function Wait-For($what, [scriptblock]$test, [int]$seconds = 180) {
    Write-Host "waiting for $what..." -NoNewline
    for ($i = 0; $i -lt $seconds; $i++) {
        try { if (& $test) { Write-Host " ok ($i s)"; return $true } } catch { }
        Start-Sleep -Seconds 1
        if ($i % 10 -eq 0) { Write-Host '.' -NoNewline }
    }
    Write-Host " TIMED OUT"
    return $false
}

# --- 1. Docker engine -------------------------------------------------------
if (-not (docker info 2>$null)) {
    $desktop = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
    if (Test-Path $desktop) {
        Write-Host 'starting Docker Desktop...'
        Start-Process $desktop
    }
}
if (-not (Wait-For 'docker engine' { docker info 2>$null | Out-Null; $LASTEXITCODE -eq 0 } 240)) {
    Write-Error 'Docker engine did not come up. Open Docker Desktop manually and re-run.'
}
docker version --format 'client {{.Client.Version}} / server {{.Server.Version}}'

# --- 2. Grid ----------------------------------------------------------------
Write-Host "`n=== booting compose grid ==="
docker compose up -d --wait
docker compose ps

if (-not (Wait-For 'grid hub' {
        (Invoke-RestMethod 'http://localhost:4444/wd/hub/status' -TimeoutSec 3).value.ready
    } 120)) {
    docker compose logs --tail=100
    Write-Error 'Grid hub never reported ready.'
}

# --- 3. The suite -----------------------------------------------------------
# app.host is host.docker.internal here: the app server runs on the host, the
# browser runs inside a container and has to reach back out to it.
foreach ($browser in 'chrome', 'firefox') {
    Write-Host "`n=== baseline v1 on $browser ==="
    Remove-Item '.healing\heal-cache.json' -Force -ErrorAction SilentlyContinue
    mvn -B test "-Dapp.version=v1" "-Dgrid.url=http://localhost:4444" "-Dapp.host=host.docker.internal" "-Dbrowser=$browser"
    if ($LASTEXITCODE -ne 0) { Write-Error "baseline failed on $browser" }

    Write-Host "`n=== healing v2 on $browser ==="
    Remove-Item '.healing\heal-cache.json' -Force -ErrorAction SilentlyContinue
    mvn -B test "-Dapp.version=v2" "-Dgrid.url=http://localhost:4444" "-Dapp.host=host.docker.internal" "-Dbrowser=$browser"
    if ($LASTEXITCODE -ne 0) { Write-Error "healing run failed on $browser" }
}

Write-Host "`n=== regression guard (must FAIL) ==="
mvn -B test "-Dapp.version=v3-regression" "-Dgrid.url=http://localhost:4444" "-Dapp.host=host.docker.internal"
if ($LASTEXITCODE -eq 0) {
    Write-Error 'v3-regression PASSED. Healing masked a deleted element — that is a real defect.'
}
Write-Host 'correct: suite failed on the deleted button rather than rebinding it.'

Write-Host "`nAll green. Tear down with:  docker compose down"
