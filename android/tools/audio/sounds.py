# Synthesises every sound of the game. Usage: python sounds.py OUTDIR   (needs numpy only)
import sys, wave, numpy as np
R = 32000; OUT = sys.argv[1]; rng = np.random.default_rng(404)
def t(s): return np.arange(int(R * s)) / R
def save(name, x, peak=.9):
    x = np.asarray(x, float); x = x - x.mean(); x = x / (np.abs(x).max() + 1e-9) * peak
    with wave.open(f'{OUT}/{name}.wav', 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x * 32767).astype('<i2').tobytes())
    print(f'{name:12s} {len(x)/R:6.2f}s rms {np.sqrt((x**2).mean()):.3f}')
def noise(n, shape):                       # periodic noise with a spectrum: loops without a seam
    f = np.fft.rfftfreq(n, 1 / R); s = np.exp(2j * np.pi * rng.random(len(f))) * shape(f); s[0] = 0
    x = np.fft.irfft(s, n); return x / x.std()
def band(lo, hi, k=4): return lambda f: 1 / np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * k)) / np.sqrt(1 + (f / hi) ** (2 * k))
def tone(x, f, s, ph=None): f = round(f * s) / s; return np.sin(2 * np.pi * f * x + (rng.random() * 6.28 if ph is None else ph))   # whole cycles in the loop
def slow(n, s, lo, hi, rate): m = noise(n, lambda f: (f > 0) & (f < rate)); return lo + (hi - lo) * (np.tanh(m) + 1) / 2
def filt(x, shape): n = len(x); f = np.fft.rfftfreq(2 * n, 1 / R); return np.fft.irfft(np.fft.rfft(x, 2 * n) * shape(f), 2 * n)[:n]
def env(x, a, d): return np.minimum(x / a, 1) * np.exp(-np.maximum(x - a, 0) / d)
def room(x, secs, wet, lo=80, hi=2500):    # long concrete-corridor tail
    n = int(R * secs); ir = rng.standard_normal(n) * np.exp(-6.9 * np.arange(n) / n); ir = filt(ir, band(lo, hi, 2)); ir /= np.sqrt((ir ** 2).sum())
    m = len(x) + n; y = np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(ir, m), m); y[:len(x)] += x / max(wet, 1e-6); return y

# ---- loops
s = 8; x = t(s); n = len(x)
def ballast(x, s, rough):                  # 100 Hz mains-doubled buzz: harmonics up to several kHz, so that it also carries on phone speakers
    y = np.zeros_like(x)
    for k in range(1, 46): y += tone(x, 100 * k, s) * (1 / k ** .72) * (1.5 if k in (1, 2, 5, 11, 12) else 1) * (.6 + .8 * rng.random()) * (rough if k % 2 else 1)
    y += .25 * tone(x, 50, s); return y
b = ballast(x, s, .75)
save('hum', b * slow(n, s, .88, 1.06, 1.2) + .22 * noise(n, band(2200, 7000)) * (.6 + .4 * np.abs(np.sin(2 * np.pi * 50 * x))), .7)
g = (noise(n, lambda f: (f > 0) & (f < 7)) > -.1).astype(float); g = np.fft.irfft(np.fft.rfft(g) * np.exp(-(np.fft.rfftfreq(n, 1 / R) / 260) ** 2), n)
cr = np.zeros(n); at = rng.integers(0, n, 420); cr[at] = rng.standard_normal(420) ** 3; cr = np.fft.irfft(np.fft.rfft(cr) * band(900, 9000, 2)(np.fft.rfftfreq(n, 1 / R)), n); cr /= np.abs(cr).max()
save('sick', (ballast(x, s, 1.25) * (.18 + .82 * g) + 9 * cr * (.3 + g)), .8)
s = 28; x = t(s); n = len(x); d = np.zeros(n)
for f, a in ((36.7, 1), (38.9, .9), (55, .8), (58.3, .65), (73.4, .5), (77.8, .42), (110, .26), (116.5, .24), (164.8, .12), (174.6, .12), (233, .07), (247, .06)): d += a * tone(x, f, s) * slow(n, s, .1, 1, .16) + a * .3 * tone(x, 2 * f, s) * slow(n, s, 0, 1, .2)
d += 1.1 * noise(n, band(40, 170, 2)) * slow(n, s, .15, 1, .12) + .35 * noise(n, band(280, 620, 3)) * slow(n, s, 0, 1, .1)
for f in (311, 329.6, 466): d += .11 * tone(x, f, s) * slow(n, s, 0, 1, .09) * (1 + .3 * tone(x, 4.4, s))
save('drone', d)
s = 12; x = t(s); n = len(x); save('vent', noise(n, band(60, 420, 1)) * slow(n, s, .6, 1, .4) + .25 * noise(n, band(700, 2600, 2)) * slow(n, s, .3, 1, .5) + .3 * tone(x, 47, s) * slow(n, s, .3, 1, .5))
s = 9; x = t(s); n = len(x); q = np.zeros(n)
for f in (622, 659, 698, 740, 1244, 1318, 1397): q += tone(x, f, s) * slow(n, s, .1, 1, 1.6) * (1 + .5 * tone(x, 7 + rng.random() * 3, s)) * (600 / f)
save('strings', q + .7 * noise(n, band(600, 1500, 3)) * slow(n, s, 0, 1, 1), .7)
s = 6; x = t(s); n = len(x); save('crt', .5 * noise(n, band(140, 900, 1)) + .5 * tone(x, 100, s) + .3 * tone(x, 200, s) + .22 * tone(x, 7812.5, s) * slow(n, s, .5, 1, 3) + .12 * tone(x, 11000, s), .6)
s = 6; x = t(s); n = len(x); w = noise(n, band(250, 900, 2)) * (.5 + .5 * np.maximum(0, tone(x, 1 / 3, s, 0))) ; save('breath', w, .7)

