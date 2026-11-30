<#
.SYNOPSIS
  Evaluación repetible de un cerebro de PetPal: idioma, herramientas (juegos, canciones),
  que no abra juegos tras avisos de la app, y latencia. Sirve para comparar proveedores/modelos.
.EXAMPLE
  .\scripts\eval-brain.ps1 -Url http://localhost:8081/v1/chat -Repeat 2
#>
param(
    [string] $Url = "http://localhost:8080/v1/chat",
    [string] $Token = "dev-token",
    [int] $Repeat = 1
)
Add-Type -AssemblyName System.Net.Http
$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(300)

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
        $payload = @{ history = @(@{ role = "user"; text = $c.text }); locale = "es-ES" } | ConvertTo-Json -Depth 5 -Compress
        $req = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Post, $Url)
        $req.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new("Bearer", $Token)
        $req.Content = [System.Net.Http.StringContent]::new($payload, [Text.Encoding]::UTF8, "application/json")
        $sw = [Diagnostics.Stopwatch]::StartNew()
        $text = ""; $game = $null; $sang = $false; $err = $null; $first = $null
        try {
            $resp = $client.SendAsync($req, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).Result
            $reader = [IO.StreamReader]::new($resp.Content.ReadAsStreamAsync().Result, [Text.Encoding]::UTF8)
            while ($null -ne ($line = $reader.ReadLine())) {
                if (-not $line) { continue }
                $ev = $line | ConvertFrom-Json
                switch ($ev.type) {
                    "text" { if (-not $first) { $first = $sw.ElapsedMilliseconds }; $text += $ev.text }
                    "start_game" { $game = $ev.game }
                    "sing" { $sang = $true }
                    "error" { $err = $ev.code }
                }
            }
        } catch { $err = $_.Exception.InnerException.Message }
        $spanish = $text -and -not ([regex]::Matches($text.ToLower(), $englishMarkers).Count -ge 2)
        $gameOk = ($game -eq $c.game)
        $singOk = ($sang -eq $c.sing)
        $rows += [pscustomobject]@{
            caso = $c.name; ok = ($spanish -or $sang) -and $gameOk -and $singOk -and -not $err
            español = $spanish; juego = $(if ($game) { $game } else { "-" }); canta = $sang
            "1ª palabra ms" = $first; "total ms" = $sw.ElapsedMilliseconds; error = $err
            respuesta = $(if ($text.Length -gt 70) { $text.Substring(0, 70) + "…" } else { $text })
        }
    }
}
$rows | Format-Table -AutoSize -Wrap | Out-String -Width 220
$passed = ($rows | Where-Object ok).Count
"Aprobados: $passed / $($rows.Count)"
