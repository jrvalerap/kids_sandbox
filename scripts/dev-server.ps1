<#
.SYNOPSIS
  Arranca el backend de PetPal en local con los cerebros elegidos.

.DESCRIPTION
  Pide de forma oculta las claves que falten (solo en memoria de este proceso: nunca se
  guardan en archivos ni se muestran). Ejemplos:
    .\scripts\dev-server.ps1 -Brains openai -OpenAiModel <modelo>
    .\scripts\dev-server.ps1 -Brains claude,openai -OpenAiModel <modelo>
#>
param(
    [string[]] $Brains = @("claude"),
    [string] $OpenAiModel,
    [string] $ClaudeModel,
    [string] $LocalModel,
    [string] $LocalUrl
)
$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)
[Console]::OutputEncoding = [Text.Encoding]::UTF8 # acentos correctos en el log

function Read-Secret([string] $prompt) {
    while ($true) {
        $secure = Read-Host -Prompt $prompt -AsSecureString
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
        try { $value = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
        # Quitar espacios, saltos de línea y caracteres de control (en Windows PowerShell 5.1, Ctrl+V en un
        # aviso oculto inserta el carácter ^V en vez de pegar; por Escritorio remoto también llegan saltos de línea).
        $value = $value -replace '[\s\p{Cc}]', ''
        if ($value -match '^[\x21-\x7E]+$') { return $value }
        # Nunca mostrar la clave: solo el motivo.
        Write-Host "La clave está vacía o tiene caracteres no válidos. Pégala con clic derecho (no con Ctrl+V) o escríbela de nuevo." -ForegroundColor Yellow
    }
}

# El puerto 8080 debe estar libre (otro servidor de PetPal abierto en otra ventana lo ocuparía).
if (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) {
    Write-Host "El puerto 8080 ya está en uso. Cierra el otro servidor (Ctrl+C en su ventana) y vuelve a ejecutar este script." -ForegroundColor Yellow
    exit 1
}

$brainList = ($Brains -join ",").ToLower().Split(",") | ForEach-Object { $_.Trim() } | Where-Object { $_ }
$env:PET_BRAINS = $brainList -join ","

if ($brainList -contains "openai") {
    if (-not $env:OPENAI_API_KEY) { $env:OPENAI_API_KEY = Read-Secret "Clave de OpenAI (no se mostrará)" }
    if ($OpenAiModel) { $env:OPENAI_MODEL = $OpenAiModel }
    if (-not $env:OPENAI_MODEL) { $env:OPENAI_MODEL = Read-Host "Modelo de OpenAI" }
}
if ($brainList -contains "local") {
    # Modelo local (p. ej. Ollama): no necesita clave.
    if ($LocalModel) { $env:LOCAL_LLM_MODEL = $LocalModel }
    if (-not $env:LOCAL_LLM_MODEL) { $env:LOCAL_LLM_MODEL = Read-Host "Modelo local (p. ej. el tag de Ollama)" }
    if ($LocalUrl) { $env:LOCAL_LLM_URL = $LocalUrl }
}
if ($brainList -contains "claude") {
    if (-not $env:ANTHROPIC_API_KEY) { $env:ANTHROPIC_API_KEY = Read-Secret "Clave de Anthropic (no se mostrará)" }
    if ($ClaudeModel) { $env:CLAUDE_MODEL = $ClaudeModel }
}

# Necesario en Windows para que el daemon de Gradle arranque (ver CLAUDE.md).
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle"
if (-not $env:JAVA_HOME -and (Test-Path "C:\Program Files\Java\jdk-17.0.11")) { $env:JAVA_HOME = "C:\Program Files\Java\jdk-17.0.11" }

Write-Host "Arrancando PetPal server con cerebros: $($env:PET_BRAINS)" -ForegroundColor Cyan
& .\gradlew.bat :server:run --console=plain
