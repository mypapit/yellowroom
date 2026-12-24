/** Everything the player hears, ported from android/.../audio/Sound.kt. */
import { dist, clamp } from './core.js';
import { Mixer, RATE } from './mixer.js';

const { random, min, sin, cos, floor } = Math, vary = () => .92 + random() * .16, any = n => floor(random() * n);

/** Reads the file written by web/tools/pack.mjs: 4-bit IMA ADPCM. */
export function unpack(buffer) {
  const view = new DataView(buffer), len = view.getUint32(0, true), { steps, list } = JSON.parse(new TextDecoder().decode(new Uint8Array(buffer, 4, len))), move = [-1, -1, -1, -1, 2, 4, 6, 8], bank = {};
  for (const [name, at, n, first, index] of list) {
    const src = new Uint8Array(buffer, 4 + len + at, (n + 1) >> 1), out = new Float32Array(n); let p = first, i = index;
    for (let k = 0; k < n; k++) {
      const c = k & 1 ? src[k >> 1] >> 4 : src[k >> 1] & 15, s = steps[i]; let d = s >> 3; if (c & 4) d += s; if (c & 2) d += s >> 1; if (c & 1) d += s >> 2;
      p = clamp(c & 8 ? p - d : p + d, -32768, 32767); i = clamp(i + move[c & 7], 0, 88); out[k] = p / 32768;
    }
    bank[name] = out;
  }
  return bank;
}

