/** The Yellowroom - Pocong, web demo: ties the maze, picture, sound and menus together like android/.../MainActivity.kt. */
import { DIRS, Dressing, Game, LEVELS, Maze, newInput, steer } from './web/js/core.js';
import { Hud, GREEN, PAPER, RED } from './web/js/hud.js';
import { Menus, Prefs } from './web/js/menus.js';
import { Sound } from './web/js/sound.js';
import { Stage } from './web/js/stage.js';
import { markText } from './web/js/world.js';

const $ = id => document.getElementById(id), { sin, cos, min } = Math, coarse = matchMedia('(pointer: coarse)').matches;
const upright = matchMedia('(orientation: portrait) and (pointer: coarse)');
const input = newInput(), prefs = new Prefs(coarse), sound = new Sound();
let stage, state = 'LOADING', data = null, game = null, job = 0, last = 0, clock = 0, titleYaw = 0, rate = 60, auto = 0;

const hud = new Hud($('hud'), input, { live: () => state === 'PLAY', pause, sound: () => { prefs.set('sound', !prefs.v.sound); return sound.on = prefs.v.sound; } });
const menus = new Menus($('menu'), prefs, { play, resume, quit, settings, click: () => sound.wake().then(() => sound.post && sound.click()) });

function settings() { const v = prefs.v; stage?.quality(v.detail, v.glow); hud.lookSpeed = .4 + .2 * v.look; hud.showRate = v.rate; hud.soundOn = sound.on = v.sound; }

// ---- what happens in the maze
const events = {
  step: run => sound.step(run), doorOpened: d => sound.creak(d.x, d.z), exitOpened: () => sound.exit(), hopLanded: (x, z) => sound.hop(x, z),
  markFound(i, total) { sound.mark(); const n = game.found.length, t = markText(i, n); hud.say(total === n ? `ALL ${n} MARK${n === 1 ? '' : 'S'} FOUND.\nTHE GREEN DOOR UNLOCKS.` : `MARK ${total} / ${n} FOUND\n${t[1]} ${t[2]}`, total === n ? GREEN : PAPER, 5); },
  exitLocked() { sound.locked(); hud.say('LOCKED. EVERY MARK MUST BE READ FIRST.', RED); }, hauntStarted() { sound.haunt(); hud.say('SOMETHING IS HOPPING.', RED, 2.6); },
  caught() { sound.sting(); navigator.vibrate?.(60); }, respawned() { hud.say('IT FOUND YOU.\nBACK TO THE ENTRANCE. YOUR MARKS REMAIN.', RED, 4.5); },
  won() { const n = game.maze.spec.number, record = prefs.finished(n, game.elapsed); if (n < LEVELS.length) prefs.set('last', n + 1); sound.mark(); state = 'WON'; hud.set(null); document.exitPointerLock?.(); menus.win(game, record); },
};

// ---- mazes
async function load(n, start) {
  const id = ++job; state = 'LOADING'; game = null; hud.set(null); menus.loading(n);
  try {
    await new Promise(f => setTimeout(f, 30)); const maze = new Maze(LEVELS[n - 1]), dressing = new Dressing(maze); await stage.load(maze, dressing); if (id !== job) return; data = { maze, dressing }; fresh();
    stage.frame(0, game); await new Promise(f => setTimeout(f, 30)); if (start) begin(); else title();
  } catch (e) { console.error(e); if (id === job) menus.failed('Part of the game could not be loaded. Check the connection and try again.'); }
}
function fresh() { game = new Game(data.maze, data.dressing, events); stage.bind(game); }
function begin() {
  fresh(); stage.eye = null; state = 'PLAY'; const s = data.maze.spec; prefs.set('last', s.number); hud.set(game); menus.hide(); sound.enter(game); hud.capture(); if (coarse) wide();
  hud.say(`MAZE ${s.number}: ${s.name.toUpperCase()}\nREAD ${s.marks} MARK${s.marks === 1 ? '' : 'S'}, THEN THE GREEN DOOR`);
}
/** Phones: fill the screen and turn it sideways, where the browser allows it. */
async function wide() { try { if (!document.fullscreenElement) await document.documentElement.requestFullscreen?.({ navigationUI: 'hide' }); await screen.orientation?.lock?.('landscape'); } catch { /* turning the phone by hand works too */ } }
/** The maze entrance may have a wall behind the player; turning around shows the corridor instead. */
function title() { state = 'TITLE'; const m = game.maze, back = DIRS.find(d => Math.hypot(d.dx - sin(game.yaw), d.dz - cos(game.yaw)) < .1); if (back && m.isWall(m.spawnCx, m.spawnCz, back)) game.yaw = game.bodyYaw = game.yaw + Math.PI; titleYaw = game.yaw; hud.set(null); menus.title(); sound.menu(); }
function play(n) { if (data?.maze.spec.number === n && state !== 'LOADING') begin(); else load(n, true); }
function pause() { if (state !== 'PLAY') return; state = 'PAUSED'; hud.release(); document.exitPointerLock?.(); menus.pause(game); }
function resume() { if (state !== 'PAUSED') return; state = 'PLAY'; hud.release(); menus.hide(); hud.capture(); }
function quit() { fresh(); title(); }

