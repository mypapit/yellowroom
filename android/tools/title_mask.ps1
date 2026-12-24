# Plain white-on-black lettering for title.py to wear down. Each part: text|relative size
param([string]$Family,[string]$Out,[single]$Tall=1.4,[single]$Gap=.05,[int]$Style=1)
Add-Type -AssemblyName System.Drawing
$b=New-Object Drawing.Bitmap 2048,360; $g=[Drawing.Graphics]::FromImage($b); $g.Clear('Black'); $g.SmoothingMode='AntiAlias'; $f=New-Object Drawing.FontFamily $Family
$sf=[Drawing.StringFormat]::GenericTypographic; $x=0; $all=New-Object Drawing.Drawing2D.GraphicsPath
foreach($p in @(@('THE',.56),@('YELLOWROOM',1.0),@('-',1.0),@('POCONG',1.0))){ foreach($c in $p[0].ToCharArray()){ $q=New-Object Drawing.Drawing2D.GraphicsPath; $q.AddString([string]$c,$f,$Style,200*$p[1],(New-Object Drawing.PointF 0,0),$sf); $r=$q.GetBounds(); $m=New-Object Drawing.Drawing2D.Matrix; $base=$f.GetCellAscent($Style)/$f.GetEmHeight($Style)*200*$p[1]; $lift=0; if($p[1] -lt 1){$lift=-200*.36*$Tall/$Tall}; $m.Translate($x-$r.X,$lift-$base); $q.Transform($m); $all.AddPath($q,$false); $x+=$r.Width+200*$Gap*$p[1] }; $x+=46 }
$r=$all.GetBounds(); $s=1700/$r.Width; $m=New-Object Drawing.Drawing2D.Matrix; $m.Translate(174,300); $m.Scale($s,$s*$Tall); $m.Translate(-$r.X,0); $all.Transform($m); $g.FillPath([Drawing.Brushes]::White,$all); $b.Save($Out,'Png'); $all.GetBounds().ToString()
