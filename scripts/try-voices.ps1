<#
.SYNOPSIS
  Audición de voces de Pipo en el teléfono conectado (solo app de desarrollo).
  Pipo saluda con cada voz; anota el número de la que más te guste.

.DESCRIPTION
  Sin -Voices, el script descubre solo las voces del motor elegido para el idioma del teléfono
  (las lee del registro de la app) y las recorre una a una.

.EXAMPLE
  .\scripts\try-voices.ps1                                # motor de Google (por defecto del sistema)
  .\scripts\try-voices.ps1 -Engine com.samsung.SMT        # motor de Samsung
  .\scripts\try-voices.ps1 -Pitch 1.15                    # otro tono (1.0 = voz normal)
  .\scripts\try-voices.ps1 -Engine com.samsung.SMT -Voices <nombre>   # fijar una voz concreta
#>
param(
    [string] $Engine = "default",
    [string[]] $Voices,
    [float] $Pitch = 1.35,
    [int] $PauseSeconds = 5,
    [switch] $IncludeNetwork
)
$ErrorActionPreference = "Stop"
$activity = "com.petpal.app/.MainActivity"

# 1) Cambiar de motor: la app saluda con su mejor voz y registra las voces disponibles.
Write-Host "Motor: $Engine" -ForegroundColor Yellow
adb logcat -c
adb shell am start -n $activity --es engine $Engine --ef pitch $Pitch | Out-Null
Start-Sleep -Seconds $PauseSeconds

# Algunos motores (p. ej. el de Samsung, com.samsung.SMT) son privados: Android no deja que otras
# apps los usen y vuelve en silencio al motor por defecto. Se detecta en el registro del sistema.
if ($Engine -ne "default" -and (adb logcat -d -s TextToSpeech:I | Select-String "not allowed to bind to private engine")) {
    Write-Host "El motor $Engine es privado: Android no permite que PetPal lo use. Se vuelve al motor por defecto." -ForegroundColor Red
    adb shell am start -n $activity --es engine default | Out-Null
    exit 1
}

if (-not $Voices) {
    $log = adb logcat -d -s PetPalTts:D
    $found = foreach ($line in $log) {
        if ($line -match 'voz (\S+) locale=(\S+) .*red=(true|false)') {
            if ($IncludeNetwork -or $Matches[3] -eq "false") { $Matches[1] }
        }
    }
    $Voices = $found | Select-Object -Unique
    if (-not $Voices) {
        Write-Host "No se encontraron voces para el idioma del teléfono en este motor. ¿Tiene datos de voz instalados?" -ForegroundColor Red
        exit 1
    }
    Write-Host ("Voces encontradas: {0}" -f $Voices.Count) -ForegroundColor Yellow
}

# 2) Recorrer las voces.
$i = 1
foreach ($voice in $Voices) {
    Write-Host ("[{0}] {1}  (tono {2})" -f $i, $voice, $Pitch) -ForegroundColor Cyan
    adb shell am start -n $activity --es engine $Engine --es voice $voice --ef pitch $Pitch | Out-Null
    Start-Sleep -Seconds $PauseSeconds
    $i++
}
Write-Host "Listo. La última voz probada queda guardada en el teléfono." -ForegroundColor Green
