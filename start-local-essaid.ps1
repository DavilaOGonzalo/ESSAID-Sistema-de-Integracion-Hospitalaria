$ErrorActionPreference = 'Stop'
$runtime = Join-Path $PSScriptRoot '.local-runtime'
$python = Join-Path $PSScriptRoot '.venv-qa314\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $python)) { throw 'Ejecute primero tools/setup-python-environment.ps1.' }
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$federationPath = Join-Path $runtime 'federation-env.json'
if (Test-Path -LiteralPath $federationPath) {
    $configuration = Get-Content -LiteralPath $federationPath -Raw | ConvertFrom-Json
    foreach ($property in $configuration.PSObject.Properties) { [Environment]::SetEnvironmentVariable($property.Name, $property.Value, 'Process') }
}
$supabaseConfigPath = Join-Path $runtime 'supabase-connections.dpapi.json'
$useSupabase = Test-Path -LiteralPath $supabaseConfigPath
if ($useSupabase) {
    . (Join-Path $PSScriptRoot 'tools\load-local-supabase.ps1') -DatabaseTarget central
    Write-Host 'Base remota Supabase: PostgreSQL con SSL.'
} else {
    $env:DB_HOST = '127.0.0.1'
    $env:DB_PORT = if ($env:ESSAID_DB_PORT) { $env:ESSAID_DB_PORT } else { '3307' }
    if (-not $env:DB_USER) { $env:DB_USER = 'root' }
    if (-not $env:DB_PASSWORD) {
        $securePassword = Read-Host 'Contraseña MariaDBEssaid (3307)' -AsSecureString
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        try { $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    }
    $env:DB_ENGINE = 'mysql'
}
$env:DEBUG = 'true'
$lanAddress = Get-NetRoute -DestinationPrefix '0.0.0.0/0' -ErrorAction SilentlyContinue |
    Sort-Object RouteMetric, InterfaceMetric |
    ForEach-Object { Get-NetIPAddress -InterfaceIndex $_.InterfaceIndex -AddressFamily IPv4 -ErrorAction SilentlyContinue } |
    Where-Object { $_.IPAddress -notmatch '^(127|169)\.' } |
    Select-Object -First 1 -ExpandProperty IPAddress
$env:ALLOWED_HOSTS = if ($env:ESSAID_ALLOWED_HOSTS) { $env:ESSAID_ALLOWED_HOSTS } else { (@('localhost','127.0.0.1','10.0.2.2',$lanAddress) | Where-Object { $_ }) -join ',' }
$env:ESSAID_IDENTITY_API_URL = 'http://127.0.0.1:8001'
$env:ESSAID_CENTRAL_API_URL = 'http://127.0.0.1:8000'
foreach ($service in @(
    @{Name='mobile'; Folder='ESSAID-MOVIL\backend'; Database='bd_essaid_central'; Port=8001},
    @{Name='central'; Folder='ESSAID-ADMIN'; Database='bd_essaid_central'; Port=8000}
)) {
    if (Get-NetTCPConnection -LocalPort $service.Port -State Listen -ErrorAction SilentlyContinue) {
        Write-Host "$($service.Name): puerto $($service.Port) ya ocupado; conserva la instancia existente."
        continue
    }
    $secretPath = Join-Path $runtime ($service.Name + '-secret')
    if (-not (Test-Path -LiteralPath $secretPath)) {
        $bytes = New-Object byte[] 64
        $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
        [IO.File]::WriteAllText($secretPath, [Convert]::ToBase64String($bytes))
    }
    $env:SECRET_KEY = [IO.File]::ReadAllText($secretPath)
    $env:DB_NAME = if ($useSupabase) { 'postgres' } else { $service.Database }
    $folder = Join-Path $PSScriptRoot $service.Folder
    Push-Location $folder
    try {
        & $python manage.py shell -c "from django.db import connection; connection.ensure_connection(); print('Base conectada:', connection.settings_dict['NAME'])"
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo conectar a la base ESSAID configurada.' }
    } finally { Pop-Location }
    $bindAddress = if ($service.Name -eq 'mobile') { '0.0.0.0' } else { '127.0.0.1' }
    Start-Process -FilePath $python -ArgumentList @('manage.py', 'runserver', "${bindAddress}:$($service.Port)", '--noreload', '--nothreading') -WorkingDirectory $folder -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime ($service.Name + '-out.log')) -RedirectStandardError (Join-Path $runtime ($service.Name + '-error.log')) | Out-Null
    Write-Host "$($service.Name): http://${bindAddress}:$($service.Port)"
}
$workerFolder=Join-Path $PSScriptRoot 'ESSAID-MOVIL\backend'
$workers=Get-CimInstance Win32_Process -Filter "Name='python.exe'" -ErrorAction SilentlyContinue | Where-Object {$_.CommandLine -like "*$workerFolder*" -and $_.CommandLine -like '*run_sync_worker*'}
if(-not $workers){
    $env:DB_NAME='bd_essaid_central'
    $env:SECRET_KEY=[IO.File]::ReadAllText((Join-Path $runtime 'mobile-secret'))
    Start-Process -FilePath $python -ArgumentList @('manage.py','run_sync_worker') -WorkingDirectory $workerFolder -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime 'sync-worker-out.log') -RedirectStandardError (Join-Path $runtime 'sync-worker-error.log') | Out-Null
    Write-Host 'Worker de reconciliación hospitalaria: iniciado.'
}
