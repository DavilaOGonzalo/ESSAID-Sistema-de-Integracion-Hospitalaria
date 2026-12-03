$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$backend = Join-Path $root 'ESSAID-ADMIN'
$frontend = Join-Path $backend 'frontend'
$runtime = Join-Path $root '.local-runtime'
$python = Join-Path $root '.venv-qa314\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $python)) { throw 'Ejecute primero tools/setup-python-environment.ps1.' }
$node = (Get-Command node.exe).Source
$supabaseConfigPath = Join-Path $runtime 'supabase-connections.dpapi.json'
if (Test-Path -LiteralPath $supabaseConfigPath) {
    . (Join-Path $root 'tools\load-local-supabase.ps1') -DatabaseTarget central
    Write-Host 'Panel conectado a Supabase PostgreSQL con SSL.'
} else {
    $env:DB_ENGINE = 'mysql'
    $env:DB_NAME = 'bd_essaid_central'
    $env:DB_USER = if ($env:DB_USER) { $env:DB_USER } else { 'root' }
    $env:DB_HOST = '127.0.0.1'
    $env:DB_PORT = if ($env:ESSAID_DB_PORT) { $env:ESSAID_DB_PORT } else { '3307' }
    if (-not $env:DB_PASSWORD) {
        $securePassword = Read-Host 'Contraseña MariaDBEssaid (3307)' -AsSecureString
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        try { $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    }
}
$env:ESSAID_IDENTITY_API_URL = 'http://127.0.0.1:8001'
$env:DEBUG = 'true'
$env:SECRET_KEY = [IO.File]::ReadAllText((Join-Path $runtime 'central-secret'))

if (-not (Get-NetTCPConnection -LocalPort 8004 -State Listen -ErrorAction SilentlyContinue)) {
    Start-Process -FilePath $python -ArgumentList @('manage.py', 'runserver', '127.0.0.1:8004', '--noreload', '--nothreading') -WorkingDirectory $backend -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime 'admin-integrated-out.log') -RedirectStandardError (Join-Path $runtime 'admin-integrated-error.log') | Out-Null
}
if (-not (Get-NetTCPConnection -LocalPort 5175 -State Listen -ErrorAction SilentlyContinue)) {
    Start-Process -FilePath $node -ArgumentList @('node_modules/vite/bin/vite.js') -WorkingDirectory $frontend -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime 'admin-react-integrated-out.log') -RedirectStandardError (Join-Path $runtime 'admin-react-integrated-error.log') | Out-Null
}
Write-Host 'Panel Admin integrado: http://localhost:5175/'