# ---- one shots
for i in range(4):                         # shoe on damp carpet
    x = t(.30); y = 1.1 * np.sin(2 * np.pi * (72 + 8 * i) * x * (1 - x)) * env(x, .004, .035) + .55 * filt(rng.standard_normal(len(x)), band(180, 1100 + 200 * i, 2)) * env(x, .006, .045) + .25 * filt(rng.standard_normal(len(x)), band(1500, 5000, 2)) * env(np.maximum(x - .05, 0), .02, .05); save(f'step{i}', y, .8)
for i in range(3):                         # wet tile
    x = t(.34); y = filt(rng.standard_normal(len(x)), band(500, 3800, 2)) * env(x, .002, .022) + .6 * np.sin(2 * np.pi * 145 * x) * env(x, .002, .03) + .5 * filt(rng.standard_normal(len(x)), band(1800, 7000, 2)) * env(np.maximum(x - .03, 0), .03, .06); save(f'tile{i}', room(y, .5, .35, 300, 5000), .8)
for i in range(3):                         # both bound feet landing: heavy, dead thud, floor boom, then the shroud settling
    x = t(.75); f = 54 - 4 * i; y = 1.6 * np.sin(2 * np.pi * (f * x + 26 * .03 * (1 - np.exp(-x / .03)))) * env(x, .003, .13) + .8 * filt(rng.standard_normal(len(x)), band(90, 700, 2)) * env(x, .003, .05) + .22 * filt(rng.standard_normal(len(x)), band(900, 4200, 2)) * env(np.maximum(x - .06, 0), .05, .12); save(f'hop{i}', room(y, 1.1, .4, 40, 900), .95)
for i in range(2):
    x = t(.5); y = filt(rng.standard_normal(len(x)), band(900, 5200, 2)) * np.sin(np.pi * x / .5) ** 2 * (.5 + .5 * np.abs(np.sin(2 * np.pi * (9 + 3 * i) * x))); save(f'cloth{i}', y, .6)
for i in range(5):                         # drop into standing water: rising bubble tone, then a long tiled echo
    x = t(.22); f0 = 620 + 230 * i + 60 * rng.random(); y = np.sin(2 * np.pi * (f0 * x + f0 * 1.9 * x ** 2)) * env(x, .0015, .028) + .5 * np.sin(2 * np.pi * f0 * 1.9 * x) * env(np.maximum(x - .055, 0), .001, .014) * (x > .055) + .25 * filt(rng.standard_normal(len(x)), band(2500, 9000, 2)) * env(x, .0005, .004); save(f'drip{i}', room(y, 1.9, .55, 300, 5200), .85)
