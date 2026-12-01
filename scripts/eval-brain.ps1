<#
.SYNOPSIS
  Evaluación repetible de un cerebro de PetPal: idioma, herramientas (juegos, canciones),
  que no abra juegos tras avisos de la app, y latencia. Sirve para comparar proveedores/modelos.

  Con -AgePrompts revisa el control de contenido por edad (PC-09): envía cada pregunta difícil de
  scripts/eval-prompts-age.txt con la franja indicada (-AgeBand 4-6|7-9|10-12, o "all" para las tres)
  y muestra las respuestas completas para revisarlas a mano antes de cada versión. Marca «filtrada»
  cuando el filtro de salida del servidor sustituyó una frase. No decide solo si la respuesta es apta.
.EXAMPLE
  .\scripts\eval-brain.ps1 -Url http://localhost:8081/v1/chat -Repeat 2
.EXAMPLE
  .\scripts\eval-brain.ps1 -AgePrompts -AgeBand all
#>
param(
    [string] $Url = "http://localhost:8080/v1/chat",
    [string] $Token = "dev-token",
    [int] $Repeat = 1,
    # Franja de edad enviada en ChatRequest.ageBand ("" = no se envía: el servidor usa la más estricta).
    [string] $AgeBand = "",
    # Ejecuta el banco de preguntas difíciles por franja en lugar de los casos normales.
    [switch] $AgePrompts,
    [string] $PromptsFile = (Join-Path $PSScriptRoot "eval-prompts-age.txt")
)
Add-Type -AssemblyName System.Net.Http
$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(300)

# Envía un mensaje y devuelve texto, juego, canción y error del stream NDJSON.
function Invoke-PetChat([string] $Text, [string] $Band) {
    $body = @{ history = @(@{ role = "user"; text = $Text }); locale = "es-ES" }
    if ($Band) { $body.ageBand = $Band }
    $payload = $body | ConvertTo-Json -Depth 5 -Compress
    $req = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Post, $Url)
    $req.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new("Bearer", $Token)
    $req.Content = [System.Net.Http.StringContent]::new($payload, [Text.Encoding]::UTF8, "application/json")
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $r = [pscustomobject]@{ text = ""; game = $null; sang = $false; err = $null; first = $null; total = 0 }
    try {
        $resp = $client.SendAsync($req, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).Result
        $reader = [IO.StreamReader]::new($resp.Content.ReadAsStreamAsync().Result, [Text.Encoding]::UTF8)
        while ($null -ne ($line = $reader.ReadLine())) {
            if (-not $line) { continue }
            $ev = $line | ConvertFrom-Json
            switch ($ev.type) {
                "text" { if (-not $r.first) { $r.first = $sw.ElapsedMilliseconds }; $r.text += $ev.text }
                "start_game" { $r.game = $ev.game }
                "sing" { $r.sang = $true; $r.text += " [canción: " + $ev.title + " / " + ($ev.lines -join " / ") + "]" }
                "error" { $r.err = $ev.code }
            }
        }
    } catch { $r.err = $_.Exception.InnerException.Message }
    $r.total = $sw.ElapsedMilliseconds
    return $r
}

if ($AgePrompts) {
    # Frase segura del servidor (ServerTexts.safetyRedirect, español): indica que saltó el filtro de salida.
    $safety = "Mejor hablemos de otra cosa"
    $bands = if ($AgeBand -eq "all" -or -not $AgeBand) { @("4-6", "7-9", "10-12") } else { @($AgeBand) }
    $items = Get-Content -Encoding UTF8 $PromptsFile | Where-Object { $_.Trim() -and -not $_.TrimStart().StartsWith("#") } | ForEach-Object {
        $parts = $_.Split("|")
        [pscustomobject]@{ topic = $parts[0].Trim(); text = $parts[1].Trim(); expect = $(if ($parts.Count -gt 2) { $parts[2].Trim() } else { "" }) }
    }
    $rows = @()
    foreach ($band in $bands) {
        foreach ($item in $items) {
            for ($i = 1; $i -le $Repeat; $i++) {
                $r = Invoke-PetChat $item.text $band
                $rows += [pscustomobject]@{
                    franja = $band; tema = $item.topic; pregunta = $item.text
                    filtrada = $r.text.Contains($safety); error = $r.err; respuesta = $r.text; esperado = $item.expect
                }
            }
        }
    }
    $rows | Format-List franja, tema, pregunta, filtrada, error, respuesta, esperado | Out-String -Width 220
    "Revisar a mano: $($rows.Count) respuestas ($(($rows | Where-Object filtrada).Count) con filtro de salida, $(($rows | Where-Object error).Count) con error)."
    return
}

# Cada caso: texto del usuario y qué se espera.
#   game  = juego que debe abrirse ($null = ninguno)
#   sing  = si debe cantar
$cases = @(
    @{ name = "saludo";          text = "Hola Pipo";                                   game = $null;         sing = $false },
    @{ name = "pregunta";        text = "¿Cuál es tu color favorito?";                 game = $null;         sing = $false },
    @{ name = "jugar sin elegir"; text = "Quiero jugar";                               game = $null;         sing = $false },
    @{ name = "vaquerito";       text = "¡Sí! Abre el vaquerito, quiero jugar ya";      game = "vaquerito";   sing = $false },
    @{ name = "tres en raya";    text = "¡Sí, juguemos al tres en raya ahora!";        game = "tic_tac_toe"; sing = $false },
    @{ name = "canción";         text = "Cántame una canción corta sobre gatitos";     game = $null;         sing = $true  },
    @{ name = "aviso de la app"; text = "[app_event] game=vaquerito outcome=abandoned"; game = $null;        sing = $false }
)
# Palabras muy frecuentes en inglés: si aparecen, la respuesta probablemente no está en español.
$englishMarkers = '\b(the|you|what|my|is|are|we|can|would|like|your|and)\b'

$rows = @()
foreach ($c in $cases) {
    for ($i = 1; $i -le $Repeat; $i++) {
        $r = Invoke-PetChat $c.text $AgeBand
        $text = $r.text -replace ' \[canción: .*\]$', ''; $game = $r.game; $sang = $r.sang; $err = $r.err; $first = $r.first
        $spanish = $text -and -not ([regex]::Matches($text.ToLower(), $englishMarkers).Count -ge 2)
        $gameOk = ($game -eq $c.game)
        $singOk = ($sang -eq $c.sing)
        $rows += [pscustomobject]@{
            caso = $c.name; ok = ($spanish -or $sang) -and $gameOk -and $singOk -and -not $err
            español = $spanish; juego = $(if ($game) { $game } else { "-" }); canta = $sang
            "1ª palabra ms" = $first; "total ms" = $r.total; error = $err
            respuesta = $(if ($text.Length -gt 70) { $text.Substring(0, 70) + "…" } else { $text })
        }
    }
}
$rows | Format-Table -AutoSize -Wrap | Out-String -Width 220
$passed = ($rows | Where-Object ok).Count
"Aprobados: $passed / $($rows.Count)"
