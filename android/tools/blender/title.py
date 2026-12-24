"""The game's title lettering: worn paint with drips, on a transparent background.
Usage: blender -b -P title.py -- OUT.png [MASK.png]   Without a mask the letters are brushed by hand from the strokes below (no font, so no licence)."""
import bpy, sys, os, math, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); from texlib import spectral, blur
a = sys.argv[sys.argv.index('--') + 1:]; OUT = os.path.abspath(a[0]); W, H = 2048, 360; rng = np.random.default_rng(13)
sm = lambda lo, hi, t: (lambda k: k * k * (3 - 2 * k))(np.clip((t - lo) / (hi - lo), 0, 1))
Y, X = np.mgrid[0:H, 0:W].astype(np.float32)
def arc(cx, cy, rx, ry, a0, a1, n=14): return [(cx + rx * math.cos(math.radians(t)), cy + ry * math.sin(math.radians(t))) for t in np.linspace(a0, a1, n)]
bowl = [(.03, .03), (.27, .0), (.41, .1), (.42, .3), (.31, .45), (.05, .52)]
G = {'T': (.50, [[(-.02, .05), (.52, .0)], [(.26, .02), (.23, 1.04)]]), 'H': (.46, [[(.05, -.02), (.02, 1)], [(.43, .02), (.44, 1.05)], [(.02, .53), (.44, .46)]]),
     'E': (.42, [[(.05, 0), (.03, 1)], [(.03, .04), (.43, .0)], [(.04, .50), (.33, .46)], [(.03, .97), (.44, 1.0)]]), 'Y': (.50, [[(-.01, -.02), (.25, .50)], [(.52, .0), (.25, .50), (.21, 1.06)]]),
     'L': (.40, [[(.06, -.03), (.03, .97), (.42, 1.01)]]), 'O': (.47, [arc(.235, .5, .215, .49, -110, 262, 26)]), 'W': (.70, [[(0, 0), (.17, 1.02), (.35, .30), (.51, 1.0), (.71, -.03)]]),
     'R': (.46, [[(.05, 0), (.03, 1.03)], bowl, [(.17, .5), (.47, 1.05)]]), 'M': (.62, [[(.0, 1.03), (.07, .0), (.31, .66), (.55, -.02), (.60, 1.02)]]),
     'P': (.44, [[(.05, 0), (.03, 1.07)], bowl]), 'C': (.44, [arc(.25, .5, .23, .49, -48, -312, 22)]), 'N': (.47, [[(.03, 1.02), (.05, .0), (.42, 1.0), (.45, -.04)]]),
     'G': (.47, [arc(.25, .5, .23, .49, -50, -330, 22) + [(.47, .56)], [(.25, .57), (.50, .54)]]), '-': (.26, [[(0, .55), (.26, .50)]])}
word = np.zeros((H, W), np.float32)                                                # 1 where the last word is, for its colour
if len(a) > 1:
    m = np.array(bpy.data.images.load(os.path.abspath(a[1])).pixels, np.float32).reshape(H, W, 4)[::-1, :, 0]; field = blur(m, 2.2); field = (field - .5) * 2
    ends = []
    cols = np.where(m.max(0) > .5)[0]; gaps = np.where(np.diff(cols) > 34)[0]; split = cols[gaps[-1]] + 5 if len(gaps) else W; word = (X > split).astype(np.float32); foot = lambda x: (np.where(m[:, x] > .5)[0].max() if m[:, x].max() > .5 else None)
