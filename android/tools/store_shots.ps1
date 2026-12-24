# Turns raw phone captures into Google Play screenshots: 24-bit PNG, no transparency. Usage: store_shots.ps1 <captures> <out>
param($src, $out)
Add-Type -AssemblyName System.Drawing
$pick = [ordered]@{ '01-pocong-in-corridor'='e02'; '02-mark-found'='a30'; '03-blue-screen'='f05'; '04-something-is-hopping'='a24'; '05-green-door-unlocked'='b08'; '06-washroom'='f06'; '07-fallen-lamp'='b01'; '08-pocong-close'='c01' }
foreach ($k in $pick.Keys) { $i = [Drawing.Image]::FromFile("$src\$($pick[$k]).png"); $b = New-Object Drawing.Bitmap $i.Width, $i.Height, ([Drawing.Imaging.PixelFormat]::Format24bppRgb)
  $g = [Drawing.Graphics]::FromImage($b); $g.DrawImage($i, 0, 0, $i.Width, $i.Height); $b.Save("$out\$k.png", [Drawing.Imaging.ImageFormat]::Png); $g.Dispose(); $b.Dispose(); $i.Dispose() }
