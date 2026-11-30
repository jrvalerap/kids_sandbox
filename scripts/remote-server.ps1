<#
.SYNOPSIS
  Arranca el backend de PetPal en ESTA máquina y lo expone a internet con un túnel rápido de
  Cloudflare (https://<algo>.trycloudflare.com). Pensado para la máquina remota (p. ej. por
  Escritorio remoto), no para el PC de desarrollo.

.DESCRIPTION
  Qué hace, en orden:
    1. Comprueba JDK 17 y que `cloudflared` está instalado. Solo lo descarga si pasas
       -InstallCloudflared (fuente oficial de Cloudflare en GitHub, con firma comprobada).
    2. Aplica la variable que Gradle necesita en Windows (ver CLAUDE.md).
    3. Genera un APP_TOKEN aleatorio de 32 bytes (o usa el que ya tengas en $env:APP_TOKEN) y lo
       muestra UNA sola vez en pantalla. No se escribe en archivos, en el repositorio ni en logs.
    4. Abre otra ventana con scripts\dev-server.ps1 (allí escribes las claves de IA, ocultas).
       El servidor escucha solo en 127.0.0.1 (HOST) y con TRUST_PROXY=true: sin token fuerte no arranca.
    5. Espera a que /health responda.
    6. Arranca `cloudflared tunnel --url http://localhost:8080` y muestra la URL pública.

  Copiar el repositorio a la máquina remota (una de tres):
    - git clone https://github.com/jrvalerap/kids_sandbox.git   (y `git checkout <rama>` si hace falta)
    - un zip sin archivos locales, hecho en el PC de desarrollo con
        git archive -o petpal-server.zip HEAD
      y copiado por Escritorio remoto (portapapeles o unidad compartida); descomprimir con Expand-Archive.
    - o copiar la carpeta del repositorio SIN `local.properties`, `build/`, `.gradle/` ni `.env`.
  Requisitos en la máquina remota: JDK 17 y cloudflared (solo de la fuente oficial:
  https://github.com/cloudflare/cloudflared/releases o la documentación de Cloudflare).

  Parar todo:
    - Ctrl+C en esta ventana cierra el túnel (la URL deja de funcionar al momento).
    - Ctrl+C en la ventana del servidor lo detiene (o cerrar esa ventana).
    - Si algo queda abierto:  Get-Process cloudflared | Stop-Process

  Ejemplos:
    .\scripts\remote-server.ps1 -Brains openai -OpenAiModel <modelo>
    .\scripts\remote-server.ps1 -Brains openai -OpenAiModel <modelo> -Cloudflared C:\herramientas\cloudflared.exe
#>
param(
    [string[]] $Brains = @("openai"),
    [string] $OpenAiModel,
    [string] $ClaudeModel,
    [string] $LocalModel,
    [string] $LocalUrl,
    # Ruta a cloudflared.exe si no está en el PATH.
    [string] $Cloudflared,
    # Descarga cloudflared de la página oficial de Cloudflare en GitHub (a %LOCALAPPDATA%\petpal) si no está.
    [switch] $InstallCloudflared,
    # Minutos máximos de espera a que el servidor responda (la primera compilación tarda).
    [int] $HealthTimeoutMinutes = 10
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path $PSScriptRoot -Parent
Set-Location $repoRoot
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$port = 8080 # dev-server.ps1 usa siempre 8080
$localUrlBase = "http://localhost:$port"

function Write-Step([string] $text) { Write-Host "==> $text" -ForegroundColor Cyan }
function Stop-WithError([string] $text) { Write-Host $text -ForegroundColor Red; exit 1 }

# --- 1. JDK 17 ---------------------------------------------------------------------------------
Write-Step "Comprobando JDK 17"
function Test-Jdk17([string] $jdkHome) {
    if (-not $jdkHome) { return $false }
    $exe = Join-Path $jdkHome "bin\java.exe"
    if (-not (Test-Path $exe)) { return $false }
    return ((& cmd /c "`"$exe`" -version 2>&1") -join " ") -match 'version "17'
}
# El código se compila con toolchain 17 (no sirve 8 ni 21). Si JAVA_HOME apunta a otra versión
# (p. ej. la que usa otra aplicación), se busca un JDK 17 instalado y se usa solo en esta ventana.
if (-not (Test-Jdk17 $env:JAVA_HOME)) {
    $previous = $env:JAVA_HOME
    $jdk = Get-ChildItem "C:\Program Files\Java", "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Microsoft", "C:\Program Files\Zulu" `
        -Directory -Filter "*jdk*17*" -ErrorAction SilentlyContinue | Where-Object { Test-Jdk17 $_.FullName } | Select-Object -First 1
    if (-not $jdk) {
        Stop-WithError ("No encuentro un JDK 17 (JAVA_HOME actual: '$previous'). Instala uno, p. ej. " +
            "'winget install Microsoft.OpenJDK.17', y vuelve a ejecutar; no hace falta cambiar JAVA_HOME del sistema.")
    }
    $env:JAVA_HOME = $jdk.FullName
}
Write-Host "    JDK: $env:JAVA_HOME (solo para esta ventana)"

# --- 2. cloudflared (no se descarga aquí) -------------------------------------------------------
Write-Step "Comprobando cloudflared"
if (-not $Cloudflared) {
    $cmd = Get-Command cloudflared -ErrorAction SilentlyContinue
    if ($cmd) { $Cloudflared = $cmd.Source }
}
$officialCloudflared = Join-Path $env:LOCALAPPDATA "petpal\cloudflared.exe"
if (-not $Cloudflared -and (Test-Path $officialCloudflared)) { $Cloudflared = $officialCloudflared }
if ((-not $Cloudflared -or -not (Test-Path $Cloudflared)) -and $InstallCloudflared) {
    # Descarga SOLO desde la página oficial de versiones de Cloudflare en GitHub, fuera del repositorio.
    $url = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe"
    Write-Host "    Descargando cloudflared de $url"
    New-Item -ItemType Directory -Force (Split-Path $officialCloudflared) | Out-Null
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest -Uri $url -OutFile $officialCloudflared -UseBasicParsing
    $sig = Get-AuthenticodeSignature $officialCloudflared
    if ($sig.Status -ne "Valid" -or $sig.SignerCertificate.Subject -notmatch "Cloudflare") {
        Remove-Item $officialCloudflared -Force
        Stop-WithError "La descarga no tiene una firma válida de Cloudflare ($($sig.Status)); se ha borrado."
    }
    $Cloudflared = $officialCloudflared
}
if (-not $Cloudflared -or -not (Test-Path $Cloudflared)) {
    Stop-WithError ("No encuentro cloudflared. Descárgalo SOLO de la fuente oficial " +
        "(https://github.com/cloudflare/cloudflared/releases, archivo cloudflared-windows-amd64.exe) " +
        "y pásalo con -Cloudflared <ruta> o ponlo en el PATH; o vuelve a ejecutar con -InstallCloudflared.")
}
$signature = Get-AuthenticodeSignature $Cloudflared
if ($signature.Status -ne "Valid") {
    Write-Host "    Aviso: la firma digital de cloudflared no es válida ($($signature.Status)). Comprueba que viene de Cloudflare." -ForegroundColor Yellow
} else {
    Write-Host "    Firmado por: $($signature.SignerCertificate.Subject)"
}

# --- 3. Gradle en Windows ----------------------------------------------------------------------
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle"

# --- 4. APP_TOKEN fuerte -----------------------------------------------------------------------
Write-Step "Token de la app"
if ($env:APP_TOKEN -and $env:APP_TOKEN.Length -ge 32 -and $env:APP_TOKEN -ne "dev-token") {
    Write-Host "    Se usa el APP_TOKEN que ya estaba definido en esta ventana (no se muestra)."
} else {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    # Base64 apto para URL y sin '=' (43 caracteres).
    $env:APP_TOKEN = [Convert]::ToBase64String($bytes).TrimEnd("=").Replace("+", "-").Replace("/", "_")
    Write-Host ""
    Write-Host "    APP_TOKEN (se muestra solo esta vez; cópialo ahora a local.properties como petpal.appToken):" -ForegroundColor Yellow
    Write-Host "    $env:APP_TOKEN" -ForegroundColor Green
    Write-Host "    No lo pegues en chats, tickets ni en el repositorio." -ForegroundColor Yellow
    Write-Host ""
    Read-Host "    Pulsa Enter cuando lo hayas copiado"
    Clear-Host
}
$env:TRUST_PROXY = "true"   # detrás del túnel: rate limit por CF-Connecting-IP y token obligatorio
$env:HOST = "127.0.0.1"     # solo cloudflared (local) llega al servidor; nadie de la red lo salta

# --- 5. Servidor en otra ventana ----------------------------------------------------------------
Write-Step "Abriendo el servidor en otra ventana (escribe allí las claves de IA)"
$psExe = (Get-Process -Id $PID).Path
$serverArgs = @("-NoExit", "-ExecutionPolicy", "Bypass", "-File", (Join-Path $PSScriptRoot "dev-server.ps1"),
    "-Brains", ($Brains -join ","))
if ($OpenAiModel) { $serverArgs += @("-OpenAiModel", $OpenAiModel) }
if ($ClaudeModel) { $serverArgs += @("-ClaudeModel", $ClaudeModel) }
if ($LocalModel) { $serverArgs += @("-LocalModel", $LocalModel) }
if ($LocalUrl) { $serverArgs += @("-LocalUrl", $LocalUrl) }
# La ventana nueva hereda las variables de esta (APP_TOKEN, TRUST_PROXY, HOST, JAVA_*), solo en memoria.
Start-Process -FilePath $psExe -ArgumentList $serverArgs -WorkingDirectory $repoRoot | Out-Null

Write-Step "Esperando a que $localUrlBase/health responda (máx. $HealthTimeoutMinutes min)"
$deadline = (Get-Date).AddMinutes($HealthTimeoutMinutes)
$healthy = $false
while ((Get-Date) -lt $deadline) {
    try {
        $health = Invoke-RestMethod "$localUrlBase/health" -TimeoutSec 5
        if ($health.status -eq "ok") { $healthy = $true; break }
    } catch { }
    Start-Sleep -Seconds 3
}
if (-not $healthy) {
    Stop-WithError "El servidor no respondió. Revisa la otra ventana (¿claves, modelo, puerto 8080 ocupado?)."
}
Write-Host "    Servidor listo. Cerebros: $($health.brains -join ', ')" -ForegroundColor Green

# --- 6. Túnel rápido de Cloudflare -------------------------------------------------------------
Write-Step "Arrancando el túnel de Cloudflare"
$logDir = Join-Path $env:TEMP "petpal-tunnel"
New-Item -ItemType Directory -Force $logDir | Out-Null
$outLog = Join-Path $logDir "cloudflared.out.log"
$errLog = Join-Path $logDir "cloudflared.err.log" # cloudflared escribe la URL aquí (sin contenido de conversaciones)
$tunnel = Start-Process -FilePath $Cloudflared -NoNewWindow -PassThru `
    -ArgumentList @("tunnel", "--no-autoupdate", "--url", $localUrlBase) `
    -RedirectStandardOutput $outLog -RedirectStandardError $errLog
try {
    $publicUrl = $null
    $tunnelDeadline = (Get-Date).AddMinutes(2)
    while (-not $publicUrl -and (Get-Date) -lt $tunnelDeadline -and -not $tunnel.HasExited) {
        Start-Sleep -Seconds 1
        $text = (Get-Content $errLog, $outLog -Raw -ErrorAction SilentlyContinue) -join "`n"
        $match = [regex]::Match($text, 'https://[a-z0-9-]+\.trycloudflare\.com')
        if ($match.Success) { $publicUrl = $match.Value }
    }
    if (-not $publicUrl) {
        Stop-WithError "cloudflared no dio una URL. Mira $errLog (¿la red bloquea la salida a Cloudflare?)."
    }

    # Comprobación de extremo a extremo (el DNS del túnel puede tardar unos segundos).
    $publicOk = $false
    for ($i = 0; $i -lt 20 -and -not $publicOk; $i++) {
        try { $publicOk = (Invoke-RestMethod "$publicUrl/health" -TimeoutSec 10).status -eq "ok" } catch { Start-Sleep -Seconds 3 }
    }

    Write-Host ""
    Write-Host "    URL pública: $publicUrl" -ForegroundColor Green
    if ($publicOk) { Write-Host "    /health responde por el túnel." -ForegroundColor Green }
    else { Write-Host "    /health aún no responde por el túnel; prueba en un minuto: $publicUrl/health" -ForegroundColor Yellow }
    Write-Host ""
    Write-Host "    En el PC de desarrollo, en local.properties (no se sube al repositorio):"
    Write-Host "      petpal.backendUrl=$publicUrl"
    Write-Host "      petpal.appToken=<el token que copiaste>"
    Write-Host "    Luego recompila e instala el APK. La URL cambia cada vez que se reinicia el túnel."
    Write-Host ""
    Write-Host "    Ctrl+C aquí cierra el túnel. El servidor sigue en su ventana hasta que lo cierres." -ForegroundColor Cyan
    Wait-Process -Id $tunnel.Id
} finally {
    if (-not $tunnel.HasExited) { Stop-Process -Id $tunnel.Id -Force -ErrorAction SilentlyContinue }
    Write-Host "Túnel cerrado." -ForegroundColor Cyan
}
