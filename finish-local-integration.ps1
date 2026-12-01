param([switch]$InstallApk, [switch]$VerifyFlow)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath($PSScriptRoot)
$runtime=Join-Path $root '.local-runtime'
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
if(-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))){throw 'No se encontró el JBR de Android Studio.'}
$mobilePython=Join-Path $root 'ESSAID-MOVIL\backend\.venv\Scripts\python.exe'
$maven=Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE '.m2\wrapper\dists\apache-maven-3.9.11') -Filter mvn.cmd -Recurse | Select-Object -First 1
$gradle=Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-9.4.1-bin') -Filter gradle.bat -Recurse | Select-Object -First 1
if(-not $maven -or -not $gradle){throw 'No se encontraron Maven 3.9.11 y Gradle 9.4.1 existentes. No se descargarán programas.'}
if(-not (Test-Path -LiteralPath $mobilePython)){throw 'Falta el entorno virtual móvil existente.'}
Push-Location $root
try{
    # Stop only verified processes whose full command line belongs to this copy.
    $processes=Get-CimInstance Win32_Process | Where-Object {
        $_.CommandLine -and $_.CommandLine.Contains($root) -and (
            ($_.Name -eq 'python.exe' -and $_.CommandLine -match 'runserver|run_sync_worker') -or
            ($_.Name -eq 'java.exe' -and $_.CommandLine -match 'hospital-[123]-1\.0\.0\.jar')
        )
    }
    foreach($process in $processes){
        try{Stop-Process -Id $process.ProcessId -ErrorAction Stop}
        catch{if(Get-Process -Id $process.ProcessId -ErrorAction SilentlyContinue){throw}}
    }
    & $mobilePython (Join-Path $root 'tools\apply-local-migrations.py')
    if($LASTEXITCODE -ne 0){throw 'No se completaron el respaldo/migraciones. Consulte el error; no continúe sin resolverlo.'}
    foreach($number in 1..3){
        # Copies of generated resource files may retain the read-only file attribute.
        # Only clear that attribute below this project's generated target directory; no ACL changes.
        $target=Join-Path $root "ESSAID-HOSPITALES\hospital-$number\target"
        if(Test-Path -LiteralPath $target){
            Get-ChildItem -LiteralPath $target -File -Recurse | Where-Object {$_.IsReadOnly} | ForEach-Object {$_.IsReadOnly=$false}
        }
        & $maven.FullName -o "-Dmaven.repo.local=$root\.m2-cache" -f "ESSAID-HOSPITALES\hospital-$number\pom.xml" '-Dmaven.test.skip=true' package
        if($LASTEXITCODE -ne 0){throw "Falló la compilación del hospital $number."}
    }
    # Reuse only existing dependencies; no tests, global installs or network downloads.
    $env:GRADLE_USER_HOME=Join-Path $root '.gradle-cache'
    $env:ANDROID_USER_HOME=Join-Path $runtime 'android-user'
    $env:ANDROID_HOME=Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if(-not(Test-Path -LiteralPath $env:ANDROID_HOME)){throw 'No se encontró el SDK Android existente.'}
    $env:JAVA_OPTS='-Xmx2048m -Dfile.encoding=UTF-8 -Duser.country=PE -Duser.language=es -Duser.variant='
    $signingArguments=@()
    $debugKey=Join-Path $env:USERPROFILE '.android\debug.keystore'
    if(Test-Path -LiteralPath $debugKey){$signingArguments+="-Pessaid.debugStoreFile=$debugKey"}
    & $gradle.FullName -p ESSAID-MOVIL --offline --no-daemon --no-configuration-cache '-Dorg.gradle.jvmargs=-Xmx2048m -Xms64m -Dfile.encoding=UTF-8 -Duser.country=PE -Duser.language=es -Duser.variant' '-Pkotlin.compiler.execution.strategy=in-process' @signingArguments assembleDebug
    if($LASTEXITCODE -ne 0){throw 'No se generó el APK; consulte el error de Gradle.'}
    Push-Location (Join-Path $root 'ESSAID-ADMIN\frontend')
    try{
        & node node_modules/vite/bin/vite.js build
        if($LASTEXITCODE -ne 0){throw 'Falló la compilación React.'}
    }finally{Pop-Location}
    & (Join-Path $root 'start-local-keycloak.ps1')
    & (Join-Path $root 'start-local-hospitals.ps1')
    & (Join-Path $root 'start-local-essaid.ps1')
    # Bounded readiness check. An HTTP 401 confirms a protected API is responding.
    $urls=@('http://127.0.0.1:8080/realms/essaid/.well-known/openid-configuration',
        'http://127.0.0.1:8081/api/servicios','http://127.0.0.1:8082/api/servicios','http://127.0.0.1:8083/api/servicios',
        'http://127.0.0.1:8001/api/patient/profile/','http://127.0.0.1:8000/api/central/fhir/resources/')
    $deadline=(Get-Date).AddSeconds(90)
    do{
        $waiting=@()
        foreach($url in $urls){
            try{$response=Invoke-WebRequest -Uri $url -TimeoutSec 2 -SkipHttpErrorCheck; if([int]$response.StatusCode -notin @(200,401,403)){$waiting+=$url}}
            catch{$waiting+=$url}
        }
        if($waiting.Count -eq 0){break}
        Start-Sleep -Seconds 2
    }while((Get-Date) -lt $deadline)
    if($waiting.Count){throw ('Servicios sin respuesta válida: '+($waiting -join ', '))}
    if(-not (Get-NetTCPConnection -LocalPort 5173 -State Listen -ErrorAction SilentlyContinue)){
        Start-Process -FilePath (Get-Command node.exe).Source -ArgumentList @('node_modules/vite/bin/vite.js','--host','127.0.0.1') -WorkingDirectory (Join-Path $root 'ESSAID-ADMIN\frontend') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime 'react-out.log') -RedirectStandardError (Join-Path $runtime 'react-error.log') | Out-Null
    }
    if($InstallApk){
        $adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
        $devices=& $adb devices
        $ready=@($devices | Where-Object {$_ -match '^emulator-\d+\s+device$'})
        if($ready.Count -ne 1){throw 'Abra un único emulador Android antes de instalar el APK.'}
        $serial=($ready[0] -split '\s+')[0]
        & $adb -s $serial install -r (Join-Path $root 'ESSAID-MOVIL\app\build\outputs\apk\debug\app-debug.apk')
        if($LASTEXITCODE -ne 0){throw 'Falló la instalación del APK.'}
        & $adb -s $serial shell am start -n com.essaid.user/.MainActivity
        if($LASTEXITCODE -ne 0){throw 'El APK se instaló, pero no se pudo abrir su actividad.'}
    }
    if($VerifyFlow){
        & $mobilePython (Join-Path $root 'tools\verify-local-integration.py')
        if($LASTEXITCODE -ne 0){throw 'La comprobación HTTP no finalizó; no se declara aprobada.'}
    }
    Write-Host 'Actualización local finalizada. El inicio de sesión y la reserva en la interfaz Android requieren comprobación visual.'
}finally{Pop-Location}
