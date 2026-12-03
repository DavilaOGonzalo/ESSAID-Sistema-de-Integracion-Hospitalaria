$ErrorActionPreference='Stop'
$runtime=Join-Path $PSScriptRoot '.local-runtime'
$settingsFile=Join-Path $runtime 'federation-env.json'
if (-not (Test-Path $settingsFile)) { throw 'Primero configure Keycloak con tools/setup-local-keycloak.py.' }
$configuration=Get-Content $settingsFile -Raw | ConvertFrom-Json
foreach ($property in $configuration.PSObject.Properties) { [Environment]::SetEnvironmentVariable($property.Name,$property.Value,'Process') }
$java=Join-Path 'C:\Program Files\Android\Android Studio\jbr' 'bin\java.exe'
if (-not (Test-Path $java)) { $java=(Get-Command java.exe).Source }
$supabaseConfigPath=Join-Path $runtime 'supabase-connections.dpapi.json'
$useSupabase=Test-Path -LiteralPath $supabaseConfigPath
if(-not $useSupabase){
    if (-not $env:DB_USERNAME) { $env:DB_USERNAME=if($env:DB_USER){$env:DB_USER}else{'root'} }
    if (-not $env:DB_PASSWORD) {
        $securePassword = Read-Host 'Contraseña MariaDBEssaid (3307)' -AsSecureString
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        try { $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    }
    $dbPort = if ($env:ESSAID_DB_PORT) { $env:ESSAID_DB_PORT } else { '3307' }
}
$databaseServices=@('loayza','cayetano','dosdemayo')
$databases = @('hospital_nacional_arzobispo_loayza','hospital_nacional_cayetano_heredia','hospital_nacional_dos_de_mayo')
foreach ($number in 1..3) {
    $port=8080+$number
    if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) { Write-Host "Hospital ${number}: puerto ocupado; se conserva la instancia existente."; continue }
    $folder=Join-Path $PSScriptRoot "ESSAID-HOSPITALES\hospital-$number"
    $jar=Join-Path $folder "target\hospital-$number-1.0.0.jar"
    if (-not (Test-Path $jar)) { throw "Compile primero hospital-$number." }
    $env:SERVER_PORT=[string]$port
    $database = $databases[$number - 1]
    if($useSupabase){
        . (Join-Path $PSScriptRoot 'tools\load-local-supabase.ps1') -DatabaseTarget $databaseServices[$number - 1]
        $env:SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT='org.hibernate.dialect.PostgreSQLDialect'
    } else {
        $env:DB_URL="jdbc:mariadb://127.0.0.1:$dbPort/$($database)?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Lima"
        $env:SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT='org.hibernate.dialect.MariaDBDialect'
    }
    $env:AUDIENCE="hospital-$number-api"
    $env:TRUSTED_CLIENT_ID='essaid-mobile-backend'
    Start-Process -FilePath $java -ArgumentList @('-Xms64m','-Xmx256m','-Duser.timezone=America/Lima','-jar',$jar) -WorkingDirectory $folder -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime "hospital-$number-out.log") -RedirectStandardError (Join-Path $runtime "hospital-$number-error.log") | Out-Null
    Write-Host "Hospital ${number}: iniciando en http://127.0.0.1:$port"
}
