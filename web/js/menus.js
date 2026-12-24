/** Title, mazes, settings, pause, win and loading screens, worded and coloured like android/.../ui/Menus.kt. */
import { FULL_GAME_MAZES, LEVELS } from './core.js';
import { DETAIL } from './stage.js';
import { GREEN, time } from './hud.js';

export const STORE = 'https://play.google.com/store/apps/details?id=net.mypapit.yellowroom';
const MORE = FULL_GAME_MAZES - LEVELS.length;

/** Settings and progress, kept in this browser. */
export class Prefs {
  constructor(touch) { this.v = { unlocked: 1, last: 1, detail: touch ? 'MEDIUM' : 'HIGH', glow: true, rate: false, sound: true, look: 3, best: {} }; try { Object.assign(this.v, JSON.parse(localStorage.getItem('yellowroom-demo') ?? '{}')); } catch { /* private window */ } if (!DETAIL[this.v.detail]) this.v.detail = 'HIGH'; if (!(this.v.unlocked >= 1 && this.v.unlocked <= LEVELS.length)) this.v.unlocked = 1; if (!(this.v.last >= 1 && this.v.last <= this.v.unlocked)) this.v.last = 1; }
  set(k, x) { this.v[k] = x; try { localStorage.setItem('yellowroom-demo', JSON.stringify(this.v)); } catch { /* not saved */ } }
  /** Returns true for a new record. */
  finished(n, secs) { if (n < LEVELS.length && n >= this.v.unlocked) this.set('unlocked', n + 1); const b = this.v.best[n] ?? 0; if (b && secs >= b) return false; this.set('best', { ...this.v.best, [n]: secs }); return !!b; }
}

const el = (tag, cls, ...kids) => { const e = document.createElement(tag); if (cls) e.className = cls; e.append(...kids.filter(k => k !== null)); return e; };
const text = (cls, s) => el('p', cls, s), row = (...k) => el('div', 'row', ...k), col = (...k) => el('div', 'col', ...k);

export class Menus {
  /** act: play(maze), resume(), quit(), settings(), click(). */
  constructor(root, prefs, act) {
    Object.assign(this, { root, prefs, act, showing: '', back: null });
    addEventListener('keydown', e => { if (e.code === 'Escape' && this.back && !e.repeat) { e.preventDefault(); this.back(); return; } if (!this.showing || !/^Arrow/.test(e.code)) return; const l = [...root.querySelectorAll('button:not(:disabled),a[href]')], i = l.indexOf(document.activeElement); if (l.length) { e.preventDefault(); l[(i + (/Down|Right/.test(e.code) ? 1 : l.length - 1)) % l.length].focus(); } });
  }
  #button(s, f, solid = false, on = true, label) { const b = el('button', solid ? 'solid' : '', s); b.type = 'button'; b.disabled = !on; if (label) b.setAttribute('aria-label', label); b.onclick = () => { this.act.click(); f(); }; return b; }
  /** Google's own badge, unchanged, with the clear space it asks for. */
  #badge(line) { const img = el('img'); img.src = 'web/img/google-play-badge.svg'; img.alt = 'Get it on Google Play'; img.width = 239; img.height = 71; const a = el('a', 'badge', img); a.href = STORE; a.target = '_blank'; a.rel = 'noopener'; return el('div', 'store', a, text('prose', line)); }
  #panel(name, back, ...kids) { const keep = this.showing === name ? this.root.firstChild?.scrollTop ?? 0 : 0; this.showing = name; this.back = back; this.root.className = name; const box = el('div', 'panel', el('div', 'inner', ...kids)); this.root.replaceChildren(box); box.scrollTop = keep; if (!matchMedia('(pointer: coarse)').matches) root(this.root); }
  hide() { this.root.replaceChildren(); this.root.className = ''; this.showing = ''; this.back = null; }

