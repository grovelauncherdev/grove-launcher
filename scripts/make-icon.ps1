param(
    [string]$Out = "",
    [string]$PreviewPath = "",
    [string]$CenterColor = "e7a06e",
    [string]$SideColor = "e7a06e",
    [string]$GroundColor = "e7a06e"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
if (-not $Out) {
    $Out = Join-Path $root "packaging\windows\grove.ico"
}
$Out = [System.IO.Path]::GetFullPath($Out)

$sizes = @(256, 128, 64, 48, 32, 24, 20, 16)
$centerRgb = [System.Drawing.ColorTranslator]::FromHtml("#$CenterColor")
$sideRgb = [System.Drawing.ColorTranslator]::FromHtml("#$SideColor")
$groundRgb = [System.Drawing.ColorTranslator]::FromHtml("#$GroundColor")

function New-RoundedRectPath {
    param([float]$Size, [float]$Radius)
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $Radius * 2
    $path.AddArc(0, 0, $d, $d, 180, 90)
    $path.AddArc($Size - $d, 0, $d, $d, 270, 90)
    $path.AddArc($Size - $d, $Size - $d, $d, $d, 0, 90)
    $path.AddArc(0, $Size - $d, $d, $d, 90, 90)
    $path.CloseFigure()
    return $path
}

function New-TrianglePath {
    param([float[]]$X, [float[]]$Y)
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $path.AddPolygon([System.Drawing.PointF[]]@(
        (New-Object System.Drawing.PointF $X[0], $Y[0]),
        (New-Object System.Drawing.PointF $X[1], $Y[1]),
        (New-Object System.Drawing.PointF $X[2], $Y[2])
    ))
    return $path
}

function New-MarkBitmap {
    param(
        [int]$Size,
        [System.Drawing.Color]$Center,
        [System.Drawing.Color]$Side,
        [System.Drawing.Color]$Ground
    )
    $bmp = New-Object System.Drawing.Bitmap($Size, $Size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    try {
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
        $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
        $g.Clear([System.Drawing.Color]::Transparent)

        $tile = New-RoundedRectPath -Size $Size -Radius ([float]($Size * 0.235))
        $tileBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
            (New-Object System.Drawing.PointF 0, 0),
            (New-Object System.Drawing.PointF 0, $Size),
            [System.Drawing.Color]::FromArgb(0xff, 0x1b, 0x21, 0x18),
            [System.Drawing.Color]::FromArgb(0xff, 0x0b, 0x0e, 0x09)
        )
        $g.FillPath($tileBrush, $tile)
        $tileBrush.Dispose()
        $tile.Dispose()

        $cream = $Center
        $copper = $Side
        $ground = $Ground

        $baseline = [float]($Size * 0.69)
        $sideHeight = [float]($Size * 0.36)
        $centerHeight = [float]($Size * 0.52)

        $sideShape = New-TrianglePath -X @(($Size * 0.295), ($Size * 0.295 - $Size * 0.195), ($Size * 0.295 + $Size * 0.195)) -Y @(($baseline - $sideHeight), $baseline, $baseline)
        $g.FillPath((New-Object System.Drawing.SolidBrush $copper), $sideShape)
        $sideShape.Dispose()

        $sideShape = New-TrianglePath -X @(($Size * 0.705), ($Size * 0.705 - $Size * 0.195), ($Size * 0.705 + $Size * 0.195)) -Y @(($baseline - $sideHeight), $baseline, $baseline)
        $g.FillPath((New-Object System.Drawing.SolidBrush $copper), $sideShape)
        $sideShape.Dispose()

        $centerShape = New-TrianglePath -X @(($Size * 0.5), ($Size * 0.5 - $Size * 0.295), ($Size * 0.5 + $Size * 0.295)) -Y @(($baseline - $centerHeight), $baseline, $baseline)
        $g.FillPath((New-Object System.Drawing.SolidBrush $cream), $centerShape)
        $centerShape.Dispose()

        $penWidth = [float][Math]::Max(1.5, $Size * 0.052)
        $pen = New-Object System.Drawing.Pen($ground, $penWidth)
        $pen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
        $pen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
        $lineY = [float]($Size * 0.775)
        $g.DrawLine($pen, [float]($Size * 0.16), $lineY, [float]($Size * 0.84), $lineY)
        $pen.Dispose()
    } finally {
        $g.Dispose()
    }
    return $bmp
}

function Get-DibBytes {
    param([System.Drawing.Bitmap]$Bitmap)
    $w = $Bitmap.Width
    $h = $Bitmap.Height
    $rect = New-Object System.Drawing.Rectangle(0, 0, $w, $h)
    $data = $Bitmap.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    try {
        $stride = $data.Stride
        $pixels = New-Object byte[] ($stride * $h)
        [System.Runtime.InteropServices.Marshal]::Copy($data.Scan0, $pixels, 0, $pixels.Length)
    } finally {
        $Bitmap.UnlockBits($data)
    }

    $maskRow = [int]((([Math]::Floor(($w + 31) / 32)) * 4))
    $maskSize = $maskRow * $h
    $imageSize = $w * $h * 4 + $maskSize
    $rowBytes = New-Object byte[] ($w * 4)
    $stream = New-Object System.IO.MemoryStream
    $writer = New-Object System.IO.BinaryWriter($stream)
    try {
        $writer.Write([int]40)
        $writer.Write([int]$w)
        $writer.Write([int]($h * 2))
        $writer.Write([int16]1)
        $writer.Write([int16]32)
        $writer.Write([int]0)
        $writer.Write([int]$imageSize)
        $writer.Write([int]0)
        $writer.Write([int]0)
        $writer.Write([int]0)
        $writer.Write([int]0)

        for ($y = $h - 1; $y -ge 0; $y--) {
            [Array]::Copy($pixels, $y * $stride, $rowBytes, 0, $w * 4)
            $writer.Write([byte[]]$rowBytes, 0, $rowBytes.Length)
        }

        $empty = New-Object byte[] $maskSize
        $writer.Write([byte[]]$empty, 0, $empty.Length)
        $writer.Flush()
        return ,$stream.ToArray()
    } finally {
        $writer.Dispose()
        $stream.Dispose()
        if ($pixels) { $pixels = $null }
    }
}

$images = @()
foreach ($size in $sizes) {
    $bmp = New-MarkBitmap -Size $size -Center $centerRgb -Side $sideRgb -Ground $groundRgb
    try {
        $bytes = Get-DibBytes -Bitmap $bmp
    } finally {
        $bmp.Dispose()
    }
    $images += [pscustomobject]@{ Size = $size; Bytes = [byte[]]$bytes }
}

$dir = Split-Path -Parent $Out
if (-not (Test-Path $dir)) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}

