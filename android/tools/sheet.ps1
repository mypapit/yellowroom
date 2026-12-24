# Contact sheet: sheet.ps1 OUT.png CELL COLS files...
param([string]$Out,[int]$Cell,[int]$Cols,[string[]]$Files)
Add-Type -AssemblyName System.Drawing
$rows=[math]::Ceiling($Files.Count/$Cols); $im=$Files|%{[Drawing.Image]::FromFile($_)}; $ch=[int]($Cell*$im[0].Height/$im[0].Width)
$b=New-Object Drawing.Bitmap ($Cell*$Cols),($ch*$rows); $g=[Drawing.Graphics]::FromImage($b); $g.InterpolationMode='HighQualityBicubic'
for($i=0;$i -lt $im.Count;$i++){ $h=[int]($Cell*$im[$i].Height/$im[$i].Width); $g.DrawImage($im[$i],($i%$Cols)*$Cell,[math]::Floor($i/$Cols)*$ch,$Cell,$h)}
$b.Save($Out,'Png')
