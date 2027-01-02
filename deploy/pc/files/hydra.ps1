# T441 (docs/PC.md). HYDRA on one Windows PC: start, stop, new. Called by the three .bat files. Windows PowerShell 5.1, nothing to install except Docker Desktop.
# What must last is in %LOCALAPPDATA%\HYDRA\hydra.env (the passwords of the database, made here), so a newer zip in another folder finds the same data.
# The password of the three people is made here, shown once, and written nowhere.
param([Parameter(Mandatory = $true)][ValidateSet('start', 'stop', 'new')][string]$What)

$ErrorActionPreference = 'Continue'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$home_ = if ($env:HYDRA_HOME) { $env:HYDRA_HOME } else { Join-Path $env:LOCALAPPDATA 'HYDRA' }
$file = Join-Path $home_ 'hydra.env'
$compose = Join-Path $here 'compose.yml'
$version = (Get-Content (Join-Path $here 'VERSION') -TotalCount 1).Trim()
$firstPort = 8090

function Say([string]$text, [string]$color = 'Gray') { Write-Host "  $text" -ForegroundColor $color }
function Stop-With([string[]]$lines) { Write-Host ''; Say $lines[0] 'Yellow'; $lines | Select-Object -Skip 1 | ForEach-Object { Say $_ }; exit 1 }

function New-Word([int]$length, [string]$letters) {
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create(); $b = New-Object byte[] 1; $out = ''
    $limit = 256 - (256 % $letters.Length) # every letter has the same chance
    while ($out.Length -lt $length) { $rng.GetBytes($b); if ($b[0] -lt $limit) { $out += $letters[$b[0] % $letters.Length] } }
    $rng.Dispose(); return $out
}
function New-Key { New-Word 48 '0123456789abcdef' }
function New-Password { $l = 'abcdefghjkmnpqrstuvwxyz23456789'; return ((1..3 | ForEach-Object { New-Word 4 $l }) -join '-') } # no letter that looks like another

function Read-State { $s = @{}; if (Test-Path $file) { Get-Content $file | ForEach-Object { if ($_ -match '^([A-Z_]+)=(.*)$') { $s[$Matches[1]] = $Matches[2] } } }; return $s }
function Write-State($s) {
    New-Item -ItemType Directory -Force -Path $home_ | Out-Null
    $s.Keys | Sort-Object | ForEach-Object { "$_=$($s[$_])" } | Set-Content -Path "$file.new" -Encoding ASCII
    Move-Item -Force "$file.new" $file
}
function Invoke-Compose { & docker compose --project-directory $here -f $compose @args }

function Assert-Docker {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Stop-With 'Docker Desktop is not on this computer.', '1. Open https://www.docker.com/products/docker-desktop and install it. It is free for a small company.', '2. Restart the computer if it asks. Open Docker Desktop once.', '3. Double-click DEMARRER again.'
    }
    $kind = & docker info --format '{{.OSType}}' 2>$null
    if ($LASTEXITCODE -ne 0) {
        $app = "$env:ProgramFiles\Docker\Docker\Docker Desktop.exe"
        if ($env:ProgramFiles -and (Test-Path $app)) {
            Say 'Docker Desktop is closed. HYDRA opens it, please wait (1 to 3 minutes)...'
            Start-Process $app
            foreach ($i in 1..60) { Start-Sleep 3; $kind = & docker info --format '{{.OSType}}' 2>$null; if ($LASTEXITCODE -eq 0) { break } }
        }
        if ($LASTEXITCODE -ne 0) { Stop-With 'Docker Desktop is closed.', '1. Open Docker Desktop from the Start menu.', '2. Wait until it says "Engine running" (bottom left).', '3. Double-click the same file again.' }
    }
    if ("$kind".Trim() -ne 'linux') { Stop-With 'Docker Desktop is set to "Windows containers". HYDRA needs the other kind.', 'Right-click the whale near the clock, choose "Switch to Linux containers", wait, and try again.' }
}

function Test-PortFree([int]$port) {
    try { $l = New-Object System.Net.Sockets.TcpListener ([System.Net.IPAddress]::Loopback, $port); $l.ExclusiveAddressUse = $true; $l.Start(); $l.Stop(); return $true } catch { return $false }
}
function Select-Port($state) {
    if ($state['HYDRA_PORT'] -and (Invoke-Compose ps -q --status running web 2>$null)) { return [int]$state['HYDRA_PORT'] } # it is HYDRA itself
    $wanted = if ($state['HYDRA_PORT']) { [int]$state['HYDRA_PORT'] } else { $firstPort }
    foreach ($p in @($wanted) + ($firstPort..($firstPort + 9))) {
        if (Test-PortFree $p) { if ($p -ne $wanted) { Say "Port $wanted is taken by another program. HYDRA takes $p." 'Yellow' }; return $p }
    }
    Stop-With "The ports $firstPort to $($firstPort + 9) are all taken by other programs.", 'Close the other programs, or restart the computer, and double-click DEMARRER again.'
}

function Import-Images {
    $missing = 'db', 'api', 'web' | Where-Object { -not (& docker images -q "hydra-pc-${_}:$version" 2>$null) }
    if (-not $missing) { return }
    Say 'HYDRA is put into Docker. Only the first time: 1 to 5 minutes...'
    & docker load -q -i (Join-Path $here 'images.tar.gz') | Out-Null
    if ($LASTEXITCODE -ne 0) { Stop-With 'The file of HYDRA could not be read.', 'The disk may be full (5 GB free are needed), or the download was cut: download the zip again.' }
}