else:
    d = np.full((H, W), -9., np.float32); ends = []
    parts = [('THE', .60, -.0), ('YELLOWROOM', 1, 0), ('-', 1, 0), ('POCONG', 1, 0)]; gap, space = .155, .19
    total = sum(sum(G[c][0] + gap for c in t) * k + space for t, k, _ in parts) - space - gap; S = 1700 / total; S = min(S, 215); x = (W - total * S) / 2; top = 62; print('height', S)
    for t, k, _ in parts:
        if t == 'POCONG': word = (X > x - 12).astype(np.float32)
        for c in t:
            tilt = rng.uniform(-.03, .03); dy = rng.uniform(-.02, .02); grow = rng.uniform(.97, 1.05)
            for s in G[c][1]:
                q = [(x + (u + (0.5 - v) * tilt + rng.uniform(-.006, .006)) * S * k, top + (v * grow + dy) * S * k) for u, v in s]; L = np.cumsum([0] + [math.dist(p, r) for p, r in zip(q, q[1:])]); hairs = rng.random(27) ** 2.2; w0 = 14.5 * (k ** .5) * rng.uniform(.9, 1.12) * float(os.environ.get('WT', 1))
                for i, (p, r) in enumerate(zip(q, q[1:])):
                    vx, vy = r[0] - p[0], r[1] - p[1]; n = vx * vx + vy * vy + 1e-6; h = np.clip(((X - p[0]) * vx + (Y - p[1]) * vy) / n, 0, 1); dist = np.hypot(X - p[0] - h * vx, Y - p[1] - h * vy)
                    f = (L[i] + h * (L[i + 1] - L[i])) / L[-1]; wd = w0 * (1.12 - .42 * f ** 2.2) * (1 + .13 * np.sin(f * 7 + x)); u = ((X - p[0]) * vy - (Y - p[1]) * vx) / math.sqrt(n) / wd; hair = np.interp(u, np.linspace(-1.2, 1.2, 27), hairs)          # bristle tracks, opening up as the brush runs dry
                    d = np.maximum(d, 1 - dist / wd - hair * (.16 + 1.5 * sm(.45, 1.05, f)) * (dist < wd))
                if q[-1][1] > top + .8 * S * k: ends.append((q[-1][0], q[-1][1]))
            x += (G[c][0] + gap) * S * k
        x += space * S
    field = d
rough = spectral(H, W, 2.3, 3) - .5; fine = spectral(H, W, .7, 4) - .5; big = spectral(H, W, 2.3, 5)
yi = np.clip(Y + rough * 7, 0, H - 1).astype(int); xi = np.clip(X + (spectral(H, W, 2.4, 8) - .5) * 7, 0, W - 1).astype(int); field = field[yi, xi]
body = field + (spectral(H, W, 1.7, 9) - .5) * .42 + fine * .06
# drips run from the feet of some letters
if len(a) > 1: ends = [(x, foot(x)) for x in rng.integers(180, 1870, 26) if foot(x) is not None and foot(x) > 285]
for (ex, ey) in ends:
    if rng.random() < .62:
        ln = rng.uniform(12, 52); r = rng.uniform(2.2, 4.2); xx = X - ex - rng.uniform(-5, 5) - np.sin(Y / 17) * .8; t = np.clip((Y - ey + 10) / (ln + 10), 0, 1.0); wd = r * (1.5 - .8 * t) ; inside = (Y > ey - 10) & (Y < ey + ln)
        body = np.maximum(body, np.where(inside, 1 - np.abs(xx) / wd, -9)); body = np.maximum(body, 1 - np.hypot(xx, (Y - ey - ln) * .8) / (r * 1.25))
alpha = sm(.02, .16, body)
flake = sm(.60, .70, spectral(H, W, 1.7, 21) * .7 + big * .3 + .03); streak = sm(.66, .80, spectral(H, W, 1.6, 22, (1, 9)) + .02)
alpha *= 1 - .55 * flake * sm(-.2, .5, 1 - field * .45); alpha *= 1 - .30 * streak
yel, bone = np.array([1., .80, .30]), np.array([.97, .92, .80]); col = yel * (1 - word[..., None]) + bone * word[..., None]
shade = .90 + .22 * spectral(H, W, 1.9, 31) + .06 * fine; edge = sm(.0, .42, field); col = col * (shade * (.62 + .38 * edge))[..., None]; col = col * (1 - .22 * sm(.5, .9, big)[..., None] * np.array([.2, .6, 1.]))
q = np.zeros((H, W, 4), np.float32); q[..., :3] = np.clip(col, 0, 1); q[..., 3] = alpha; o = bpy.data.images.new('t', W, H, alpha=True); o.alpha_mode = 'STRAIGHT'; o.pixels = q[::-1].ravel(); o.filepath_raw = OUT; o.file_format = 'PNG'; o.save()
