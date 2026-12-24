"""Glow on the lights, contrast, and a darker yellow floor band for the title. Usage: python store_grade.py (inside blender -b -P) -- IN.png OUT.png"""
import bpy, sys, os, numpy as np
i, o = map(os.path.abspath, sys.argv[sys.argv.index('--') + 1:][:2]); im = bpy.data.images.load(i); W, H = im.size
p = np.array(im.pixels, np.float32).reshape(H, W, -1)[::-1, :, :3].copy()
def blur(a, r):
    x = np.fft.rfftfreq(W)[None, :]; y = np.fft.fftfreq(H)[:, None]; g = np.exp(-2 * (np.pi * r) ** 2 * (x * x + y * y))
    return np.stack([np.fft.irfft2(np.fft.rfft2(a[..., c]) * g, (H, W)) for c in range(3)], -1)
u = W / 2048; hot = np.clip(p - .80, 0, 1) * np.array([1, .80, .48]) * 5
p = p + blur(hot, 9 * u) * .55 + blur(hot, 40 * u) * .9 + blur(hot, 110 * u) * .9
p = np.clip(p, 0, 1); p = p + (p * p * (3 - 2 * p) - p) * .35
y, x = np.mgrid[0:1:H * 1j, -1:1:W * 1j]; ss = lambda a, b, t: (lambda k: k * k * (3 - 2 * k))(np.clip((t - a) / (b - a), 0, 1))
p *= (1 - .30 * ss(.55, 1.1, np.abs(x)))[..., None]
band = (.72 * ss(.66, .84, y))[..., None]; p = p * (1 - band) + np.array([.085, .062, .022]) * band
q = np.ones((H, W, 4), np.float32); q[..., :3] = np.clip(p, 0, 1); n = bpy.data.images.new('o', W, H); n.pixels = q[::-1].ravel(); n.filepath_raw = o; n.file_format = 'PNG'; n.save()
