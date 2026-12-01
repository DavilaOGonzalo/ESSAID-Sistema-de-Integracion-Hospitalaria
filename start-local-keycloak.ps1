$ErrorActionPreference='Stop'
$keycloakPort=8180
if(Get-NetTCPConnection -LocalPort $keycloakPort -State Listen -ErrorAction SilentlyContinue){throw "El puerto $keycloakPort ya está ocupado; libéralo o cambia `$keycloakPort antes de iniciar Keycloak."}
$runtime=Join-Path $PSScriptRoot '.local-runtime\keycloak'
$installation=Join-Path $runtime 'keycloak-26.8.2'
if(-not(Test-Path (Join-Path $installation 'bin\kc.bat'))){throw 'No se encontró la distribución local autorizada de Keycloak.'}
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:JAVA_OPTS_APPEND='-Xms128m -Xmx512m'
$env:KC_BOOTSTRAP_ADMIN_USERNAME='essaid-local-admin'
$env:KC_BOOTSTRAP_ADMIN_PASSWORD=[IO.File]::ReadAllText((Join-Path $runtime 'bootstrap-password'))
Start-Process -FilePath (Join-Path $installation 'bin\kc.bat') -ArgumentList @('start-dev','--http-host=127.0.0.1',"--http-port=$keycloakPort") -WorkingDirectory $installation -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime 'keycloak-out.log') -RedirectStandardError (Join-Path $runtime 'keycloak-error.log') | Out-Null
Write-Host "Keycloak: iniciando en http://127.0.0.1:$keycloakPort; solo desarrollo local."
