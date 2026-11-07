# Genera los efectos de sonido de los gestos y minijuegos (tap, acierto, perfecto, fallo, silbido, racha, cuenta regresiva).
# Igual que make_sounds.py: todo sintetizado desde cero, WAV mono de 22,05 kHz y 16 bits en app/src/main/res/raw/.
# Esta máquina no tiene Python, así que estos efectos se generan con PowerShell:
#
#     powershell -ExecutionPolicy Bypass -File tools/make_fx_sounds.ps1
#
# Las notas, las duraciones y las envolventes se editan acá.

$SR = 22050
$Out = Join-Path (Split-Path -Parent $PSScriptRoot) "app\src\main\res\raw"
New-Item -ItemType Directory -Force $Out | Out-Null
$rnd = New-Object System.Random 1986

function New-Buf([double]$sec) { return New-Object 'double[]' ([int]($SR * $sec)) }

# Suma una nota (seno con armónicos y decaimiento exponencial) en el buffer.
function Add-Tone($buf, [double]$start, [double]$dur, [double]$f0, [double]$f1, [double]$amp, [double]$decay, [double]$harm = 0.0, [double]$vib = 0.0) {
    $i0 = [int]($start * $SR)
    $n = [int]($dur * $SR)
    $phase = 0.0
    for ($i = 0; $i -lt $n; $i++) {
        $j = $i0 + $i
        if ($j -ge $buf.Length) { break }
        $t = $i / $SR
        $k = $i / [double]$n
        $f = $f0 + ($f1 - $f0) * $k
        if ($vib -gt 0) { $f = $f * (1.0 + $vib * [Math]::Sin(2 * [Math]::PI * 6.5 * $t)) }
        $phase += 2 * [Math]::PI * $f / $SR
        $s = [Math]::Sin($phase) + $harm * [Math]::Sin(2 * $phase) + ($harm * 0.5) * [Math]::Sin(3 * $phase)
        $att = [Math]::Min(1.0, $t / 0.003)
        $rel = [Math]::Min(1.0, ($dur - $t) / 0.02)
        $buf[$j] += $s * $amp * [Math]::Exp(-$decay * $t) * $att * [Math]::Max(0.0, $rel)
    }
}

# Ráfaga de ruido agudo (el "brillo" de los aciertos).
function Add-Sparkle($buf, [double]$start, [double]$dur, [double]$amp) {
    $i0 = [int]($start * $SR)
    $n = [int]($dur * $SR)
    $prev = 0.0
    for ($i = 0; $i -lt $n; $i++) {
        $j = $i0 + $i
        if ($j -ge $buf.Length) { break }
        $x = $rnd.NextDouble() * 2 - 1
        $hp = $x - $prev   # pasa-altos simple
        $prev = $x
        $t = $i / $SR
        $buf[$j] += $hp * $amp * [Math]::Exp(-45 * $t)
    }
}

function Save-Wav([string]$name, $buf, [double]$peak = 0.85) {
    $max = 0.0
    foreach ($v in $buf) { $a = [Math]::Abs($v); if ($a -gt $max) { $max = $a } }
    if ($max -le 0) { $max = 1 }
    $path = Join-Path $Out ($name + ".wav")
    $fs = [System.IO.File]::Open($path, [System.IO.FileMode]::Create)
    $w = New-Object System.IO.BinaryWriter $fs
    $dataLen = $buf.Length * 2
    $w.Write([System.Text.Encoding]::ASCII.GetBytes("RIFF"))
    $w.Write([int](36 + $dataLen))
    $w.Write([System.Text.Encoding]::ASCII.GetBytes("WAVE"))
    $w.Write([System.Text.Encoding]::ASCII.GetBytes("fmt "))
    $w.Write([int]16); $w.Write([int16]1); $w.Write([int16]1)
    $w.Write([int]$SR); $w.Write([int]($SR * 2)); $w.Write([int16]2); $w.Write([int16]16)
    $w.Write([System.Text.Encoding]::ASCII.GetBytes("data"))
    $w.Write([int]$dataLen)
    foreach ($v in $buf) {
        $s = [Math]::Max(-1.0, [Math]::Min(1.0, $v / $max * $peak))
        $w.Write([int16][Math]::Round($s * 32767))
    }
    $w.Close(); $fs.Close()
    "{0,-14} {1,5:N2} s  {2,5:N0} KB" -f $name, ($buf.Length / $SR), ((Get-Item $path).Length / 1KB)
}