$stream = New-Object System.IO.MemoryStream
$writer = New-Object System.IO.BinaryWriter($stream)
try {
    $writer.Write([int16]0)
    $writer.Write([int16]1)
    $writer.Write([int16]$images.Count)
    $offset = 6 + 16 * $images.Count
    foreach ($image in $images) {
        $dim = if ($image.Size -ge 256) { 0 } else { $image.Size }
        $writer.Write([byte]$dim)
        $writer.Write([byte]$dim)
        $writer.Write([byte]0)
        $writer.Write([byte]0)
        $writer.Write([int16]1)
        $writer.Write([int16]32)
        $writer.Write([int]$image.Bytes.Length)
        $writer.Write([int]$offset)
        $offset += $image.Bytes.Length
    }
    foreach ($image in $images) {
        $writer.Write([byte[]]$image.Bytes, 0, $image.Bytes.Length)
    }
    $writer.Flush()
    [System.IO.File]::WriteAllBytes($Out, $stream.ToArray())
} finally {
    $writer.Dispose()
    $stream.Dispose()
}

if ($PreviewPath) {
    $PreviewPath = [System.IO.Path]::GetFullPath($PreviewPath)
    $previewDir = Split-Path -Parent $PreviewPath
    if (-not (Test-Path $previewDir)) {
        New-Item -ItemType Directory -Force -Path $previewDir | Out-Null
    }
    $bmp = New-MarkBitmap -Size 256 -Center $centerRgb -Side $sideRgb -Ground $groundRgb
    try {
        $bmp.Save($PreviewPath, [System.Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $bmp.Dispose()
    }
}

Write-Host "Icon: $Out ($($images.Count) sizes)"

