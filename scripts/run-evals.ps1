<#
.SYNOPSIS
  Ejecuta el banco de evaluaciones de Pipo (módulo evals/, docs/EVALS.md) contra un servidor en marcha.
  Pasa todos los argumentos tal cual al ejecutor. Ninguna opción llama a APIs de pago por sí sola salvo
  las llamadas reales al servidor (que sí usan el modelo) y --judge.

  Token de la app: variable de entorno PETPAL_APP_TOKEN (o --token-env NOMBRE); contra localhost, si falta,
  se usa dev-token. Nunca se pasa como argumento ni se imprime. Claves del juez: OPENAI_API_KEY o ANTHROPIC_API_KEY.
.EXAMPLE
  .\scripts\run-evals.ps1 --suite smoke --dry-run
  Cuenta llamadas, tokens y coste estimado sin llamar a nada.
.EXAMPLE
  .\scripts\run-evals.ps1 --suite smoke --budget-calls 60
.EXAMPLE
  .\scripts\run-evals.ps1 --suite critical --judge openai --judge-model <modelo> --price-in <p> --price-out <p> --budget-usd 2
.EXAMPLE
  .\scripts\run-evals.ps1 --suite smoke --compare evals\runs\20261201-100000-smoke
.EXAMPLE
  .\scripts\run-evals.ps1 --resume evals\runs\20261201-100000-smoke
.EXAMPLE
  .\scripts\run-evals.ps1 --report-only evals\runs\20261201-100000-smoke   # tras editar reviews.csv
#>
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
[Console]::OutputEncoding = [Text.Encoding]::UTF8 # acentos correctos

# Igual que en CLAUDE.md: sin esto Gradle falla en esta máquina con "Unable to establish loopback connection".
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.11" }
if (-not $env:JAVA_TOOL_OPTIONS) { $env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle" }

Push-Location $root
try {
    # Compila el ejecutor (rápido si no hay cambios) y lo lanza desde la raíz del repositorio.
    & .\gradlew.bat :evals:installDist -q
    if ($LASTEXITCODE -ne 0) { throw "No se pudo compilar el ejecutor de evaluaciones." }
    & (Join-Path $root "evals\build\install\evals\bin\evals.bat") @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
