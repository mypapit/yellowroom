# Lays the title lettering over the graded plate and exports 24-bit RGB. store_title.ps1 PLATE.png TITLE.png OUT.png
param([string]$Plate,[string]$Title,[string]$Out,[single]$Top=704,[single]$Scale=.92)
Add-Type -AssemblyName System.Drawing
$b=New-Object Drawing.Bitmap 2048,1000,([Drawing.Imaging.PixelFormat]::Format24bppRgb); $g=[Drawing.Graphics]::FromImage($b); $g.InterpolationMode='HighQualityBicubic'; $im=[Drawing.Image]::FromFile($Plate); $g.DrawImage($im,0,0,2048,1000)
$t=[Drawing.Image]::FromFile($Title); $w=$t.Width*$Scale; $h=$t.Height*$Scale; $l=(2048-$w)/2
$sh=New-Object Drawing.Imaging.ColorMatrix; $sh.Matrix00=0;$sh.Matrix11=0;$sh.Matrix22=0;$sh.Matrix33=.16; $ia=New-Object Drawing.Imaging.ImageAttributes; $ia.SetColorMatrix($sh)
foreach($r in 4,8,12){for($k=0;$k -lt 8;$k++){ $dx=$r*[math]::Cos($k*.785); $dy=$r*[math]::Sin($k*.785); $pts=[Drawing.Rectangle]::Round((New-Object Drawing.RectangleF ($l+$dx),($Top+$dy),$w,$h)); $g.DrawImage($t,$pts,0,0,$t.Width,$t.Height,'Pixel',$ia)}}
$g.DrawImage($t,$l,$Top,$w,$h)
$o=New-Object Drawing.Bitmap 1024,500,([Drawing.Imaging.PixelFormat]::Format24bppRgb); $h2=[Drawing.Graphics]::FromImage($o); $h2.InterpolationMode='HighQualityBicubic'; $h2.PixelOffsetMode='HighQuality'; $h2.DrawImage($b,(New-Object Drawing.Rectangle 0,0,1024,500)); $o.Save($Out,'Png')
