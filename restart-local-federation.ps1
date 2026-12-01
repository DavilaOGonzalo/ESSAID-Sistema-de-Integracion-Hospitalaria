$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$runtime = Join-Path $root '.local-runtime'
$python = Join-Path $root '.venv-qa314\Scripts\python.exe'
$managed = @('DB_ENGINE','DB_NAME','DB_USER','DB_USERNAME','DB_PASSWORD','DB_HOST','DB_PORT','DEBUG','SECRET_KEY','ESSAID_DB_PORT')
$original = @{}
foreach ($name in $managed) { $original[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }

function Get-ListeningProcessIds([int]$port) {
    foreach ($line in (netstat -ano -p tcp | Select-String 'LISTENING')) {
        $fields = $line.ToString().Trim() -split '\s+'
        if ($fields.Count -ge 5 -and $fields[0] -eq 'TCP' -and $fields[1] -match ':(\d+)$' -and [int]$Matches[1] -eq $port) {
            [int]$fields[4]
        }
    }
}

try {
    if (-not (Test-Path -LiteralPath $python)) { throw 'No se encontró .venv-qa314; prepara primero el entorno Python.' }
    $dbUser = if ($env:DB_USER) { $env:DB_USER } elseif ($env:DB_USERNAME) { $env:DB_USERNAME } else { 'root' }
    $dbPort = if ($env:ESSAID_DB_PORT) { $env:ESSAID_DB_PORT } else { '3307' }
    $securePassword = Read-Host "Contraseña MariaDBEssaid ($dbPort). Se valida antes de reiniciar servicios" -AsSecureString
    $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
    try { $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }

    $env:DB_ENGINE = 'mysql'
    $env:DB_NAME = 'bd_essaid_central'
    $env:DB_USER = $dbUser
    $env:DB_USERNAME = $dbUser
    $env:DB_HOST = '127.0.0.1'
    $env:DB_PORT = $dbPort
    $env:ESSAID_DB_PORT = $dbPort
    $env:DEBUG = 'true'
    $env:SECRET_KEY = [IO.File]::ReadAllText((Join-Path $runtime 'mobile-secret'))

    Push-Location (Join-Path $root 'ESSAID-MOVIL\backend')
    try {
        & $python manage.py shell -c "from django.db import connection; connection.ensure_connection(); print('Conexión MySQL confirmada:', connection.settings_dict['NAME'])"
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo validar MariaDB; no se detuvieron los servicios.' }
    } finally { Pop-Location }

    $discovery = 'http://127.0.0.1:8180/realms/master/.well-known/openid-configuration'
    try { Invoke-RestMethod -Uri $discovery -TimeoutSec 5 | Out-Null }
    catch { throw 'Keycloak no responde en 127.0.0.1:8180. Inícialo con .\start-local-keycloak.ps1 antes de continuar.' }

    & $python (Join-Path $root 'tools\setup-local-keycloak.py')
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo refrescar la configuración del realm ESSAID.' }

    $expectedCommands = @{
        8000 = 'runserver 127.0.0.1:8000'
        8001 = 'runserver 0.0.0.0:8001'
        8081 = 'hospital-1-1.0.0.jar'
        8082 = 'hospital-2-1.0.0.jar'
        8083 = 'hospital-3-1.0.0.jar'
    }
    foreach ($port in $expectedCommands.Keys) {
        $listeners = @(Get-ListeningProcessIds ([int]$port) | Select-Object -Unique)
        foreach ($processId in $listeners) {
            $process = Get-CimInstance Win32_Process -Filter "ProcessId=$processId" -ErrorAction Stop
            $expectedProcess = if ($port -in @(8000,8001)) {
                # On some Windows setups WMI hides command lines, so scope these
                # two fixed Django service ports by executable name as well.
                $process.Name -eq 'python.exe'
            } else {
                $process.Name -eq 'java.exe' -and $process.CommandLine -like "*$($expectedCommands[$port])*"
            }
            if (-not $expectedProcess) {
                throw "El puerto $port pertenece a un proceso inesperado ($($process.Name)); no se detuvo."
            }
            Stop-Process -Id $processId -Force
        }
    }

    Get-CimInstance Win32_Process -Filter "Name='python.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -like '*manage.py run_sync_worker*' -and $_.CommandLine -like '*ESSAID-MOVIL*' } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
    Start-Sleep -Seconds 2

    & (Join-Path $root 'start-local-essaid.ps1')
    & (Join-Path $root 'start-local-hospitals.ps1')

    $expectedPorts = @(8000,8001,8081,8082,8083,8180)
    foreach ($port in $expectedPorts) {
        $deadline = (Get-Date).AddSeconds(90)
        while (-not (Get-ListeningProcessIds $port) -and (Get-Date) -lt $deadline) {
            Start-Sleep -Milliseconds 500
        }
        if (-not (Get-ListeningProcessIds $port)) {
            throw "El servicio no abrió el puerto $port. Revisa los logs en .local-runtime."
        }
    }
    Write-Host 'Federación local reiniciada. Refresca http://127.0.0.1:5174 para volver a probar.'
}
finally {
    foreach ($name in $managed) {
        $value = $original[$name]
        if ($null -eq $value) { Remove-Item "Env:$name" -ErrorAction SilentlyContinue }
        else { [Environment]::SetEnvironmentVariable($name, $value, 'Process') }
    }
}
