# Crops the store lettering to its visible pixels and writes the title screen image. Clear pixels lose their hidden colour, so it scales cleanly.
Add-Type -AssemblyName System.Drawing
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;
public static class Crop { public static string Run(string i, string o) {
  using (var raw = new Bitmap(i)) using (var b = raw.Clone(new Rectangle(0, 0, raw.Width, raw.Height), PixelFormat.Format32bppArgb)) {
    int w = b.Width, h = b.Height, l = w, t = h, r = -1, m = -1; var d = b.LockBits(new Rectangle(0, 0, w, h), ImageLockMode.ReadWrite, PixelFormat.Format32bppArgb); var p = new int[w * h]; Marshal.Copy(d.Scan0, p, 0, p.Length);
    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int a = (p[y * w + x] >> 24) & 255; if (a == 0) p[y * w + x] = 0; if (a > 8) { l = Math.Min(l, x); r = Math.Max(r, x); t = Math.Min(t, y); m = Math.Max(m, y); } }
    Marshal.Copy(p, 0, d.Scan0, p.Length); b.UnlockBits(d); var q = Rectangle.FromLTRB(l, t, r + 1, m + 1);
    using (var c = b.Clone(q, PixelFormat.Format32bppArgb)) c.Save(o, ImageFormat.Png); return q.ToString(); } } }
'@
$root = Split-Path $PSScriptRoot
[Crop]::Run("$root/dist/store/title-lettering.png", "$root/app/src/main/res/drawable-nodpi/title.png")
