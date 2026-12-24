/** Heads-up display and controls, ported from android/.../ui/Hud.kt, plus keyboard and mouse. */
import { clamp } from './core.js';
import { MONO } from './world.js';

export const PAPER = '#D8C48A', INK = '#1C170E', PANEL = '#18150DE0', GREEN = '#63D47A', RED = '#B53C2E';
export const time = s => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(Math.floor(s % 60)).padStart(2, '0')}`;
const { min, max, hypot, sin, round } = Math, paper = a => `rgba(216,196,138,${a / 255})`, P = d => new Path2D(d);
const disc = (x, y, r) => `M${x - r} ${y}A${r} ${r} 0 1 0 ${x + r} ${y}A${r} ${r} 0 1 0 ${x - r} ${y}Z`, bar = (x0, y0, x1, y1, r) => { const p = new Path2D(); p.roundRect(x0, y0, x1 - x0, y1 - y0, r); return p; };
/** Icons on a 24 by 24 grid: [path, line width] or [path] to fill. */
const speaker = [P('M3 9L6.5 9L11.5 4.8L11.5 19.2L6.5 15L3 15Z')];
const ICONS = {
  RUN: [[P(disc(16.4, 4.2, 2.2))], [P('M14.2 8L11.2 13.6'), 3.4], [P('M13.6 8.2L9.6 7.6L7.4 10.6M14.2 8.4L16.2 11.4L19.4 11M11.4 13.4L15 16L13.6 21M11 13.6L9 17.6L4.4 17.8'), 2.1]],
  HAND: [[P('M9 11L18.6 11L18.6 16Q18.6 21.6 13.6 21.6Q10.4 21.6 8.8 19L5 13.8Q5.4 11.6 7.4 12.8L9 14.4Z')], [bar(9, 2.4, 11.6, 15, 1.3)], [bar(12.1, 8.4, 14, 15, .95)], [bar(14.4, 8.9, 16.3, 15, .95)], [bar(16.7, 9.6, 18.6, 15, .95)]],
  EYE: [[P('M1.8 12Q12 1.6 22.2 12Q12 22.4 1.8 12Z'), 1.9], [P(disc(12, 12, 3.3))]],
  DOOR: [[P('M6.6 20L6.6 3L18.4 3L18.4 20L21.4 20M2.6 20L6.6 20'), 1.7], [P('M6.6 3.2L14.6 5.6L14.6 22.4L6.6 20Z' + disc(12.6, 13.6, 1.15))]],
  LOCK: [[P('M6.4 10.4L17.6 10.4Q19.2 10.4 19.2 12L19.2 19.8Q19.2 21.4 17.6 21.4L6.4 21.4Q4.8 21.4 4.8 19.8L4.8 12Q4.8 10.4 6.4 10.4Z' + disc(12, 14.8, 1.6) + 'M11.2 16.2L12.8 16.2L12.8 18.6L11.2 18.6Z')], [P('M7.8 10.4L7.8 7.4A4.2 4.2 0 0 1 16.2 7.4L16.2 10.4'), 2.2]],
  SOUND: [speaker, [P('M15.65 8.85A3.5 4 0 0 1 15.65 15.15M18.5 6A6.5 7.6 0 0 1 18.5 18'), 1.9]], MUTED: [speaker, [P('M15 9L21 15M21 9L15 15'), 1.9]],
  PAUSE: [[bar(6.4, 4.6, 10.4, 19.4, 1)], [bar(13.6, 4.6, 17.6, 19.4, 1)]],
};

export class Hud {
  /** act: pause(), sound() returning whether it is on, live() telling whether a maze is being played. */
  constructor(canvas, input, act) {
    Object.assign(this, { canvas, input, act, c: canvas.getContext('2d'), game: null, lookSpeed: 1, rate: 0, showRate: false, soundOn: true, toast: '', toastLeft: 0, toastColor: PAPER, dark: 0, flash: 0, touch: matchMedia('(pointer: coarse)').matches, keys: new Set(), shown: 'HAND', pop: 0, locked: false });
    this.run = { id: -1 }; this.use = { id: -1 }; this.mute = { id: -1 }; this.pause = { id: -1 }; this.buttons = [this.run, this.use, this.mute, this.pause]; this.live = document.getElementById('live'); this.release(); this.resize(); this.#listen();
  }
  set(game) { this.game = game; this.release(); this.toast = ''; this.dark = 1; this.canvas.style.display = game ? 'block' : 'none'; }
  say(s, color = PAPER, secs = 3.4) { this.toast = s; this.toastColor = color; this.toastLeft = secs; this.live.textContent = s.replaceAll('\n', ' '); }
  release() { this.stick = null; this.looker = null; this.buttons.forEach(b => { b.id = -1; }); this.runOn = this.sprint = false; this.keys.clear(); this.lastTap = this.pushed = 0; Object.assign(this.input, { x: 0, y: 0, run: false, use: false, lookX: 0, lookY: 0 }); }
  resize() {
    const w = this.w = innerWidth, h = this.h = innerHeight, d = min(devicePixelRatio || 1, 2), u = this.u = clamp(h > w ? w / 440 : min(w / 900, h / 412), .75, 1.7), css = getComputedStyle(document.documentElement), inset = n => parseFloat(css.getPropertyValue(n)) || 0; this.canvas.width = w * d; this.canvas.height = h * d; this.d = d; document.documentElement.style.setProperty('--u0', `${u}px`);
    this.l = inset('--sl'); this.t = inset('--st'); const x = w - inset('--sr') - 22 * u, y = h - inset('--sb') - 20 * u; this.b = inset('--sb'); this.reach = 58 * u;
    Object.assign(this.use, { r: 40 * u, x: x - 40 * u, y: y - 40 * u }); Object.assign(this.run, { r: 32 * u, x: this.use.x - 88 * u, y: y - 32 * u }); Object.assign(this.pause, { r: 21 * u, x: x - 21 * u, y: this.t + 35 * u }); Object.assign(this.mute, { r: 21 * u, x: x - 77 * u, y: this.t + 35 * u });
  }

  #listen() {
    const { canvas, input } = this, on = (t, e, f) => t.addEventListener(e, f), hit = (x, y, l) => l.find(b => hypot(x - b.x, y - b.y) < b.r + 9 * this.u);
    on(canvas, 'contextmenu', e => e.preventDefault());
    on(canvas, 'pointerdown', e => {
      if (!this.act.live()) return; e.preventDefault(); const { clientX: x, clientY: y, pointerId: id } = e; this.touch = e.pointerType !== 'mouse';
      if (!this.touch) {
        const b = !this.locked && hit(x, y, [this.mute, this.pause]); if (b === this.mute) { this.soundOn = this.act.sound(); return; } if (b === this.pause) { this.act.pause(); return; }
        if (this.locked) { if (e.button === 0) input.use = true; } else { this.capture(); this.#hold(id); this.looker = { id, x, y }; } return;
      }
      this.#hold(id); const b = hit(x, y, this.buttons);
      if (b) { b.id = id; if (b === this.run) this.runOn = !this.runOn; else if (b === this.use) input.use = true; else if (b === this.mute) this.soundOn = this.act.sound(); else this.act.pause(); }
      else if (x < this.w * .45 && !this.stick) { this.stick = { id, sx: x, sy: y, kx: x, ky: y }; this.pushed = e.timeStamp; } else if (!this.looker) this.looker = { id, x, y }; this.#steer();
    });
    on(canvas, 'pointermove', e => {
      const { clientX: x, clientY: y, pointerId: id } = e, s = this.stick, k = this.looker;
      if (this.locked) return;
      if (s?.id === id) { s.kx = x; s.ky = y; const d = hypot(x - s.sx, y - s.sy); if (d > this.reach) { s.sx = x - (x - s.sx) / d * this.reach; s.sy = y - (y - s.sy) / d * this.reach; } this.#steer(); }
      if (k?.id === id) { input.lookX += (x - k.x) / this.u * .0062 * this.lookSpeed; input.lookY += (y - k.y) / this.u * .0048 * this.lookSpeed; k.x = x; k.y = y; }
    });
    const up = e => { const id = e.pointerId, s = this.stick; if (s?.id === id) { this.stick = null; this.sprint = false; if (e.timeStamp - this.pushed < 220 && s.sy - s.ky > 14 * this.u) this.lastTap = e.timeStamp; } if (this.looker?.id === id) this.looker = null; this.buttons.forEach(b => { if (b.id === id) b.id = -1; }); this.#steer(); };
    on(canvas, 'pointerup', up); on(canvas, 'pointercancel', up);
    on(document, 'mousemove', e => { if (this.locked && this.act.live() && hypot(e.movementX, e.movementY) < 400) { input.lookX += e.movementX * .0023 * this.lookSpeed; input.lookY += e.movementY * .0020 * this.lookSpeed; } });
    on(document, 'pointerlockchange', () => { const was = this.locked; this.locked = document.pointerLockElement === canvas; if (this.locked) this.looker = null; else if (was && this.act.live()) this.act.pause(); });
    on(window, 'keydown', e => {
      if (!this.act.live() || e.ctrlKey || e.altKey || e.metaKey) return; const k = e.code; if (/^(Arrow|Space|Enter)/.test(k)) e.preventDefault(); this.touch = false; this.keys.add(k); if (e.repeat) return;
      if (k === 'KeyE' || k === 'Space' || k === 'Enter') input.use = true; else if (k === 'KeyM') this.soundOn = this.act.sound(); else if (k === 'KeyP' || k === 'Escape') { e.stopImmediatePropagation(); this.act.pause(); return; } this.#steer();
    });
    on(window, 'keyup', e => { this.keys.delete(e.code); this.#steer(); }); on(window, 'blur', () => this.release());
  }
  #hold(id) { try { this.canvas.setPointerCapture(id); } catch { /* already gone */ } }
  /** Takes the mouse for looking around. Browsers may refuse, for example right after Esc; dragging then works instead. */
  capture() { if (this.touch || this.locked || !this.canvas.requestPointerLock) return; try { this.canvas.requestPointerLock()?.catch?.(() => {}); } catch { /* dragging works */ } }

  #steer() {
    const { input, stick: s, keys: k } = this, held = (...n) => n.some(c => k.has(c)) ? 1 : 0; let x = held('KeyD') - held('KeyA'), y = held('KeyW', 'ArrowUp') - held('KeyS', 'ArrowDown');
    if (s) {
      const dx = (s.kx - s.sx) / this.reach, dy = (s.sy - s.ky) / this.reach, d = hypot(dx, dy), dead = .12, m = d < dead ? 0 : min(1, (d - dead) / (1 - dead)) / d; x = dx * m; y = dy * m;
      if (dy > .4 && this.pushed - this.lastTap < 350 && this.lastTap > 0) this.sprint = true;                // flick forward twice to sprint
    } else { const d = max(1, hypot(x, y)); x /= d; y /= d; }
    input.x = x; input.y = y; input.run = this.runOn || this.sprint || !!held('ShiftLeft', 'ShiftRight');
  }

  tick(dt) {
    const g = this.game; if (!g) return; const caught = g.mode === 'CAUGHT'; this.input.lookX += ((this.keys.has('ArrowRight') ? 1 : 0) - (this.keys.has('ArrowLeft') ? 1 : 0)) * dt * 2.1; this.toastLeft -= dt; this.pop = max(0, this.pop - dt * 4);
    this.dark = caught ? clamp((g.modeTime - 1.45) / .4, 0, 1) : max(0, this.dark - dt * .8); this.flash = caught ? max(0, .55 - g.modeTime * 3) : 0; if (g.stamina <= .02) { this.runOn = this.sprint = false; this.#steer(); } this.draw();
  }
  /** What the use button would do right now: [label, icon, ready]. */
  #act(g) {
    const left = g.found.length - g.foundCount; if (g.mode === 'PLAY') { if (g.nearestMark() >= 0) return ['READ THE MARK', 'EYE', true]; if (g.atExit()) return g.exitUnlocked ? ['OPEN THE GREEN DOOR', 'DOOR', true] : [`LOCKED: ${left} MARK${left === 1 ? '' : 'S'} MISSING`, 'LOCK', false]; }
    return [null, 'HAND', false];
  }
  #icon(name, x, y, size, color) { const c = this.c; c.save(); c.translate(x - size / 2, y - size / 2); c.scale(size / 24, size / 24); c.fillStyle = c.strokeStyle = color; c.lineCap = c.lineJoin = 'round'; for (const [p, w] of ICONS[name]) if (w) { c.lineWidth = w; c.stroke(p); } else c.fill(p, 'evenodd'); c.restore(); }
  #circle(x, y, r, fill, stroke) { const c = this.c; c.beginPath(); c.arc(x, y, r, 0, 7); if (fill) { c.fillStyle = fill; c.fill(); } if (stroke) { c.strokeStyle = stroke; c.lineWidth = 1.5 * this.u; c.stroke(); } }
  #button(b, icon, on, hot = false, idle = false, grow = 1) { const down = on || b.id >= 0; this.#circle(b.x, b.y, b.r, hot ? paper(224) : down ? paper(160) : 'rgba(24,21,13,.44)', paper(idle ? 96 : 160)); this.#icon(icon, b.x, b.y, b.r * 1.08 * grow, hot || down ? INK : idle ? '#7E7352' : PAPER); }
  #rect(color, x, y, w, h) { this.c.fillStyle = color; this.c.fillRect(x, y, w, h); }
  #font(size) { this.c.font = `bold ${size * this.u}px ${MONO}`; }
  #chip(s, x, right, y = this.t + 14 * this.u) { const { c, u } = this; this.#font(13); c.textAlign = 'left'; const w = c.measureText(s).width + 22 * u, l = right ? x - w : x; this.#rect(PANEL, l, y, w, 30 * u); this.#rect(PAPER, l, y, 2.5 * u, 30 * u); c.fillText(s, l + 12 * u, y + 20 * u); return w; }

  draw() {
    const { c, w, h, u, game: g } = this; c.setTransform(this.d, 0, 0, this.d, 0, 0); c.clearRect(0, 0, w, h); if (!g) return; const play = g.mode === 'PLAY', near = g.pocong.active && play ? clamp((12 - g.threat) / 11, 0, 1) : 0;
    if (near > 0) { const q = c.createRadialGradient(w / 2, h / 2, 0, w / 2, h / 2, w * .60); q.addColorStop(.52, 'rgba(106,18,10,0)'); q.addColorStop(1, 'rgb(106,18,10)'); c.globalAlpha = near * 190 / 255 * (.75 + .25 * sin(g.elapsed * (3 + 5 * near))); this.#rect(q, 0, 0, w, h); c.globalAlpha = 1; }
    if (play) {
      const left = this.l + 18 * u, a = this.#chip(`MARKS ${g.foundCount}/${g.found.length}`, left); this.#chip(time(g.elapsed), left + a + 8 * u); const hall = g.maze.hallAtPos(g.x, g.z); if (hall) this.#chip(hall.name, left, false, this.t + 50 * u);
      if (this.showRate) this.#chip(`${round(this.rate)} FPS`, this.mute.x - 34 * u, true);
      if (g.stamina < .995) { const bw = 150 * u, y = h - this.b - 16 * u; this.#rect('rgba(0,0,0,.56)', w / 2 - bw / 2, y, bw, 5 * u); this.#rect(g.stamina < .25 ? RED : PAPER, w / 2 - bw / 2, y, bw * g.stamina, 5 * u); }
      const [label, icon, ready] = this.#act(g); if (icon !== this.shown) { this.shown = icon; this.pop = 1; }
      if (label) { this.#font(15); const s = !this.touch && ready ? `E  ${label}` : label, hand = 24 * u, pw = c.measureText(s).width + 30 * u + hand, y = h * .72; this.#rect(PANEL, w / 2 - pw / 2, y - 20 * u, pw, 32 * u); c.fillStyle = PAPER; c.textAlign = 'center'; c.fillText(s, w / 2 + hand / 2, y + 1.5 * u); this.#icon(icon, w / 2 - pw / 2 + 24 * u, y - 4 * u, 19 * u, PAPER); }
      if (this.touch) {
        const s = this.stick; if (s) { this.#circle(s.sx, s.sy, this.reach, 'rgba(24,21,13,.19)', paper(144)); const d = max(1, hypot(s.kx - s.sx, s.ky - s.sy) / this.reach); this.#circle(s.sx + (s.kx - s.sx) / d, s.sy + (s.ky - s.sy) / d, 24 * u, paper(176)); }
        else { const x = this.l + 104 * u, y = h - this.b - 96 * u; this.#circle(x, y, this.reach * .8, null, paper(72)); this.#circle(x, y, 20 * u, null, paper(72)); }
        this.#button(this.run, 'RUN', this.runOn || this.sprint); this.#button(this.use, icon, false, ready, !label, 1 + .35 * this.pop * this.pop);
      }
      this.#button(this.mute, this.soundOn ? 'SOUND' : 'MUTED', !this.soundOn); this.#button(this.pause, 'PAUSE', false);
    }
    if (this.toastLeft > 0 && this.toast && g.mode !== 'CAUGHT') {
      this.#font(15); c.textAlign = 'center'; const ls = this.toast.split('\n'), tw = max(...ls.map(s => c.measureText(s).width)) + 40 * u, y = h * .20, lh = 21 * u; c.globalAlpha = min(1, this.toastLeft / .5); this.#rect(PANEL, w / 2 - tw / 2, y - 26 * u, tw, 16 * u + lh * ls.length); this.#rect(this.toastColor, w / 2 - tw / 2, y - 26 * u, tw, 2 * u); ls.forEach((s, i) => c.fillText(s, w / 2, y + i * lh)); c.globalAlpha = 1;
    }
    if (this.flash > 0) this.#rect(`rgba(230,220,190,${this.flash})`, 0, 0, w, h); if (this.dark > 0) this.#rect(`rgba(0,0,0,${this.dark})`, 0, 0, w, h);
  }
}
