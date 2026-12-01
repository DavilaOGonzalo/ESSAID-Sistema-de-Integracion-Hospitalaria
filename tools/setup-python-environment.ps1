$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$python = Join-Path $root '.venv-qa314\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $python)) {
    & py -3.14 -m venv (Join-Path $root '.venv-qa314')
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear el entorno con Python 3.14.' }
}
& $python -m pip install -r (Join-Path $root 'ESSAID-MOVIL\backend\requirements.txt')
if ($LASTEXITCODE -ne 0) { throw 'Falló la instalación de dependencias del backend móvil.' }
& $python -m pip install -r (Join-Path $root 'ESSAID-ADMIN\requirements.txt')
if ($LASTEXITCODE -ne 0) { throw 'Falló la instalación de dependencias del backend administrativo.' }
& $python -c "import sys, pydantic_core, fhir.resources; print('Python', sys.version.split()[0], '| pydantic-core', pydantic_core.__version__, '| FHIR listo')"