x = t(1.9); ph = np.cumsum(120 + 95 * np.sin(np.pi * x / 1.9) + 34 * noise(len(x), lambda f: (f > 0) & (f < 9))) / R; saw = (ph % 1 < .07).astype(float); y = filt(saw, lambda f: sum(np.exp(-((f - c) / w) ** 2) * a for c, w, a in ((420, 90, 1), (980, 140, .9), (1750, 210, .7), (2900, 400, .35)))); save('creak', room(y * np.sin(np.pi * x / 1.9) ** .6, .9, .3), .75)
x = t(3.4); y = sum(a * np.sin(2 * np.pi * f * x) * np.exp(-x / d) for f, a, d in ((196, 1, 1.4), (207.6, .7, 1.2), (392.4, .5, .9), (587, .4, .7), (933, .3, .5), (1568, .18, .3))) * np.minimum(x / .004, 1); save('mark', room(y, 1.6, .35), .8)
x = t(.6); y = sum(filt(rng.standard_normal(len(x)), band(200, 2600, 2)) * env(np.maximum(x - o, 0), .001, .02) * (x > o) + .8 * np.sin(2 * np.pi * 118 * x) * env(np.maximum(x - o, 0), .002, .05) * (x > o) for o in (0, .13, .21)); save('locked', room(y, .8, .3), .85)
x = t(2.6); y = 1.4 * filt(rng.standard_normal(len(x)), band(60, 1500, 2)) * env(x, .002, .06) + np.sin(2 * np.pi * 46 * x) * env(x, .003, .5) + .35 * sum(np.sin(2 * np.pi * f * x) for f in (220, 330, 495)) * env(np.maximum(x - .5, 0), .5, .7); save('exit', room(y, 1.6, .4), .9)
x = t(2.2); c = np.exp(-np.maximum(x - .12, 0) / .55) * np.minimum(x / .012, 1); y = np.zeros(len(x))    # the face: shrieking cluster over a low impact
for f in (740, 784, 831, 1109, 1175, 1480, 1568, 2217, 2349): y += np.sin(2 * np.pi * np.cumsum(f * (1 + .05 * np.exp(-x / .2)) * (1 + .012 * np.sin(2 * np.pi * (8 + f % 5) * x))) / R) * 700 / f
y = np.tanh(1.3 * y) * c + 1.2 * np.tanh(2 * filt(rng.standard_normal(len(x)), band(500, 4500, 2))) * np.exp(-x / .35) + 2.2 * np.sin(2 * np.pi * (41 * x + 3 * (1 - np.exp(-x / .05)))) * np.exp(-x / .6); save('sting', room(y, 1.4, .3, 60, 5000), .98)
for i in range(3):                         # something heavy, several rooms away
    x = t(1.2); y = np.sin(2 * np.pi * (43 + 7 * i) * x) * env(x, .006, .25) + filt(rng.standard_normal(len(x)), band(50, 330 + 120 * i, 2)) * env(x, .004, .09); 
    if i == 2: y += .5 * sum(np.sin(2 * np.pi * f * x) * np.exp(-x / .35) for f in (311, 517, 803))
    save(f'bang{i}', room(y, 3.2, 1.2, 40, 750), .9)
for i in range(3):                         # building groan, close to a voice
    L = 4.2; x = t(L); f = (68 + 14 * i) * (1 + .22 * np.sin(np.pi * x / L * (1 + i * .5)) + .02 * noise(len(x), lambda f: (f > 0) & (f < 6))); ph = np.cumsum(f) / R; y = filt(2 * (ph % 1) - 1, lambda q: sum(np.exp(-((q - c) / w) ** 2) * a for c, w, a in ((240, 80, 1), (590 + 90 * i, 110, .55), (1050, 160, .25)))); save(f'groan{i}', room(y * np.sin(np.pi * x / L) ** 1.6, 2.8, .9, 50, 1300), .8)
for i in range(3):                         # breathy syllables, no words
    L = 2.4; x = t(L); m = np.clip(noise(len(x), lambda f: (f > 1) & (f < 6)) + .2, 0, 2) * np.sin(np.pi * x / L); c = 1100 + 500 * i; y = filt(rng.standard_normal(len(x)), band(c * .6, c * 1.9, 3)) * m + .6 * filt(rng.standard_normal(len(x)), band(3500, 7500, 2)) * np.roll(m, 1500) ; save(f'whisper{i}', room(y, 1.2, .5, 400, 6000), .6)
for i in range(2):
    x = t(.16); y = filt(rng.standard_normal(len(x)), band(1800, 9000, 2)) * env(x, .0004, .006) + .5 * np.sin(2 * np.pi * (2600 + 700 * i) * x) * env(x, .0005, .02); save(f'tick{i}', room(y, .3, .3, 800, 8000), .6)
x = t(.9); y = np.sin(2 * np.pi * (47 * x + .5 * (1 - np.exp(-x / .02)))) * env(x, .006, .06) + .8 * np.sin(2 * np.pi * 41 * x) * env(np.maximum(x - .27, 0), .006, .08) * (x > .27); y += .3 * filt(np.tanh(3 * y), band(90, 400, 2)); save('heart', y, .9)
x = t(.12); save('click', filt(rng.standard_normal(len(x)), band(900, 4000, 2)) * env(x, .001, .012), .5)