function Save-Journal { $log = Join-Path $home_ 'last-problem.txt'; Invoke-Compose logs --no-color --tail 300 2>&1 | Out-File -Encoding UTF8 $log; return $log }

function Start-Hydra($state, [string]$password) {
    foreach ($k in $state.Keys) { Set-Item "env:$k" $state[$k] }
    $env:HYDRA_VERSION = $version; $env:HYDRA_DEMO_PASSWORD = $password
    Say 'HYDRA starts. Please wait, 1 to 3 minutes...'
    Invoke-Compose up -d --quiet-pull 2>&1 | Out-File -Encoding UTF8 (Join-Path $home_ 'last-start.txt')
    if ($LASTEXITCODE -ne 0) { $log = Save-Journal; Stop-With 'Docker could not start HYDRA.', 'Restart Docker Desktop, then double-click DEMARRER again.', "If it happens again, send these two files: $home_\last-start.txt and $log" }
    $url = "http://localhost:$($state['HYDRA_PORT'])"; $round = $state['HYDRA_ROUND']
    foreach ($i in 1..150) {
        Start-Sleep 2
        $log = (Invoke-Compose logs --no-color --no-log-prefix --since 15m api 2>$null) -join "`n"
        if ($log -match 'APPLICATION FAILED TO START|Application run failed') { break }
        if (-not $password -or $log -match "\[DemoTestCompany\] round $round is ready") { # a new company is ready when its journal says it
            try { if ((Invoke-WebRequest -UseBasicParsing -TimeoutSec 10 "$url/health").StatusCode -eq 200) { return $url } } catch { }
        }
    }
    $log = Save-Journal
    Stop-With 'HYDRA did not start.', 'Nothing that you did is lost. Double-click ARRETER, then DEMARRER.', "If it happens again, send this file: $log"
}

function Open-Hydra([string]$url) { if (-not $env:HYDRA_NO_WAIT) { Start-Process $url } }

function New-Company($state) {
    $password = New-Password
    $state['HYDRA_ROUND'] = [string]([int]$state['HYDRA_ROUND'] + 1); $state['HYDRA_READY'] = 'no'; Write-State $state
    $url = Start-Hydra $state $password
    $state['HYDRA_READY'] = 'yes'; Write-State $state
    Write-Host ''
    Say 'HYDRA is ready.' 'Green'
    Say "Address   : $url   (this computer only)"
    Say "Password  : $password" 'Cyan'
    Say 'WRITE THE PASSWORD ON PAPER NOW. It is shown once and kept nowhere.' 'Yellow'
    Write-Host ''
    Say 'The same password for the three people:'
    Say '  gerant.essai@demo.hydra.tn   the owner: begin with this one'
    Say '  bureau.essai@demo.hydra.tn   the office'
    Say '  chef.essai@demo.hydra.tn     the site'
    Write-Host ''
    Say 'To stop: ARRETER.   To come back tomorrow: DEMARRER.   To begin again: NOUVEL-ESSAI.'
    Open-Hydra $url
}

Write-Host ''
Assert-Docker
$state = Read-State
$env:HYDRA_VERSION = $version
foreach ($k in 'HYDRA_DB_OWNER_PASSWORD', 'HYDRA_DB_APP_PASSWORD', 'HYDRA_SECRET_KEY', 'HYDRA_PORT', 'HYDRA_ROUND') { Set-Item "env:$k" $(if ($state[$k]) { $state[$k] } else { '0' }) } # compose reads them for every command

if ($What -eq 'stop') {
    if (-not $state['HYDRA_ROUND']) { Stop-With 'HYDRA was never started on this computer.', 'Double-click DEMARRER.' }
    Invoke-Compose stop 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) { Stop-With 'HYDRA could not be stopped.', 'Close Docker Desktop: it stops HYDRA too. Nothing is lost.' }
    Say 'HYDRA is stopped. What you did is kept.' 'Green'; Say 'To come back: DEMARRER.'
    exit 0
}

if (-not $state['HYDRA_DB_OWNER_PASSWORD']) {
    if (& docker volume ls -q --filter 'name=^hydra-pc_db$' 2>$null) {
        Stop-With 'HYDRA was already used on this computer, but its key file is gone.', "The file is $file. If you have a copy, put it back.", 'If not, the old trial cannot be opened. To erase it: docker compose -p hydra-pc down -v', 'then double-click DEMARRER.'
    }
    $state = @{ HYDRA_DB_OWNER_PASSWORD = (New-Key); HYDRA_DB_APP_PASSWORD = (New-Key); HYDRA_SECRET_KEY = (New-Key); HYDRA_ROUND = '0'; HYDRA_READY = 'no' }
}
$state['HYDRA_PORT'] = [string](Select-Port $state)
Import-Images
Write-State $state
if ($What -eq 'new' -or $state['HYDRA_READY'] -ne 'yes') { New-Company $state; exit 0 } # a start that was cut before the password was shown takes a new company too
$url = Start-Hydra $state ''
Write-Host ''
Say 'HYDRA is ready.' 'Green'
Say "Address   : $url   (this computer only)"
Say 'The password is the one you wrote on paper. Lost? NOUVEL-ESSAI makes a new company with a new password.'
Open-Hydra $url
