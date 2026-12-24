/**
 * The app's binaural mixer, ported from android/.../audio/Mixer.kt so that the levels stay the same. Each placed sound gets
 * a time difference between the ears, a head shadow, distance fall-off, muffling through walls and a share of the corridor echo.
 */
export const RATE = 32000;
const EAR = .00033 * RATE, BLOCK = 512, { abs, max, min, hypot, sin, cos, PI, tanh, floor, sqrt } = Math;
const LENS = [907, 1151, 1409, 1693, 1999, 2281, 2593, 2939];

class Voice {
  constructor(data, loop, placed, echo, near, reach) {
    Object.assign(this, { data, loop, placed, echo, near, reach, x: 0, z: 0, gain: 0, rate: 1, wall: 0, at: 0, done: false, gl: 0, gr: 0, dl: 0, dr: 0, cl: 1, cr: 1, fl: 0, fr: 0, fresh: true });
  }
  sample(p) {
    const d = this.data, n = d.length; let i = floor(p); const f = p - i;
    if (this.loop) { i %= n; if (i < 0) i += n; const j = i + 1 === n ? 0 : i + 1; return d[i] + (d[j] - d[i]) * f; }
    return i < 0 || i + 1 >= n ? 0 : d[i] + (d[i + 1] - d[i]) * f;
  }
  skip(n) { this.at += n; if (this.loop) this.at %= this.data.length; else if (this.at > this.data.length + 64) this.done = true; }
  mix(m, l, r, send, n) {
    let tl = this.gain, tr = this.gain, pan = 0, back = 0;
    if (this.placed) {
      const dx = this.x - m.earX, dz = this.z - m.earZ, d = hypot(dx, dz), s = sin(m.earYaw), c = cos(m.earYaw);      // yaw 0 looks along -z
      const k = d < .01 ? 0 : 1 / d, close = min(1, d / .6); pan = (dx * c - dz * s) * k * close; back = max(0, (dx * s + dz * c) * k) * close;
      const e = 1 - min(1, d / this.reach), fall = this.near / max(this.near, d) * sqrt(e * e * (3 - 2 * e)) * (1 - .55 * this.wall), a = (pan + 1) * PI / 4;
      tl = this.gain * fall * (.16 + .84 * cos(a)) * 1.2; tr = this.gain * fall * (.16 + .84 * sin(a)) * 1.2;
    }
    const wantL = max(0, pan) * 2 * EAR, wantR = max(0, -pan) * 2 * EAR, open = (1 - .80 * this.wall) * (1 - .35 * back);      // low-pass openness, before the head shadow
    const wl = open * (1 - .72 * max(0, pan)), wr = open * (1 - .72 * max(0, -pan));
    if (this.fresh) { this.fresh = false; if (!this.loop) { this.gl = tl; this.gr = tr; } this.dl = wantL; this.dr = wantR; this.cl = wl; this.cr = wr; }
    let { gl, gr, dl, dr, cl, cr, fl, fr } = this;
    if (tl < 1e-4 && tr < 1e-4 && gl < 1e-4 && gr < 1e-4) { this.gl = tl; this.gr = tr; this.skip(n * this.rate); return; }
    const sl = (tl - gl) / n, sr = (tr - gr) / n, el = (wantL - dl) / n, er = (wantR - dr) / n, hl = (wl - cl) / n, hr = (wr - cr) / n, { at, rate, echo } = this;
    for (let i = 0; i < n; i++) {
      gl += sl; gr += sr; dl += el; dr += er; cl += hl; cr += hr;
      const p = at + i * rate, vl = this.sample(p - dl), vr = this.placed ? this.sample(p - dr) : vl;
      fl += (vl - fl) * min(1, max(.02, cl * cl)); fr += (vr - fr) * min(1, max(.02, cr * cr));
      const a = fl * gl, b = fr * gr; l[i] += a; r[i] += b; send[i] += (a + b) * .5 * echo;
    }
    Object.assign(this, { gl, gr, dl, dr, cl, cr, fl, fr }); this.skip(n * rate);
  }
}

export class Mixer {
  constructor() {
    Object.assign(this, { earX: 0, earZ: 0, earYaw: 0, master: 1, m: 0, space: .3, sp: .3, bank: {}, voices: new Map(), hpL: 0, hpR: 0, left: 0 });
    this.lines = LENS.map(n => new Float32Array(n)); this.pos = new Int32Array(8); this.damp = new Float32Array(8);
    this.l = new Float32Array(BLOCK); this.r = new Float32Array(BLOCK); this.send = new Float32Array(BLOCK);
  }
  /** Messages from Sound: bank, voice, state and reset. */
  handle(q) {
    if (q.t === 'bank') this.bank = q.bank;
    else if (q.t === 'reset') this.voices.clear();
    else if (q.t === 'voice') { const v = new Voice(this.bank[q.name], q.loop, q.placed, q.echo, q.near, q.reach); Object.assign(v, q.set); v.at = q.start ?? 0; if (this.voices.size < 48) this.voices.set(q.id, v); }
    else if (q.t === 'state') { Object.assign(this, q.set); for (const [id, s] of q.voices) { const v = this.voices.get(id); if (v) Object.assign(v, s); } }
  }
  #block() {
    const { l, r, send, lines, pos, damp } = this, n = BLOCK; l.fill(0); r.fill(0); send.fill(0);
    for (const [id, v] of this.voices) { v.mix(this, l, r, send, n); if (v.done) this.voices.delete(id); }
    const ds = (this.space - this.sp) / n, dm = (this.master - this.m) / n;
    // Echo: eight damped delay lines mixed by a Householder matrix, alternately heard left and right.
    for (let i = 0; i < n; i++) {
      this.sp += ds; this.m += dm; let sum = 0; const fb = .72 + .20 * this.sp, wet = .22 + .38 * this.sp;
      for (let k = 0; k < 8; k++) { damp[k] += (lines[k][pos[k]] - damp[k]) * .42; sum += damp[k]; }
      sum *= .25;
      for (let k = 0; k < 8; k++) { const w = (damp[k] - sum) * fb + send[i]; lines[k][pos[k]] = abs(w) < 1e-12 ? 0 : w; if (++pos[k] === LENS[k]) pos[k] = 0; }
      let a = l[i] + (damp[0] + damp[2] - damp[4] + damp[6]) * wet, b = r[i] + (damp[1] - damp[3] + damp[5] + damp[7]) * wet;
      this.hpL += (a - this.hpL) * .004; this.hpR += (b - this.hpR) * .004;
      l[i] = tanh((a - this.hpL) * this.m * 1.15); r[i] = tanh((b - this.hpR) * this.m * 1.15);
    }
    this.left = n;
  }
  /** Fills two channels of any length from blocks as long as the app's, so that gains glide at the same speed. */
  pull(outL, outR) {
    for (let i = 0; i < outL.length;) {
      if (!this.left) this.#block();
      const k = min(this.left, outL.length - i), from = BLOCK - this.left;
      outL.set(this.l.subarray(from, from + k), i); outR.set(this.r.subarray(from, from + k), i); this.left -= k; i += k;
    }
  }
}