/** Low, in front of the player, so that the fallen lamp lights the face; the player stands right of the text. */
function titleView(g) {
  const fx = -sin(titleYaw), fz = -cos(titleYaw), rx = -fz, rz = fx, s = sin(clock * .21) * .10, d = 1.6, narrow = innerWidth < innerHeight * 1.2 ? .15 : .62;
  stage.eye = [g.x + fx * d + rx * (.25 + s), .95 + sin(clock * .13) * .05, g.z + fz * d + rz * (.25 + s), g.x + rx * narrow, 1.28, g.z + rz * narrow, 1];
}

function frame(t) {
  requestAnimationFrame(frame); const real = last ? (t - last) / 1000 : .016, dt = min(real, .05); last = t; clock += dt;
  if (state === 'PLAY' && upright.matches) { hud.release(); return; }   // held upright: wait behind the "turn your phone" screen
  if (state === 'PLAY') { for (let k = 0; k < Math.max(1, auto) && state === 'PLAY'; k++) { if (auto) steer(game, input); game.update(dt, input); } if (state === 'PLAY') { sound.frame(dt, stage.hums); hud.rate = rate; hud.tick(dt); } }
  else if (state === 'TITLE') { game.idle(dt); titleView(game); }
  if (!stage?.ready || !game || state === 'LOADING' || (state === 'PAUSED' && !stage.dirty)) return;
  stage.frame(state === 'PAUSED' ? 0 : dt, game); if (real < .5) { rate += (1 / Math.max(real, .001) - rate) * .05; if (state === 'PLAY') stage.pace(real); }
}

function resized() { hud.resize(); stage?.resize(); }
addEventListener('resize', resized);
$('turn').onclick = wide;
document.addEventListener('visibilitychange', () => { sound.hidden(document.hidden); if (document.hidden) pause(); last = 0; });
for (const e of ['pointerup', 'keydown']) addEventListener(e, () => sound.wake());

(async () => {
  hud.set(null); menus.loading(prefs.v.last);
  try { stage = new Stage($('view')); } catch (e) { console.error(e); menus.failed('This browser cannot show WebGL 2 graphics. Try a newer browser, or turn on hardware acceleration.'); return; }
  stage.dirty = true; stage.onFlicker = (x, z) => { if (state === 'PLAY') sound.flicker(x, z); }; stage.manager.onProgress = (_, done, all) => menus.progress(done / Math.max(all, 24)); settings();
  sound.load('web/audio/sounds.bin').then(() => { if (navigator.userActivation?.hasBeenActive) sound.wake(); }).catch(e => console.error('No sound', e));
  try { await stage.start(); } catch (e) { console.error(e); menus.failed('Part of the game could not be loaded. Check the connection and try again.'); return; }
  requestAnimationFrame(frame); await load(prefs.v.last, false);
  // On your own computer only: a handle for tests.
  if (['localhost', '127.0.0.1'].includes(location.hostname)) window.yellowroom = { stage, sound, hud, input, prefs, play, get game() { return game; }, get state() { return state; }, set auto(n) { auto = n; } };
})();