export class Sound {
  #on = true; #id = 0; #loops = new Map();
  constructor() { this.bank = null; this.post = null; this.game = null; this.#clear(); this.space = .3; this.ear = { earX: 0, earZ: 0, earYaw: 0 }; }
  set on(v) { this.#on = v; this.#state(); }
  async load(url) { const r = await fetch(url); if (!r.ok) throw new Error(url); this.bank = unpack(await r.arrayBuffer()); }

  /** Browsers only allow sound after a click or key press, so call this from one. */
  async wake() {
    if (this.ctx) { if (this.ctx.state !== 'running' && !document.hidden) this.ctx.resume().catch(() => {}); return; }
    if (!this.bank || !window.AudioContext) return;
    const ctx = this.ctx = new AudioContext({ sampleRate: RATE, latencyHint: 'interactive' }); let post;
    try {
      await ctx.audioWorklet.addModule(new URL('./worklet.js', import.meta.url)); const node = new AudioWorkletNode(ctx, 'yellowroom', { numberOfInputs: 0, outputChannelCount: [2] });
      node.connect(ctx.destination); post = q => node.port.postMessage(q); this.node = node;
    } catch {                                              // plain http pages have no AudioWorklet
      const mixer = new Mixer(), node = this.node = ctx.createScriptProcessor(1024, 0, 2); node.onaudioprocess = e => mixer.pull(e.outputBuffer.getChannelData(0), e.outputBuffer.getChannelData(1));
      node.connect(ctx.destination); post = q => mixer.handle(q);
    }
    post({ t: 'bank', bank: this.bank }); this.post = post; ctx.resume().catch(() => {});
    if (this.game) this.enter(this.game); else if (this.wantMenu) this.menu(); this.#state();
  }
  hidden(h) { if (this.ctx) (h ? this.ctx.suspend() : this.ctx.resume()).catch(() => {}); }

  #voice(name, loop, placed, echo, near, reach, set, start) { const id = ++this.#id; this.post?.({ t: 'voice', id, name, loop, placed, echo, near, reach, set, start }); return id; }
  #loop(name, placed, echo = .15, near = 1.2, reach = 16, start = 0) { const v = { x: 0, z: 0, gain: 0, rate: 1, wall: 0 }; this.#loops.set(this.#voice(name, true, placed, echo, near, reach, {}, start), v); return v; }
  #state() { this.post?.({ t: 'state', set: { ...this.ear, space: this.space, master: this.#on ? 1 : 0 }, voices: [...this.#loops].map(([id, v]) => [id, { ...v }]) }); }
  #clear() { this.post?.({ t: 'reset' }); this.#loops.clear(); this.game = null; this.menuOn = false; this.hums = []; this.sicks = []; this.crts = []; }

  /** Quiet hum behind the menus. */
  menu() { this.wantMenu = true; if (!this.post) { this.game = null; return; } if (this.menuOn) return; this.#clear(); this.menuOn = true; this.#loop('drone', false).gain = .32; this.#loop('hum', false).gain = .02; this.space = .8; this.#state(); }
  enter(g) {
    this.#clear(); this.wantMenu = false; this.game = g; this.clock = 0; this.omen = 7; this.beat = 0; this.dread = 0; this.lastTick = 0; this.dripAt = g.dressing.drips.map(() => random() * 3); if (!this.post) return;
    this.hums = [0, 1, 2].map(i => this.#loop('hum', true, .10, 1.6, 13, i * 61000)); this.sicks = [0, 1, 2].map(i => this.#loop('sick', true, .2, 1.8, 15, i * 70000)); this.crts = [0, 1].map(i => this.#loop('crt', true, .1, .9, 8, i * 50000));
    this.drone = this.#loop('drone', false, 0); this.vent = this.#loop('vent', false, .1); this.strings = this.#loop('strings', false, .3); this.breath = this.#loop('breath', true, .2, 1, 9);
  }
  #wall(x, z) { const g = this.game; return g && g.colliders.clear(g.x, g.z, x, z) < .97 ? 1 : 0; }
  #flat(name, gain, rate = 1, echo = .25) { this.#voice(name, false, false, echo, 1.5, 30, { gain, rate }); }
  #at(name, x, z, gain, rate = 1, echo = .35, near = 1.5, reach = 26, wall = this.#wall(x, z)) { this.#voice(name, false, true, echo, near, reach, { gain, x, z, wall, rate }); }

  frame(dt, lights) {
    const g = this.game; if (!g || !this.post) return; this.clock += dt; this.ear = { earX: g.x, earZ: g.z, earYaw: g.yaw };
    const wet = g.maze.washrooms.some(w => dist(w.px, w.pz, g.x, g.z) < 3); this.space = wet ? 1 : g.maze.hallAtPos(g.x, g.z) ? .85 : .3;
    lights.forEach((l, i) => {
      const h = this.hums[i], s = this.sicks[i]; h.x = s.x = l.x; h.z = s.z = l.z; h.wall = s.wall = l.on ? this.#wall(l.x, l.z) : 1;
      h.gain = l.on && !l.sick ? .12 * l.level : 0; s.gain = l.on && l.sick ? .08 + .17 * l.level : 0; h.rate = 1 - (1 - clamp(l.level, 0, 1)) * .02;
    });
    const cs = [...g.dressing.screens].sort((a, b) => dist(a.x, a.z, g.x, g.z) - dist(b.x, b.z, g.x, g.z));
    this.crts.forEach((v, i) => { const c = cs[i]; if (!c) v.gain = 0; else { v.x = c.x; v.z = c.z; v.wall = this.#wall(c.x, c.z); v.gain = .34; } });
    g.dressing.drips.forEach((d, i) => { if ((this.dripAt[i] -= dt) <= 0) { this.dripAt[i] = d.period * (.75 + random() * .7); if (dist(d.x, d.z, g.x, g.z) < 20) this.#at(`drip${any(5)}`, d.x, d.z, .75, vary(), .5, 2.6, 20); } });
    const q = g.pocong, hunted = q.active && g.mode === 'PLAY', near = hunted ? clamp((17 - g.threat) / 15, 0, 1) : 0;
    this.dread += (near - this.dread) * min(1, dt * (near > this.dread ? 1.6 : .35));
    const { dread } = this, late = (g.maze.spec.number - 1) / 9, swell = min(1, this.clock / 6);
    this.drone.gain = (.26 + .12 * late + .28 * dread) * swell; this.drone.rate = 1 - .06 * dread; this.vent.gain = .13 * swell; this.strings.gain = .30 * dread * dread;
    const b = this.breath; b.x = q.x; b.z = q.z; b.wall = q.active ? this.#wall(q.x, q.z) : 1; b.gain = hunted ? .55 : 0;
    if (dread > .12 && (this.beat -= dt) <= 0) { this.beat = 1.15 - .65 * dread; this.#flat('heart', .25 + .6 * dread, 1, 0); }
    this.omen -= dt;
    if (this.omen <= 0 && g.mode === 'PLAY') {
      this.omen = 11 + random() * (22 - 8 * late); const a = random() * 6.283, d = 9 + random() * 9, x = g.x + sin(a) * d, z = g.z + cos(a) * d, k = any(3), roll = any(10);
      if (roll < 4) this.#at(`bang${k}`, x, z, 1, vary(), .5, 6, 40); else if (roll < 7) this.#at(`groan${k}`, x, z, .9, vary(), .5, 6, 40); else if (roll === 7) this.#at('creak', x, z, .6, .8, .5, 4, 40);
      else this.#at(`whisper${k}`, g.x + sin(a) * 1.1, g.z + cos(a) * 1.1, .34, vary(), .3, 1.5, 30, 0);
    }
    this.#state();
  }
  /** A tube striking or failing. */
  flicker(x, z) { if (this.game && this.clock - this.lastTick > .06) { this.lastTick = this.clock; this.#at(`tick${any(2)}`, x, z, .30, vary(), .3, 1.5, 14); } }
  step(run) { const g = this.game; if (!g) return; const wet = g.maze.washrooms.some(w => dist(w.px, w.pz, g.x, g.z) < 2), v = (run ? .55 : .30) * vary(); if (wet) this.#flat(`tile${any(3)}`, v, vary(), .4); else this.#flat(`step${any(4)}`, v, vary(), .2); }
  hop(x, z) { this.#at(`hop${any(3)}`, x, z, 1.25, vary(), .5, 3.2, 34); this.#at(`cloth${any(2)}`, x, z, .5, vary(), .2, 1.5, 14); }
  mark() { this.#flat('mark', .7); } locked() { this.#flat('locked', .7); } exit() { this.#flat('exit', .8); } click() { this.#flat('click', .4, 1, 0); }
  creak(x, z) { this.#at('creak', x, z, .55, vary()); } sting() { this.#flat('sting', 1); } haunt() { this.#flat(`groan${any(3)}`, .45, .8); this.#flat('bang0', .6, .8); }
}
