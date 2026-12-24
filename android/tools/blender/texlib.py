"""Procedural texture helpers (numpy only). All noise tiles."""
import numpy as np, struct, zlib

def spectral(h, w, beta=2.0, seed=0, stretch=(1.0, 1.0), lo=0.0):
    """Tileable 1/f^beta noise in 0..1. stretch>1 elongates features along (y, x)."""
    r = np.random.default_rng(seed)
    fy = np.fft.fftfreq(h)[:, None] * h * stretch[0]
    fx = np.fft.rfftfreq(w)[None, :] * h * stretch[1]      # same units both ways, so blobs stay round
    f = np.sqrt(fx * fx + fy * fy); f[0, 0] = 1
    amp = f ** (-beta / 2); amp[f < lo] = 0; amp[0, 0] = 0
    n = np.fft.irfft2(amp * np.exp(2j * np.pi * r.random(f.shape)), s=(h, w))
    a, b = np.percentile(n, [0.5, 99.5])
    return np.clip((n - a) / (b - a), 0, 1)

def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

def mix(a, b, t):
    t = t[..., None] if np.ndim(t) == 2 else t
    return a * (1 - t) + b * t

def rgb(hexv): return np.array([(hexv >> 16 & 255), (hexv >> 8 & 255), hexv & 255]) / 255.0

def blur(a, s):
    """Tileable gaussian blur."""
    h, w = a.shape
    fy = np.fft.fftfreq(h)[:, None]; fx = np.fft.rfftfreq(w)[None, :]
    return np.fft.irfft2(np.fft.rfft2(a) * np.exp(-2 * (np.pi * s) ** 2 * (fx * fx + fy * fy)), s=(h, w))

def normal_map(height, strength):
    dx = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) * strength
    dy = (np.roll(height, -1, 0) - np.roll(height, 1, 0)) * strength
    n = np.dstack([-dx, dy, np.ones_like(height)])     # +Y up (glTF); rows run downwards
    return n / np.linalg.norm(n, axis=2, keepdims=True) * 0.5 + 0.5

def orm(rough, ao=None, metal=0.0):
    return np.dstack([np.ones_like(rough) if ao is None else ao, rough, np.full_like(rough, metal)])

def save_png(path, img):
    a = (np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8); h, w, _ = a.shape
    raw = np.hstack([np.zeros((h, 1), np.uint8), a.reshape(h, -1)]).tobytes()
    ch = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + ch(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + ch(b'IDAT', zlib.compress(raw, 6)) + ch(b'IEND', b''))