# --- tap: un blip corto y seco (cada toque al correr o al pegar)
$b = New-Buf 0.09
Add-Tone $b 0 0.09 1100 1750 1.0 38 0.15
Save-Wav "sfx_tap" $b 0.7

# --- good: dos notas que suben, "¡ding!"
$b = New-Buf 0.42
Add-Tone $b 0.00 0.30 784 784 0.9 9 0.25
Add-Tone $b 0.09 0.33 1175 1175 0.9 8 0.25
Save-Wav "sfx_good" $b 0.8

# --- perfect: arpegio brillante do-mi-sol-do con destellos
$b = New-Buf 0.85
$notes = 523.25, 659.25, 783.99, 1046.5, 1318.5
for ($k = 0; $k -lt $notes.Length; $k++) {
    Add-Tone $b ($k * 0.055) 0.45 $notes[$k] $notes[$k] 0.8 6 0.35 0.004
    Add-Sparkle $b ($k * 0.055) 0.05 0.10
}
Add-Tone $b 0.28 0.55 2093 2093 0.25 5 0.0
Save-Wav "sfx_perfect" $b 0.85

# --- bad: zumbido grave que cae
$b = New-Buf 0.36
$phase = 0.0
for ($i = 0; $i -lt $b.Length; $i++) {
    $t = $i / $SR; $k = $i / [double]$b.Length
    $f = 210 - 120 * $k
    $phase += 2 * [Math]::PI * $f / $SR
    $sq = [Math]::Sign([Math]::Sin($phase)) * 0.55 + [Math]::Sin($phase) * 0.45
    $b[$i] = ($sq + ($rnd.NextDouble() * 2 - 1) * 0.12) * [Math]::Min(1.0, $t / 0.004) * [Math]::Pow(1 - $k, 1.4)
}
Save-Wav "sfx_bad" $b 0.75

# --- whoosh: ruido que se abre y se cierra
$b = New-Buf 0.30
$lp = 0.0
for ($i = 0; $i -lt $b.Length; $i++) {
    $k = $i / [double]$b.Length
    $a = 0.04 + 0.5 * [Math]::Sin([Math]::PI * $k)      # el filtro se abre y se cierra
    $lp += $a * (($rnd.NextDouble() * 2 - 1) - $lp)
    $b[$i] = $lp * [Math]::Sin([Math]::PI * $k) * 2.2
}
Save-Wav "sfx_whoosh" $b 0.7

# --- combo: cuatro notas que suben, con vibrato (la racha)
$b = New-Buf 0.7
$notes = 659.25, 783.99, 987.77, 1318.5
for ($k = 0; $k -lt $notes.Length; $k++) { Add-Tone $b ($k * 0.075) 0.4 $notes[$k] ($notes[$k] * 1.01) 0.8 5 0.3 0.01 }
Add-Sparkle $b 0.22 0.08 0.12
Save-Wav "sfx_combo" $b 0.85

# --- beep / go: la cuenta regresiva 3-2-1-¡YA!
$b = New-Buf 0.16
Add-Tone $b 0 0.16 660 660 0.9 7 0.2
Save-Wav "sfx_beep" $b 0.7
$b = New-Buf 0.4
Add-Tone $b 0.00 0.30 1046.5 1046.5 0.8 6 0.3
Add-Tone $b 0.00 0.30 1568 1568 0.55 6 0.2
Add-Sparkle $b 0 0.06 0.08
Save-Wav "sfx_go" $b 0.85
