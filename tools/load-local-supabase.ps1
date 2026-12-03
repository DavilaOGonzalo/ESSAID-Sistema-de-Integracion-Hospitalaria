param(
    [Parameter(Mandatory=$true)]
    [ValidateSet('central','loayza','cayetano','dosdemayo')]
    [string]$DatabaseTarget
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$configPath = Join-Path $root '.local-runtime\supabase-connections.dpapi.json'
if (-not (Test-Path -LiteralPath $configPath)) {
    throw 'Falta la configuración local protegida de Supabase.'
}
$config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
$entry = $config.PSObject.Properties[$DatabaseTarget].Value
if (-not $entry) { throw "No existe la conexión local para $DatabaseTarget." }
$securePassword = ConvertTo-SecureString $entry.passwordDpapi
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
try { $plainPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }

$env:DB_ENGINE = 'postgresql'
$env:DB_NAME = [string]$entry.database
$env:DB_USER = [string]$entry.user
$env:DB_USERNAME = [string]$entry.user
$env:DB_PASSWORD = $plainPassword
$env:DB_HOST = [string]$entry.host
$env:DB_PORT = [string]$entry.port
$env:DB_SSLMODE = 'require'
$env:DB_CONN_MAX_AGE = '60'
$env:DB_URL = "jdbc:postgresql://$($entry.host):$($entry.port)/$($entry.database)?sslmode=require"
