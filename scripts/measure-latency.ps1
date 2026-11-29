<#
.SYNOPSIS
  Mide la latencia del backend de PetPal: tiempo hasta la emoción, la primera palabra,
  la primera frase completa (cuando Pipo empieza a hablar) y el final de la respuesta.
.EXAMPLE
  .\scripts\measure-latency.ps1 -Text "Hola Pipo" -Runs 3
#>
param(
    [string] $Text = "Hola Pipo, ¿qué te gusta hacer?",
    [int] $Runs = 3,
    [string] $Url = "http://localhost:8080/v1/chat",
    [string] $Token = "dev-token",
    [string] $Brain
)
Add-Type -AssemblyName System.Net.Http
$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(120)

for ($i = 1; $i -le $Runs; $i++) {
    $payload = @{ history = @(@{ role = "user"; text = $Text }); locale = "es-ES" }
    if ($Brain) { $payload.brain = $Brain }
    $json = $payload | ConvertTo-Json -Depth 5 -Compress
    $req = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Post, $Url)
    $req.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new("Bearer", $Token)
    $req.Content = [System.Net.Http.StringContent]::new($json, [Text.Encoding]::UTF8, "application/json")

    $sw = [Diagnostics.Stopwatch]::StartNew()
    $resp = $client.SendAsync($req, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).Result
    $reader = [IO.StreamReader]::new($resp.Content.ReadAsStreamAsync().Result, [Text.Encoding]::UTF8)
    $tEmotion = $null; $tFirstText = $null; $tSentence = $null; $reply = ""; $other = @()
    while ($null -ne ($line = $reader.ReadLine())) {
        if (-not $line) { continue }
        $ev = $line | ConvertFrom-Json
        switch ($ev.type) {
            "emotion" { if (-not $tEmotion) { $tEmotion = $sw.ElapsedMilliseconds }; $other += "emotion=$($ev.emotion)" }
            "text" {
                if (-not $tFirstText) { $tFirstText = $sw.ElapsedMilliseconds }
                $reply += $ev.text
                if (-not $tSentence -and $reply -match '[.!?…](\s|$)') { $tSentence = $sw.ElapsedMilliseconds }
            }
            "start_game" { $other += "start_game=$($ev.game)" }
            "error" { $other += "error=$($ev.code)" }
        }
    }
    $total = $sw.ElapsedMilliseconds
    "Ronda {0}: emoción={1} ms | 1ª palabra={2} ms | 1ª frase={3} ms | total={4} ms | {5}" -f $i, $tEmotion, $tFirstText, $tSentence, $total, ($other -join ", ")
    "   respuesta: $reply"
}
