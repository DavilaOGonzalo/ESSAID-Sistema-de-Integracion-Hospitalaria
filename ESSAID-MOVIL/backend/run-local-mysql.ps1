$ErrorActionPreference = "Stop"

$managedEnvironmentNames = @(
    "DB_ENGINE", "DB_NAME", "DB_USER", "DB_PASSWORD", "DB_HOST", "DB_PORT",
    "DEBUG", "ALLOWED_HOSTS", "SECRET_KEY"
)
$originalEnvironment = @{}
foreach ($name in $managedEnvironmentNames) {
    $originalEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, "Process")
}

$dbUser = Read-Host "Usuario MySQL con acceso a bd_essaid_central"
if ([string]::IsNullOrWhiteSpace($dbUser)) {
    throw "DB_USER es obligatorio."
}

$securePassword = Read-Host "Contraseña MySQL (déjala vacía solo si así está configurada)" -AsSecureString
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
try {
    $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
}
finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
}

$env:DB_ENGINE = "mysql"
$env:DB_NAME = "bd_essaid_central"
$env:DB_USER = $dbUser
$env:DB_HOST = "127.0.0.1"
$env:DB_PORT = "3306"
$env:DEBUG = "true"
$env:ALLOWED_HOSTS = if ($env:ESSAID_ALLOWED_HOSTS) { $env:ESSAID_ALLOWED_HOSTS } else { "localhost,127.0.0.1,10.0.2.2,10.68.49.24" }

$secretBytes = [byte[]]::new(64)
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $random.GetBytes($secretBytes)
}
finally {
    $random.Dispose()
}
$env:SECRET_KEY = [Convert]::ToBase64String($secretBytes)

$python = Join-Path (Split-Path -Parent (Split-Path -Parent $PSScriptRoot)) ".venv-qa314\Scripts\python.exe"
if (-not (Test-Path -LiteralPath $python)) {
    throw "Ejecute primero tools/setup-python-environment.ps1. No se encontró: $python"
}

Push-Location $PSScriptRoot
try {
    & $python manage.py shell -c "from django.db import connection; connection.ensure_connection(); print('Conexión MySQL confirmada:', connection.settings_dict['NAME'])"
    if ($LASTEXITCODE -ne 0) {
        throw "Django no pudo conectarse a bd_essaid_central; no se inició el servidor."
    }

    Write-Host "Backend móvil disponible en el puerto 8001 (emulador: http://10.0.2.2:8001; celular: http://10.68.49.24:8001)."
    Write-Host "Usa Ctrl+C para detenerlo. No se aplican migraciones ni se alteran usuarios."
    & $python manage.py runserver 0.0.0.0:8001
}
finally {
    Pop-Location
    foreach ($name in $managedEnvironmentNames) {
        $previousValue = $originalEnvironment[$name]
        if ($null -eq $previousValue) {
            Remove-Item "Env:$name" -ErrorAction SilentlyContinue
        }
        else {
            Set-Item "Env:$name" $previousValue
        }
    }
}
