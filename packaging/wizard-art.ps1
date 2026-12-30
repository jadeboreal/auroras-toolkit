$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

function Write-WizardArt([int]$Width, [int]$Height, [string]$File) {
    $bitmap = [Drawing.Bitmap]::new($Width, $Height)
    try {
        $cx = [int]($Width / 2)
        $cy = [int]($Height * 0.39)
        for ($y = 0; $y -lt $Height; $y++) {
            for ($x = 0; $x -lt $Width; $x++) {
                $arc = [Math]::Exp(-[Math]::Pow(($y - ($Height * 0.62 + 0.19 * ($x - $cx))) / ($Height * 0.24), 2))
                $fade = $arc * (1 - $x / (1.5 * $Width))
                $color = [Drawing.Color]::FromArgb([int](15 + 21 * $fade), [int](25 + 95 * $fade), [int](44 + 80 * $fade))
                $distance = [Math]::Abs($x - $cx) + [Math]::Abs($y - $cy)
                if ($distance -ge $Width * 0.20 -and $distance -le $Width * 0.27) {
                    $color = [Drawing.Color]::FromArgb(144, 240, 202)
                }
                $bitmap.SetPixel($x, $y, $color)
            }
        }
        $bitmap.Save((Join-Path $PSScriptRoot $File), [Drawing.Imaging.ImageFormat]::Bmp)
    } finally { $bitmap.Dispose() }
}
Write-WizardArt 164 314 'aurora-wizard.bmp'
Write-WizardArt 55 55 'aurora-mark.bmp'
