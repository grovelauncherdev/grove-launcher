$ErrorActionPreference = "Stop"
$ff = "C:\Users\yapesdalisik\AppData\Local\Programs\Python\Python315\Lib\site-packages\imageio_ffmpeg\binaries\ffmpeg-win-x86_64-v9.0.2.exe"
$root = $PSScriptRoot

& $ff -y -hide_banner `
    -framerate 30 -i "$root\build\frames\f%05d.jpg" `
    -i "$root\build\mix.wav" `
    -vf "scale=in_range=full:out_range=limited:in_color_matrix=bt601:out_color_matrix=bt709,format=yuv420p" `
    -c:v libx264 -preset slow -crf 15 -profile:v high -level 4.1 `
    -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv `
    -c:a aac -b:a 192k -ar 48000 `
    -shortest -movflags +faststart `
    -metadata title="Grove promo" `
    "$root\grove-promo.mp4"

if ($LASTEXITCODE -ne 0) { throw "ffmpeg failed with exit code $LASTEXITCODE" }
Write-Host "encoded $root\grove-promo.mp4"
