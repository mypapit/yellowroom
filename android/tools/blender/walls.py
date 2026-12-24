"""Worn office wallpaper, carpet and ceiling-tile textures. Wall V spans floor to ceiling once, so drips
start at the top and dirt gathers at the skirting. Run with Blender's Python: blender -b -P walls.py -- OUTDIR"""
import sys, os, math
import numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from texlib import *
OUT = os.path.abspath(sys.argv[sys.argv.index('--') + 1]); os.makedirs(OUT, exist_ok=True)
H, W = 1024, 2048                       # 3.05 m high, 6.1 m wide
yy, xx = np.mgrid[0:H, 0:W]; v = yy / H; u = xx / W        # v: 0 ceiling, 1 floor

def warp(a, dx, dy): return a[(yy + dy.astype(int)) % H, (xx + dx.astype(int)) % W]
def ridge(seed, beta, width):
    n = spectral(H, W, beta, seed); return 1 - smooth(0, width, np.abs(n - .5))

def wall(name, seed, wear, damp, tears, mould):
    s = seed * 100; r = np.random.default_rng(s)
    big, mid, fine = spectral(H, W, 3.0, s + 1), spectral(H, W, 2.0, s + 2), spectral(H, W, .8, s + 3)
    grit = r.random((H, W))
    # paper: faded stripe with a small damask motif, printed unevenly
    stripe = .5 + .5 * np.sign(np.sin(2 * math.pi * u * 32)); stripe = blur(stripe, 1.2)
    cx, cy = (u * 32) % 1 - .5, ((v * 16 + .5 * (np.floor(u * 32) % 2)) % 1) - .5
    rad = np.hypot(cx * 1.5, cy); ang = np.arctan2(cy, cx * 1.5)
    motif = (1 - smooth(.0, .05, np.abs(rad - .23 - .06 * np.cos(ang * 4)))) + (1 - smooth(.03, .08, rad))
    paper = mix(rgb(0xb59a52), rgb(0xa78a45), stripe)
    paper = mix(paper, rgb(0x87703a), np.clip(motif, 0, 1) * .42 * smooth(.2, .7, mid))
    paper = mix(paper, rgb(0xc7b27a), smooth(.55, .95, big) * .55)                     # sun-faded patches
    paper = mix(paper, rgb(0x7c6331), smooth(.55, .95, 1 - big) * .55)                 # nicotine
    height = .10 * motif + .25 * fine + .10 * stripe
    # vertical paper seams, lifting in places
    seam = np.zeros((H, W))
    for k in range(8):
        x0 = (k * W / 8 + 7 * np.sin(yy[:, 0] / 190 + k)).astype(int)
        d = np.abs((xx - x0[:, None] + W // 2) % W - W // 2); seam = np.maximum(seam, 1 - smooth(0, 3.5, d))
        lift = smooth(.5, .8, mid[:, (k * W // 8) % W])[:, None]; height += 1.6 * lift * (1 - smooth(0, 26, d)) * (d > 1)
    paper = mix(paper, rgb(0x3b2d17), seam * (.25 + .6 * mid)); height -= seam * 1.5
    # torn paper showing plaster, then crumbled plaster showing brown board
    edge = spectral(H, W, 3.4, s + 4, (.75, 1), 3) * .86 + spectral(H, W, 2.2, s + 5) * .14
    bias = .10 * np.exp(-((v - .02) / .10) ** 2) + .13 * np.exp(-((v - .97) / .13) ** 2)
    t = edge + bias; th = np.quantile(t, 1 - tears)
    torn = smooth(th, th + .008, t); rim = smooth(th - .030, th, t) * (1 - torn)
    under = smooth(th + .115, th + .123, t + (fine - .5) * .05)
    plaster = mix(rgb(0xa79c86), rgb(0x7d725e), mid) * (.80 + .35 * fine)[..., None]
    board = mix(rgb(0x4a3a28), rgb(0x2b2118), fine) * (.8 + .4 * spectral(H, W, 1.6, s + 6, (.2, 6)))[..., None]
    base = mix(paper, rgb(0xc9b98f), rim * .85)                                        # white torn edge
    shadow = np.roll(torn, (5, 3), (0, 1)) * torn
    col = mix(base, mix(plaster, board, under), torn)
    col = mix(col, rgb(0x1c140b), np.clip(torn - shadow, 0, 1) * .7)
    height = height * (1 - torn) + 3.2 * rim + torn * (-3.0 + 1.2 * fine - 2.5 * under)
    # cracks
    cr = ridge(s + 7, 2.6, .010) * smooth(.52, .72, spectral(H, W, 2.6, s + 8)); col = mix(col, rgb(0x1a130b), cr * .85); height -= cr * 3
    # damp: broad tide-marked blooms from the ceiling and narrow drips
    front = .22 + damp * .55 * spectral(1, W, 2.2, s + 9)[0][None, :] + .10 * (mid - .5)
    wet = 1 - smooth(front - .22, front, v); tide = np.exp(-((v - front) / .010) ** 2) * smooth(.35, .6, mid)
    col = mix(col, col * rgb(0x9c7f4c), wet * .75 * min(1, damp * 1.6)); col = mix(col, rgb(0x4b3416), tide * .55 * min(1, damp * 2))
    for _ in range(int(16 + 46 * damp)):
        x0, w, L, y0 = r.integers(W), r.uniform(1.2, 7), r.uniform(.15, .85), r.choice([0, 0, r.uniform(0, .4)])
        x = x0 + 6 * np.sin(v * r.uniform(2, 6) + r.uniform(0, 6)); d = np.abs((xx - x + W / 2) % W - W / 2)
        a = np.exp(-(d / (w * (1.15 - .4 * np.clip((v - y0) / L, 0, 1)))) ** 2) * smooth(y0 - .01, y0 + .02, v) * (1 - smooth(y0 + L * .55, y0 + L, v + (fine - .5) * .06))
        col = mix(col, rgb(0x2f200e), a * r.uniform(.25, .7))
    # grime: skirting, hand height, soot at the ceiling, mould colonies
    dirt = smooth(.62, 1.02, v + (mid - .5) * .42) * .85 + .30 * np.exp(-((v - .58) / .07) ** 2) * smooth(.45, .8, mid) + .5 * (1 - smooth(0, .10, v + (big - .5) * .1))
    col = mix(col, rgb(0x241b0f), np.clip(dirt * wear, 0, .93))
    mn = .45 * blur(spectral(H, W, 1.2, s + 10, (1, 1), 60), .8) + .55 * spectral(H, W, 2.0, s + 12, (1, 1), 8); zone = smooth(.50, .85, spectral(H, W, 3, s + 11) + .28 * (1 - v) * wet + .16 * smooth(.75, 1, v))
    mq = smooth(.58 - .12 * zone, .74 - .12 * zone, mn) * zone; col = mix(col, rgb(0x14160d), np.clip(mq * mould * 1.5, 0, .92))
    # scuffs and gouges at chair and trolley height
    for _ in range(int(26 * wear)):
        x0, y0, L, sl = r.integers(W), r.uniform(.60, .93), r.uniform(30, 260), r.uniform(-.12, .12)
        dx = (xx - x0) % W; on = (dx < L); d = np.abs(yy - (y0 * H + dx * sl + 2 * np.sin(dx / 17)))
        a = on * (1 - smooth(.4, r.uniform(1.4, 3.2), d)); col = mix(col, rgb(0x20180e) if r.random() < .6 else rgb(0xb8a67c), a * .7); height -= a * 1.6
    col = col * (.86 + .20 * fine + .08 * grit)[..., None]
    save_png(f'{OUT}/{name}_c.png', col)
    save_png(f'{OUT}/{name}_n.png', normal_map(blur(height + grit * .10, .8), 1.15)[::2, ::2])

which = sys.argv[sys.argv.index('--') + 2:] or ['wall_a', 'wall_b', 'wall_hall', 'floor', 'ceiling']
if 'wall_a' in which: wall('wall_a', 3, .85, .45, .045, .55)
if 'wall_b' in which: wall('wall_b', 5, 1.0, .85, .125, .9)
if 'wall_hall' in which: wall('wall_hall', 8, 1.0, .70, .17, 1.0)

N = 1024; yy, xx = np.mgrid[0:N, 0:N]; H = W = N
if 'floor' in which:                                                     # damp loop-pile carpet, 4 m tile
    r = np.random.default_rng(50); big, mid, fine = spectral(N, N, 3, 51), spectral(N, N, 2, 52), spectral(N, N, .6, 53)
    loop = (.5 + .5 * np.sin(xx * 2 * math.pi / 8)) * (.5 + .5 * np.sin(yy * 2 * math.pi / 8 + math.pi * ((xx // 8) % 2))); g = r.random((N, N))
    c = mix(rgb(0x7a6a42), rgb(0x5a4c2e), mid); c = c * (.62 + .42 * loop + .25 * (g - .5) + .2 * fine)[..., None]
    c = mix(c, rgb(0x2a2013), smooth(.56, .86, big) * .72); ring = np.exp(-((big - .60) / .012) ** 2); c = mix(c, rgb(0x1d150b), ring * .6)
    worn = smooth(.66, .92, spectral(N, N, 2.6, 54)); c = mix(c, rgb(0x8d8265) * (.7 + .3 * fine)[..., None], worn * .45)
    lint = smooth(.985, 1, r.random((N, N))); c = mix(c, rgb(0xa89c7c), blur(lint, .7) * .8)
    save_png(f'{OUT}/floor_c.png', c); save_png(f'{OUT}/floor_n.png', normal_map(blur(loop * 1.6 * (1 - worn * .7) + g * .5, .8), .9)[::2, ::2])
if 'ceiling' in which:                                                   # 60 cm mineral tiles in a grid, 2.4 m tile
    r = np.random.default_rng(60); big, mid, fine = spectral(N, N, 3, 61), spectral(N, N, 2, 62), spectral(N, N, .7, 63)
    T = N // 4; gx, gy = np.minimum(xx % T, T - xx % T), np.minimum(yy % T, T - yy % T); d = np.minimum(gx, gy)
    tone = r.uniform(.82, 1.04, (4, 4))[yy // T, xx // T]; sag = r.uniform(0, 1, (4, 4))[yy // T, xx // T]
    pit = smooth(.70, .86, spectral(N, N, .9, 64)); c = mix(rgb(0xbdb18f), rgb(0x9f9270), mid) * tone[..., None]; c = mix(c, rgb(0x4b4028), pit * .55)
    st = smooth(.60, .66, big + (mid - .5) * .12); ring = np.exp(-((big + (mid - .5) * .12 - .60) / .014) ** 2)
    c = mix(c, c * rgb(0xb08a4e), st * .9); c = mix(c, rgb(0x4d3414), ring * .8); c = mix(c, rgb(0x15150d), smooth(.62, .85, spectral(N, N, 1.6, 65)) * st * .8)
    bar = 1 - smooth(5, 7, d); c = mix(c, mix(rgb(0x8d8568), rgb(0x59451f), smooth(.5, .8, mid)), bar); c = mix(c, rgb(0x1f190e), np.exp(-((d - 8) / 2.2) ** 2) * .8)
    hole = ((yy // T == 2) & (xx // T == 1)); c = np.where((hole & (d > 7))[..., None], rgb(0x0c0a06) * (.6 + .8 * fine)[..., None], c)
    save_png(f'{OUT}/ceiling_c.png', c); save_png(f'{OUT}/ceiling_n.png', normal_map(blur(bar * 4 - pit * 1.5 + fine * .4, .8), .8)[::2, ::2])
if 'tile' in which:                                                      # washroom wall: 15 cm glazed tiles, same 6.1 x 3.05 m span as the wallpaper
    H, W = 1024, 2048; yy, xx = np.mgrid[0:H, 0:W]; v = yy / H; r = np.random.default_rng(70)
    big, mid, fine = spectral(H, W, 3, 71), spectral(H, W, 2, 72), spectral(H, W, .8, 73); T = 51.2
    ix, iy = (xx // T).astype(int), (yy // T).astype(int); d = np.minimum(np.minimum(xx % T, T - xx % T), np.minimum(yy % T, T - yy % T))
    tone = r.uniform(.80, 1.05, (21, 41))[iy, ix]; gone = (r.random((21, 41)) < .055 + .10 * (np.arange(21) / 20 > .75)[:, None])[iy, ix]; tilt = r.uniform(-1, 1, (2, 21, 41))
    c = mix(rgb(0xb4b092), rgb(0x918f70), mid) * tone[..., None]; band = iy == 11; c = np.where(band[..., None], rgb(0x4c5a42) * (tone * (.8 + .4 * mid))[..., None], c)
    grout = 1 - smooth(1.5, 3.0, d); c = mix(c, rgb(0x2b2415), grout); c = np.where((gone & (d > 1.5))[..., None], rgb(0x5d523e) * (.55 + .8 * fine)[..., None], c)
    crk = (1 - smooth(0, .006, np.abs(spectral(H, W, 2.4, 74) - .5))) * smooth(.5, .7, big); c = mix(c, rgb(0x1a150c), crk * .9)
    for _ in range(46):
        x0, w, L, y0 = r.integers(W), r.uniform(2, 9), r.uniform(.2, .8), r.choice([0, r.uniform(.1, .6)]); dx = np.abs((xx - x0 - 5 * np.sin(v * 5) + W / 2) % W - W / 2)
        a = np.exp(-(dx / w) ** 2) * smooth(y0 - .01, y0 + .01, v) * (1 - smooth(y0 + L * .5, y0 + L, v)); c = mix(c, rgb(0x5a3513) if r.random() < .5 else rgb(0x1f2414), a * r.uniform(.25, .65))
    m = smooth(.52, .72, spectral(H, W, 1.8, 75)) * smooth(.45, .8, big + .35 * smooth(.55, 1, v)); c = mix(c, rgb(0x15190e), m * .85); c = mix(c, rgb(0x221b0f), smooth(.72, 1.02, v + (mid - .5) * .3) * .8)
    h = np.where(gone, -4 + fine * 2, tilt[0][iy, ix] * (xx % T) / T + tilt[1][iy, ix] * (yy % T) / T) - grout * 3 - crk * 2
    save_png(f'{OUT}/tile_c.png', c * (.92 + .12 * fine)[..., None]); save_png(f'{OUT}/tile_n.png', normal_map(blur(h, .8), .9)[::2, ::2])
