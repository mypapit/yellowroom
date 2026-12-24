# Draws the CRT screen images (640x480) with System.Drawing.
param([string]$Out)
Add-Type -AssemblyName System.Drawing
function New-Screen($name, [scriptblock]$draw) {
  $b = New-Object Drawing.Bitmap 640, 480; $g = [Drawing.Graphics]::FromImage($b); $g.TextRenderingHint = 'SingleBitPerPixelGridFit'
  & $draw $g
  $line = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(70, 0, 0, 0)); for ($y = 0; $y -lt 480; $y += 3) { $g.FillRectangle($line, 0, $y, 640, 1) }
  $g.Dispose(); $b.Save("$Out\$name.png", 'Png'); $b.Dispose() }
$mono = New-Object Drawing.Font 'Lucida Console', 15, ([Drawing.FontStyle]::Bold), ([Drawing.GraphicsUnit]::Pixel)
$ui = New-Object Drawing.Font 'Tahoma', 12, ([Drawing.FontStyle]::Regular), ([Drawing.GraphicsUnit]::Pixel)
$uib = New-Object Drawing.Font 'Tahoma', 12, ([Drawing.FontStyle]::Bold), ([Drawing.GraphicsUnit]::Pixel)
New-Screen 'screen_bsod' { param($g)
  $g.Clear([Drawing.Color]::FromArgb(0, 0, 168)); $w = [Drawing.Brushes]::White
  $g.FillRectangle((New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(170, 170, 170))), 270, 96, 100, 20)
  $g.DrawString('OFFICE', $mono, (New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(0, 0, 168))), 288, 98)
  $t = "A fatal exception 0E has occurred at 0028:C0011E36 in VXD`nHALLWAY(04) + 00010E36. The current employee will be`nterminated.`n`n*  Press any key to terminate the current employee.`n*  Press CTRL+ALT+DEL again to restart the building. You`n   will lose any unsaved exits in all corridors.`n`n`n               Press any key to continue _"
  $g.DrawString($t, $mono, $w, 50, 140) }
New-Screen 'screen_desk' { param($g)
  $g.Clear([Drawing.Color]::FromArgb(0, 128, 128)); $gray = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(192, 192, 192))
  $g.FillRectangle($gray, 0, 452, 640, 28); $g.DrawLine([Drawing.Pens]::White, 0, 453, 640, 453)
  $g.DrawRectangle([Drawing.Pens]::White, 4, 456, 58, 20); $g.DrawString('Begin', $uib, [Drawing.Brushes]::Black, 14, 459); $g.DrawString('3:07 AM', $ui, [Drawing.Brushes]::Black, 582, 459)
  $g.FillRectangle($gray, 90, 60, 470, 330); $g.DrawRectangle([Drawing.Pens]::Black, 90, 60, 470, 330); $g.FillRectangle((New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(0, 0, 128))), 93, 63, 464, 20)
  $g.DrawString('OVERTIME.XLS - 9,131 days', $uib, [Drawing.Brushes]::White, 98, 66); $g.FillRectangle([Drawing.Brushes]::White, 98, 90, 454, 294)
  $p = New-Object Drawing.Pen ([Drawing.Color]::FromArgb(180, 180, 180)); for ($i = 0; $i -lt 16; $i++) { $g.DrawLine($p, 98, 90 + $i * 19, 552, 90 + $i * 19) }; for ($i = 0; $i -lt 7; $i++) { $g.DrawLine($p, 98 + $i * 72, 90, 98 + $i * 72, 384) }
  for ($r = 0; $r -lt 15; $r++) { $g.DrawString(('{0:00}/11' -f ($r + 1)), $ui, [Drawing.Brushes]::Black, 102, 92 + $r * 19); $g.DrawString($(if ($r -lt 9) { 'PRESENT' } else { 'STILL HERE' }), $ui, $(if ($r -lt 9) { [Drawing.Brushes]::Black } else { [Drawing.Brushes]::DarkRed }), 174, 92 + $r * 19); $g.DrawString('24.0', $ui, [Drawing.Brushes]::Black, 320, 92 + $r * 19) } }
New-Screen 'screen_term' { param($g)
  $g.Clear([Drawing.Color]::FromArgb(4, 10, 5)); $gr = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(90, 255, 130))
  $g.DrawString("C:\STAFF>dir exit.*`n`n Volume in drive C is SECTOR04`n Directory of C:\STAFF`n`nFile not found`n`nC:\STAFF>who`n`n  1 user  in corridor`n  1 other in corridor`n`nC:\STAFF>_", $mono, $gr, 36, 40) }
