# T441: a person in front of the three files, on Windows (the real .bat) or on Linux (hydra.ps1). Needs Docker with Linux containers.
#   try.ps1 <folder of the zip, opened>        Invented company only. Ends with « ALL GREEN » or the first fault.
param([Parameter(Mandatory = $true)][string]$Folder)
$ErrorActionPreference = 'Stop'
$env:HYDRA_NO_WAIT = '1'; $windows = $env:OS -eq 'Windows_NT'
$env:HYDRA_HOME = Join-Path ([System.IO.Path]::GetTempPath()) ("hydra home " + [guid]::NewGuid().ToString('N').Substring(0, 6))   # with a space, as « C:\Users\Jean Dupont »
$words = @{ DEMARRER = 'start'; ARRETER = 'stop'; 'NOUVEL-ESSAI' = 'new' }
function Press([string]$name) {
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    if ($windows) { $out = & cmd /c "`"$Folder\$name.bat`"" 2>&1 } else { $out = & /opt/pwsh/pwsh -NoProfile -File "$Folder/files/hydra.ps1" $words[$name] 2>&1 }
    $script:code = $LASTEXITCODE; $ErrorActionPreference = $old
    $script:said = ($out | ForEach-Object { "$_" }) -join "`n"
    Write-Host "--- $name (exit $code)"; Write-Host ($said -replace '(Password\s+: )\S+', '$1(hidden)')
}
function Must($right, [string]$what) { if ($right) { Write-Host "OK    $what" } else { Write-Host "FAULT $what"; exit 1 } }
function Word { if ($said -match 'Password\s+: (\S+)') { $Matches[1] } else { '' } }
function Address { if ($said -match '(http://localhost:\d+)') { $Matches[1] } else { '' } }
function Enter([string]$url, [string]$password) {                 # the status of the sign-in, then the chantiers
    $s = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    Invoke-WebRequest -UseBasicParsing -WebSession $s "$url/api/auth/password-policy" | Out-Null
    $t = ($s.Cookies.GetCookies($url) | Where-Object { $_.Name -eq 'XSRF-TOKEN' }).Value
    try { Invoke-WebRequest -UseBasicParsing -WebSession $s -Method Post -ContentType 'application/json' -Headers @{ 'X-XSRF-TOKEN' = $t; Origin = $url } -Body (@{ email = 'gerant.essai@demo.hydra.tn'; password = $password } | ConvertTo-Json) "$url/api/auth/login" | Out-Null } catch { return 'refused' }
    (Invoke-WebRequest -UseBasicParsing -WebSession $s "$url/api/projects").Content
}

# 1. Docker closed: the words, and nothing else
$host_ = $env:DOCKER_HOST; $env:DOCKER_HOST = 'tcp://127.0.0.1:9'
Press 'DEMARRER'; Must ($code -ne 0 -and $said -match 'Docker Desktop is closed') 'Docker closed: said in clear words'
if ($host_) { $env:DOCKER_HOST = $host_ } else { Remove-Item env:DOCKER_HOST }
# 2. Never started
Press 'ARRETER'; Must ($code -ne 0 -and $said -match 'never started') 'Stop before the first start: said'
# 3. The port is taken by another program
$other = New-Object System.Net.Sockets.TcpListener ([System.Net.IPAddress]::Loopback, 8090); $other.Start()
Press 'DEMARRER'; $one = Word; $url = Address
Must ($code -eq 0 -and $one) 'First start: ready, a password is shown'
Must ($said -match 'Port 8090 is taken' -and $url -eq 'http://localhost:8091') 'Port taken: said, and another one is used'
$other.Stop()
Must (([string](Invoke-WebRequest -UseBasicParsing "$url/projects").Content) -match '<app-root') 'The pages open'
Must ((Enter $url $one) -match 'ESSAI-01') 'The owner signs in and sees the chantier of the test'
Must ((Enter $url 'wrong-word-here') -eq 'refused') 'A wrong password is refused'
$doors = (& docker ps --filter 'name=hydra-pc' --format '{{.Ports}}') -join ' '
Must ($doors -match '127\.0\.0\.1:8091' -and $doors -notmatch '0\.0\.0\.0|\[::\]') 'The only door is this computer'
Must (-not (Select-String -Path (Join-Path $env:HYDRA_HOME '*') -SimpleMatch $one)) 'The password is in no file'
# 4. Stop, start: the same company, the same password, no password shown, none left in Docker
Press 'ARRETER'; Must ($code -eq 0 -and -not (& docker ps -q --filter 'name=hydra-pc')) 'Stopped'
Press 'DEMARRER'; Must ($code -eq 0 -and -not (Word) -and (Enter (Address) $one) -match 'ESSAI-01') 'Started again: same company, same password'
Must (-not ((& docker inspect hydra-pc-api-1) -match [regex]::Escape($one))) 'The password is no longer in Docker'
# 5. A new trial
Press 'NOUVEL-ESSAI'; $two = Word; $url = Address
Must ($code -eq 0 -and $two -and $two -ne $one) 'New trial: another password'
Must ((Enter $url $two) -match 'ESSAI-01') 'The new company opens'
Must ((Enter $url $one) -eq 'refused') 'The old password is refused'
# 6. The key file is lost: nothing is erased, the words say what to do
Rename-Item (Join-Path $env:HYDRA_HOME 'hydra.env') 'kept.env'
Press 'DEMARRER'; Must ($code -ne 0 -and $said -match 'key file is gone') 'Key file lost: said, nothing erased'
Rename-Item (Join-Path $env:HYDRA_HOME 'kept.env') 'hydra.env'
Write-Host 'ALL GREEN'
