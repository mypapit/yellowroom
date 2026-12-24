/** Checks the rules and mazes without a browser, like the app's own tests: node web/tools/test.mjs */
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { CELL, Colliders, DIRS, Dressing, E, Game, LEVELS, Maze, Rng, S, dist, newInput, steer } from '../js/core.js';
import { Mixer } from '../js/mixer.js';
import { unpack } from '../js/sound.js';

const { sin, cos, atan2, hypot, abs } = Math, mazes = LEVELS.map(l => new Maze(l)), make = (m, ev = {}) => new Game(m, new Dressing(m), ev);
const near = (a, b, e, what) => assert.ok(abs(a - b) <= e, `${what}: ${a} is not ${b}`);
const tests = {
  'random numbers match the app'() { const r = new Rng(2080); for (const v of [0.323646099306643, 0.2234070017002523, 0.2670946726575494, 0.3981036434415728, 0.8674080669879913]) near(r.next(), v, 1e-12, 'draw'); },
  'mazes and furniture are the app\'s, piece for piece'() {
    // Compared with a dump from the app's own compiled classes on 24 December 2026. If the app's mazes change on purpose, update this.
    const f = v => { const s = Math.fround(v).toFixed(2); return s === '-0.00' ? '0.00' : s }, out = [];
    for (const m of mazes) { const d = new Dressing(m); for (const l of [m.doors, m.marks, m.walls.map(w => w.box), d.items, d.fixtures, d.drips, d.stencils]) for (const o of l) out.push(Object.values(o).map(v => typeof v === 'number' ? f(v) : typeof v === 'object' ? '' : v).join()); }
    assert.equal(createHash('sha256').update(out.join('\n')).digest('hex').slice(0, 16), '337f6db57da6337e');
  },
  'every cell can be reached and the exit leads somewhere'() { for (const m of mazes) { assert.ok(m.flood(m.spawnCx, m.spawnCz, (x, z, d) => m.canPass(x, z, d)).every(Boolean)); assert.equal(m.marks.length, m.spec.marks); assert.equal(m.washrooms.length, m.spec.washrooms); assert.ok(m.inGrid(m.exit.cx + m.exit.dir.dx, m.exit.cz + m.exit.dir.dz)); } },
  'walls are solid and doorways are open'() {
    for (const m of mazes) {
      const c = new Colliders(m); for (const d of m.doors) assert.equal(c.clear(d.x - d.dir.dx * 1.2, d.z - d.dir.dz * 1.2, d.x + d.dir.dx * 1.2, d.z + d.dir.dz * 1.2, .30), 1);
      for (let z = 0; z < m.size; z++) for (let x = 0; x < m.size; x++) for (const d of DIRS) assert.equal(c.clear(m.center(x), m.center(z), m.center(x) + d.dx * CELL, m.center(z) + d.dz * CELL) === 1, !m.isWall(x, z, d) || !!m.doorAt(x, z, d));
      for (const k of m.marks) { const nx = sin(k.angle), nz = cos(k.angle); assert.ok(c.clear(k.x, k.z, k.x - nx * .2, k.z - nz * .2) < 1); assert.equal(c.clear(k.x + nx * .02, k.z + nz * .02, k.x + nx, k.z + nz), 1); }
    }
  },
  'nothing solid blocks a corridor'() { for (const m of mazes) { const g = make(m); for (let z = 0; z < m.size; z++) for (let x = 0; x < m.size; x++) for (const d of [E, S]) if (m.canPass(x, z, d) && !m.hallAt(x, z) && !m.hallAt(x + d.dx, z + d.dz)) assert.equal(g.colliders.clear(m.center(x), m.center(z), m.center(x + d.dx), m.center(z + d.dz), .3), 1); } },
  'every maze can be played to the end'() { for (const m of mazes) { let won = 0; const g = make(m, { won: () => won++ }), i = newInput(); let t = 0; for (; !won && t < 1500; t += 1 / 30) { steer(g, i); g.update(1 / 30, i); } assert.equal(won, 1, `maze ${m.spec.number}`); console.log(`    maze ${m.spec.number}: out after ${g.elapsed.toFixed(0)} s, caught ${g.caughtCount}`); } },
  'the exit stays shut without marks'() { const m = mazes[0]; let locked = 0, won = 0; const g = make(m, { exitLocked: () => locked++, won: () => won++ }), e = m.exit; g.x = e.x - e.dir.dx * 1.2; g.z = e.z - e.dir.dz * 1.2; g.update(.03, { ...newInput(), use: true }); assert.equal(locked, 1); g.yaw = atan2(-e.dir.dx, -e.dir.dz); for (let k = 0; k < 200; k++) g.update(.03, { ...newInput(), y: 1 }); assert.equal(won, 0); assert.ok(m.hallAtPos(g.x, g.z)); },
  'it catches a player who stands still, who keeps the marks'() { for (const m of mazes) { let caught = 0, back = 0, lands = 0; const g = make(m, { caught: () => caught++, respawned: () => back++, hopLanded: () => lands++ }); g.found[0] = true; for (let t = 0; t < 400 && !back; t += 1 / 30) g.update(1 / 30, newInput()); assert.equal(caught, 1); assert.ok(lands > 3 && g.found[0]); assert.equal(g.x, m.spawnX); } },
  'it hops at its rated speed and never through walls'() { const m = mazes[2], g = make(m), c = new Colliders(m); g.place(m.center(0), m.center(0)); let d = 0, t = 0; for (; t < 8; t += 1 / 60) { const { x, z } = g.pocong; g.update(1 / 60, newInput()); d += hypot(g.pocong.x - x, g.pocong.z - z); assert.equal(c.clear(x, z, g.pocong.x, g.pocong.z), 1); } near(d / t, m.spec.hopSpeed, .2, 'speed'); },
  'the camera never leaves the corridor'() { for (const m of mazes) { const g = make(m), c = new Colliders(m), r = new Rng(5); for (let k = 0; k < 3000; k++) { g.update(1 / 30, { ...newInput(), y: 1, x: r.range(-1, 1), lookX: r.range(-.2, .25) }); if (g.mode === 'PLAY' && g.modeTime > .5) assert.ok(c.clear(g.x, g.z, g.cam[0], g.cam[2]) === 1 || dist(g.x, g.z, g.cam[0], g.cam[2]) < 1); } } },
  'sounds unpack, and come from the right side'() {
    const b = readFileSync(new URL('../audio/sounds.bin', import.meta.url)), bank = unpack(b.buffer.slice(b.byteOffset, b.byteOffset + b.length)); assert.equal(Object.keys(bank).length, 42);
    const ears = (x, z, wall = 0) => { const m = new Mixer(); m.handle({ t: 'bank', bank }); m.handle({ t: 'voice', id: 1, name: 'hop0', loop: false, placed: true, echo: 0, near: 3, reach: 34, set: { gain: 1, x, z, wall, rate: 1 } }); let l = 0, r = 0; const a = new Float32Array(128), c = new Float32Array(128); for (let k = 0; k < 250; k++) { m.pull(a, c); for (let i = 0; i < 128; i++) { l += a[i] ** 2; r += c[i] ** 2; } } return [l, r]; };
    const [l, r] = ears(4, 0), [l2, r2] = ears(-4, 0), far = ears(20, 0), wall = ears(4, 0, 1); assert.ok(r > l * 2 && l2 > r2 * 2); assert.ok(far[1] < r / 4 && wall[1] < r / 2);
  },
};
let bad = 0;
for (const [name, f] of Object.entries(tests)) try { f(); console.log(`ok   ${name}`); } catch (e) { bad++; console.log(`FAIL ${name}\n     ${e.message}`); }
process.exit(bad ? 1 : 0);