  title() {
    const n = this.prefs.v.last, s = LEVELS[n - 1], h = el('h1'), img = el('img'); img.src = 'web/img/title.webp'; img.alt = 'The Yellowroom - Pocong'; h.append(img);
    const site = el('a', 'small', '© 2026 Mohammad Hafiz bin Ismail  mypapit.net'); site.href = 'https://mypapit.net'; site.target = '_blank'; site.rel = 'noopener';
    this.#panel('title', null, text('kicker', 'SECTOR 04 / MAINTENANCE WING'), h, text('prose', 'Read every mark, then find the green door. It is tied from head to foot, so it hops. Listen for the landing.'),
      row(this.#button(`PLAY MAZE ${n}: ${s.name.toUpperCase()}`, () => this.act.play(n), true)), row(this.#button('ALL MAZES', () => this.mazes()), this.#button('SETTINGS', () => this.settings(() => this.title()))),
      this.#badge(`This is a free demo with the first three mazes. The full game has ${FULL_GAME_MAZES === 10 ? 'ten' : FULL_GAME_MAZES}.`),
      el('p', 'small keys', 'WASD walks, the mouse looks, Shift sprints, E reads and opens. Halls are safe. Headphones advised.'), el('p', 'small thumbs', 'Left thumb walks, right thumb looks. The runner button or two flicks forward to sprint. Halls are safe. Headphones advised.'),
      text('small', 'Contains a frightening figure, sudden scares and flickering lights.'), site, text('tiny', 'Google Play and the Google Play logo are trademarks of Google LLC.'));
  }
  mazes() {
    const { unlocked, best } = this.prefs.v, tiles = LEVELS.map(l => { const on = l.number <= unlocked; return this.#button(on ? `${l.number}\n${l.name.toUpperCase()}\n${best[l.number] ? `BEST ${time(best[l.number])}` : `${l.size} x ${l.size}`}` : `${l.number}\n\nLOCKED`, () => this.act.play(l.number), on && l.number === unlocked, on, `Maze ${l.number}, ${l.name}${on ? '' : ', locked'}`); });
    this.#panel('mazes', () => this.title(), row(el('h2', '', 'MAZES'), text('small', 'Each exit unlocks the next.')), el('div', 'grid', ...tiles), this.#badge(`Mazes ${LEVELS.length + 1} to ${FULL_GAME_MAZES} are in the full game.`), row(this.#button('BACK', () => this.title())));
  }
  settings(done) {
    const v = this.prefs.v, set = (k, x) => { this.prefs.set(k, x); this.act.settings(); this.settings(done); }, line = (name, hint, ...b) => el('div', 'line', el('div', 'what', text('', name), text('small', hint)), row(...b)), toggle = k => this.#button(v[k] ? 'ON' : 'OFF', () => set(k, !v[k]), v[k]);
    this.#panel('settings', done, el('div', 'line', el('h2', 'what', 'SETTINGS'), this.#button('BACK', done, true)),
      line('DETAIL', DETAIL[v.detail].hint, ...Object.keys(DETAIL).map(d => this.#button(d, () => set('detail', d), d === v.detail))), line('GLOW AND LENS FLARE', 'Around lamps, tubes and screens', toggle('glow')), line('SHOW FRAME RATE', 'Use this to pick a detail level', toggle('rate')),
      line('LOOK SPEED', 'How far a swipe or the mouse turns you', ...[1, 2, 3, 4, 5].map(k => this.#button(String(k), () => set('look', k), k === v.look))), line('SOUND', 'Best with headphones', toggle('sound')), line('LICENCES', 'Copyright and open-source parts', this.#button('VIEW', () => this.licences(() => this.settings(done)))));
  }
  async licences(done) { const s = await fetch('web/licences.txt').then(r => r.ok ? r.text() : Promise.reject()).catch(() => 'web/licences.txt could not be read.'); this.#panel('licences', done, el('div', 'line', el('h2', 'what', 'LICENCES'), this.#button('BACK', done, true)), el('pre', '', s)); }
  pause(g) {
    const s = g.maze.spec, again = () => this.pause(g); this.#panel('pause', () => this.act.resume(), el('h2', '', 'PAUSED'), text('prose', 'The hum continues.'), text('small', `MAZE ${s.number}  ${s.name.toUpperCase()}   MARKS ${g.foundCount}/${g.found.length}   ${time(g.elapsed)}`),
      row(this.#button('RESUME', () => this.act.resume(), true)), row(this.#button('SETTINGS', () => this.settings(again)), this.#button('RESTART MAZE', () => this.act.play(s.number)), this.#button('LEAVE', () => this.act.quit())));
  }
  win(g, record) {
    const n = g.maze.spec.number, more = n < LEVELS.length, k = text('kicker', more ? 'EXIT REACHED' : 'LAST EXIT OF THE DEMO'); k.style.color = GREEN;
    this.#panel('win', () => this.act.quit(), k, el('h2', '', 'YOU GOT OUT'), text('prose', `TIME ${time(g.elapsed)}${record ? '  NEW BEST' : ''}\nCAUGHT ${g.caughtCount} TIME${g.caughtCount === 1 ? '' : 'S'}`), more ? null : this.#badge(`${MORE === 7 ? 'Seven' : MORE} more mazes wait in the full game, and it hops faster in each one.`),
      row(more ? this.#button(`NEXT: ${LEVELS[n].name.toUpperCase()}`, () => this.act.play(n + 1), true) : this.#button('PLAY AGAIN', () => this.act.play(n), true), this.#button('ALL MAZES', () => { this.act.quit(); this.mazes(); })));
  }
  loading(n) { this.#panel('loading', null, text('kicker', `MAZE ${n}`), el('h2', '', LEVELS[n - 1].name.toUpperCase()), text('small', 'The lights are warming up. The first time takes longest.'), el('progress')); this.bar = this.root.querySelector('progress'); this.bar.max = 1; }
  progress(k) { if (this.showing === 'loading') this.bar.value = Math.max(this.bar.value || 0, k); }
  failed(s) { this.#panel('failed', null, el('h2', '', 'THE LIGHTS WILL NOT START'), text('prose', s), row(this.#button('TRY AGAIN', () => location.reload(), true)), this.#badge('The full game runs on Android phones.')); }
}
/** Puts the keyboard on the main button. */
function root(r) { (r.querySelector('button.solid') ?? r.querySelector('button'))?.focus({ preventScroll: true }); }
