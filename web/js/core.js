/**
 * Rules of the game, ported from android/app/src/main/java/net/mypapit/yellowroom/core.
 * Keep the order of every random draw: the mazes must come out the same as in the app.
 * No browser types, so web/tools/test.mjs can play it in Node.
 */

/** mulberry32 */
export class Rng {
  constructor(seed) { this.a = seed | 0; }
  next() {
    this.a = (this.a + 0x6D2B79F5) | 0;
    const a = this.a; let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  }
  int(from, to) { return from + Math.floor(this.next() * (to - from + 1)); }
  range(a, b) { return a + (b - a) * this.next(); }
  pick(l) { return l[Math.floor(this.next() * l.length)]; }
  shuffle(l) { for (let i = l.length - 1; i >= 1; i--) { const j = Math.floor(this.next() * (i + 1)); [l[i], l[j]] = [l[j], l[i]]; } }
}

const level = (number, name, seed, size, marks, braid, straight, lit, dead, hopSpeed, firstHaunt, hauntGap, tint, hallNames, washrooms = 0, spawnX = size >> 1, spawnZ = size >> 1) =>
  ({ number, name, seed, size, marks, braid, straight, lit, dead, hopSpeed, firstHaunt, hauntGap, tint, hallNames, washrooms, spawnX, spawnZ });

/** The demo has the first three of the app's ten mazes. */
export const FULL_GAME_MAZES = 10;
export const LEVELS = [
  level(1, 'Induction', 12, 7, 1, .10, .30, .95, .00, 1.10, 70, 60, 0xFFFFFF, ['RECEPTION'], 0, 0, 6),
  level(2, 'Probation', 77, 11, 2, .15, .30, .85, .06, 1.25, 45, 48, 0xFAF6E6, ['INTERVIEWS', 'PERSONNEL'], 1, 5, 10),
  level(3, 'Maintenance Wing', 2080, 25, 3, .20, .00, .72, .06, 1.45, 38, 42, 0xFFFFFF, ['ACCOUNTS', 'RECEPTION', 'ARCHIVES'], 2),
];

export const CELL = 4, H_CORRIDOR = 3.05, H_HALL = 4.55, WALL_T = .18, DOOR_GAP = 1.24, DOOR_H = 2.44;
const { PI, abs, max, min, hypot, floor, sin, cos, atan2, sqrt } = Math;
export const clamp = (v, a, b) => max(a, min(b, v));
export const dist = (ax, az, bx, bz) => hypot(ax - bx, az - bz);

const dir = (i, name, dx, dz) => ({ i, name, dx, dz, alongX: dx === 0 });
export const N = dir(0, 'N', 0, -1), E = dir(1, 'E', 1, 0), S = dir(2, 'S', 0, 1), W = dir(3, 'W', -1, 0);
export const DIRS = [N, E, S, W];
export const opposite = d => DIRS[(d.i + 2) % 4];
/** Y rotation for something on wall d of a cell, facing into that cell. */
export const faceAngle = d => [0, -PI / 2, PI, PI / 2][d.i];

const makeHall = (id, x0, z0, name) => {
  const x1 = x0 + 3, z1 = z0 + 3;
  return { id, x0, z0, x1, z1, name, cx: (x0 + x1) * CELL / 2, cz: (z0 + z1) * CELL / 2, has: (x, z) => x >= x0 && x < x1 && z >= z0 && z < z1 };
};
/** A doorway on the edge of hall cell (cx, cz) facing d. */
const doorway = (hall, cx, cz, d, exit) => ({ hall, cx, cz, dir: d, exit, x: (cx + .5 + d.dx * .5) * CELL, z: (cz + .5 + d.dz * .5) * CELL, angle: d.alongX ? 0 : PI / 2 });
const box = (minX, maxX, minZ, maxZ) => ({ minX, maxX, minZ, maxZ });
/** Wall run in one cell edge, between a and b metres along it. */
const wallPiece = (x, z, d, a, b, y0, y1, hall) => {
  const fixed = (d.alongX ? z + (d === S ? 1 : 0) : x + (d === E ? 1 : 0)) * CELL, start = (d.alongX ? x : z) * CELL, t = WALL_T / 2;
  return { x, z, dir: d, a, b, y0, y1, hall, box: d.alongX ? box(start + a, start + b, fixed - t, fixed + t) : box(fixed - t, fixed + t, start + a, start + b) };
};

export class Maze {
  constructor(spec) {
    this.spec = spec; this.size = spec.size; this.open = new Uint8Array(this.size * this.size * 4); this.rng = new Rng(spec.seed);
    this.halls = []; this.doors = []; this.marks = []; this.walls = []; this.washrooms = [];
    this.spawnCx = spec.spawnX; this.spawnCz = spec.spawnZ; this.spawnX = this.center(spec.spawnX); this.spawnZ = this.center(spec.spawnZ);
    this.#placeHalls(); this.#carve(); this.#sealHalls(); this.#reconnect(); this.exit = this.#cutDoors(); this.#placeMarks(); this.#placeWashrooms(); this.#emitWalls();
  }
  inGrid(x, z) { return x >= 0 && z >= 0 && x < this.size && z < this.size; }
  hallAt(x, z) { return this.halls.find(h => h.has(x, z)) ?? null; }
  hallAtPos(x, z) { return this.hallAt(this.cell(x), this.cell(z)); }
  cell(v) { return clamp(floor(v / CELL), 0, this.size - 1); }
  center(c) { return (c + .5) * CELL; }
  isWall(x, z, d) { return !this.open[(z * this.size + x) * 4 + d.i]; }
  doorAt(x, z, d) { return this.doors.find(q => (q.cx === x && q.cz === z && q.dir === d) || (q.cx + q.dir.dx === x && q.cz + q.dir.dz === z && opposite(q.dir) === d)) ?? null; }
  washroomAt(x, z) { return this.washrooms.find(w => w.x === x && w.z === z) ?? null; }
  /** Passable for walking: an opening, or a doorway other than the exit. */
  canPass(x, z, d) {
    if (!this.inGrid(x + d.dx, z + d.dz)) return false;
    if (!this.isWall(x, z, d)) return true;
    const q = this.doorAt(x, z, d); return !!q && !q.exit;
  }
  #set(x, z, d, on) {
    this.open[(z * this.size + x) * 4 + d.i] = on ? 1 : 0;
    if (this.inGrid(x + d.dx, z + d.dz)) this.open[((z + d.dz) * this.size + x + d.dx) * 4 + opposite(d).i] = on ? 1 : 0;
  }
  #placeHalls() {
    const { spec, rng, size, halls } = this;
    if (spec.seed === 2080) {
      [[3, 8, 3, 8], [14, 20, 3, 8], [8, 16, 15, 21]].forEach((r, i) => { const x = rng.int(r[0], r[1] - 2), z = rng.int(r[2], r[3] - 2); halls.push(makeHall(i, x, z, spec.hallNames[i])); });
      return;
    }
    let gap = floor(size / 3) + 1; const margin = size < 15 ? 1 : 2, clear = size < 15 ? 3 : 5;
    while (halls.length < spec.marks) {
      halls.length = 0;
      for (let n = 0; n < 400 && halls.length !== spec.marks; n++) {
        const x = rng.int(margin, size - 3 - margin), z = rng.int(margin, size - 3 - margin);
        if (max(abs(x + 1 - this.spawnCx), abs(z + 1 - this.spawnCz)) < clear) continue;
        if (halls.some(h => max(abs(h.x0 - x), abs(h.z0 - z)) < gap)) continue;
        halls.push(makeHall(halls.length, x, z, spec.hallNames[halls.length]));
      }
      gap--;
    }
  }
  #carve() {
    const { size, spec, rng } = this, seen = new Uint8Array(size * size), stack = [[this.spawnCx, this.spawnCz, -1]];
    seen[this.spawnCz * size + this.spawnCx] = 1;
    while (stack.length) {
      const [x, z, from] = stack[stack.length - 1];
      const opts = DIRS.filter(d => this.inGrid(x + d.dx, z + d.dz) && !seen[(z + d.dz) * size + x + d.dx]);
      if (!opts.length) { stack.pop(); continue; }
      const keep = opts.find(d => d.i === from);
      const d = spec.straight > 0 && keep && rng.next() < spec.straight ? keep : rng.pick(opts);
      this.#set(x, z, d, true); seen[(z + d.dz) * size + x + d.dx] = 1; stack.push([x + d.dx, z + d.dz, d.i]);
    }
    for (let z = 1; z < size; z++) for (let x = 1; x < size; x++) for (const d of [E, S])
      if (this.inGrid(x + d.dx, z + d.dz) && this.isWall(x, z, d) && rng.next() < spec.braid) this.#set(x, z, d, true);
  }
  /** Clear each hall's interior and wall in its whole perimeter; doorways are the only way through. */
  #sealHalls() { for (const h of this.halls) for (let z = h.z0; z < h.z1; z++) for (let x = h.x0; x < h.x1; x++) for (const d of DIRS) this.#set(x, z, d, h.has(x + d.dx, z + d.dz)); }
  /** Sealing halls can cut corridors off, so join every stranded pocket back on. */
  #reconnect() {
    const { size } = this;
    for (;;) {
      const reached = this.flood(this.spawnCx, this.spawnCz, (x, z, d) => !this.isWall(x, z, d)), joins = [];
      for (let z = 0; z < size; z++) for (let x = 0; x < size; x++) if (reached[z * size + x]) for (const d of DIRS) {
        const nx = x + d.dx, nz = z + d.dz;
        if (this.inGrid(nx, nz) && !reached[nz * size + nx] && !this.hallAt(nx, nz)) joins.push([x, z, d]);
      }
      if (!joins.length) return;
      const [x, z, d] = this.rng.pick(joins); this.#set(x, z, d, true);
    }
  }
  #edges(h) {
    const e = [];
    for (let x = h.x0; x < h.x1; x++) e.push([x, h.z0, N], [x, h.z1 - 1, S]);
    for (let z = h.z0; z < h.z1; z++) e.push([h.x0, z, W], [h.x1 - 1, z, E]);
    return e;
  }
  #cutDoors() {
    let exit = null;
    for (const h of this.halls) {
      const edges = this.#edges(h); this.rng.shuffle(edges);
      const last = h.id === this.halls.length - 1, chosen = [];
      for (const e of edges) {
        if (chosen.length >= (last ? 2 : 3)) break;
        if (chosen.every(c => abs(c[0] - e[0]) + abs(c[1] - e[1]) >= 2)) chosen.push(e);
      }
      for (const c of chosen) this.doors.push(doorway(h, c[0], c[1], c[2], false));
      if (last) {
        const free = edges.filter(e => !chosen.includes(e)), other = free.filter(f => chosen.every(c => c[2] !== f[2]));
        const e = this.rng.pick(other.length ? other : free); exit = doorway(h, e[0], e[1], e[2], true);
      }
    }
    this.doors.push(exit); return exit;
  }
  /** One mark per hall, on the inside of a stretch of wall without a door. */
  #placeMarks() {
    for (const h of this.halls) {
      const free = this.#edges(h).filter(e => !this.doorAt(e[0], e[1], e[2])), [x, z, d] = free.find(e => e[0] === h.x0 + 1 || e[1] === h.z0 + 1) ?? free[0];
      const off = .5 - (WALL_T / 2 + .012) / CELL;
      this.marks.push({ x: (x + .5 + d.dx * off) * CELL, z: (z + .5 + d.dz * off) * CELL, angle: faceAngle(d), hall: h });
    }
  }
  #placeWashrooms() {
    const { size, spec, washrooms } = this, r = new Rng(Math.imul(spec.seed, 31) + 5), ends = [];
    for (let z = 0; z < size; z++) for (let x = 0; x < size; x++) {
      if (this.hallAt(x, z) || max(abs(x - this.spawnCx), abs(z - this.spawnCz)) < 2) continue;
      if (DIRS.some(d => this.doorAt(x, z, d))) continue;
      const ways = DIRS.filter(d => !this.isWall(x, z, d));
      if (ways.length === 1) ends.push({ x, z, back: opposite(ways[0]), px: (x + .5) * CELL, pz: (z + .5) * CELL });
    }
    r.shuffle(ends);
    for (let gap = floor(size / 2); washrooms.length < spec.washrooms && gap >= 0; gap--)
      for (const e of ends) if (washrooms.length < spec.washrooms && washrooms.every(w => max(abs(w.x - e.x), abs(w.z - e.z)) >= gap)) washrooms.push(e);
  }
  #emitWalls() {
    const { size, walls } = this;
    for (let z = 0; z < size; z++) for (let x = 0; x < size; x++) for (const d of DIRS) {
      if (!this.isWall(x, z, d)) continue;
      if ((d === S && z < size - 1) || (d === E && x < size - 1)) continue;        // the neighbour emits it
      const hall = !!this.hallAt(x, z) || (this.inGrid(x + d.dx, z + d.dz) && !!this.hallAt(x + d.dx, z + d.dz)), top = hall ? H_HALL : H_CORRIDOR;
      if (this.doorAt(x, z, d)) {
        const stub = (CELL - DOOR_GAP) / 2;
        walls.push(wallPiece(x, z, d, 0, stub, 0, top, hall), wallPiece(x, z, d, stub + DOOR_GAP, CELL, 0, top, hall), wallPiece(x, z, d, stub, stub + DOOR_GAP, DOOR_H, top, hall));
      } else walls.push(wallPiece(x, z, d, 0, CELL, 0, top, hall));
    }
  }
  flood(sx, sz, pass) {
    const { size } = this, seen = new Uint8Array(size * size), q = [sz * size + sx]; seen[q[0]] = 1;
    for (let h = 0; h < q.length; h++) {
      const x = q[h] % size, z = floor(q[h] / size);
      for (const d of DIRS) {
        const nx = x + d.dx, nz = z + d.dz;
        if (!this.inGrid(nx, nz) || seen[nz * size + nx] || !pass(x, z, d)) continue;
        seen[nz * size + nx] = 1; q.push(nz * size + nx);
      }
    }
    return seen;
  }
  /** Shortest walkable cell path, both ends included; empty when there is none. */
  path(fx, fz, tx, tz) {
    const { size } = this, prev = new Int32Array(size * size).fill(-2), goal = tz * size + tx, q = [fz * size + fx]; prev[q[0]] = -1;
    for (let h = 0; h < q.length && prev[goal] === -2; h++) {
      const c = q[h], x = c % size, z = floor(c / size);
      for (const d of DIRS) if (this.canPass(x, z, d)) { const n = (z + d.dz) * size + x + d.dx; if (prev[n] === -2) { prev[n] = c; q.push(n); } }
    }
    if (prev[goal] === -2) return [];
    const out = []; for (let c = goal; c >= 0; c = prev[c]) out.push(c);
    return out.reverse();
  }
}

/** Static wall boxes in a coarse grid, plus circle push-out and line-of-sight tests. */
export class Colliders {
  constructor(maze) {
    this.n = maze.size * 2 + 2; this.grid = new Array(this.n * this.n); this.extra = []; this.stamp = 0;
    for (const w of maze.walls) if (w.y0 < 1) this.add(w.box);
  }
  #b(v) { return clamp(floor(v / 2) + 1, 0, this.n - 1); }
  add(c) {
    for (let x = this.#b(c.minX); x <= this.#b(c.maxX); x++) for (let z = this.#b(c.minZ); z <= this.#b(c.maxZ); z++) (this.grid[z * this.n + x] ??= []).push(c);
  }
  #near(x, z, r, f) {
    const x0 = this.#b(x - r), x1 = this.#b(x + r), z0 = this.#b(z - r), z1 = this.#b(z + r);
    for (let bx = x0; bx <= x1; bx++) for (let bz = z0; bz <= z1; bz++) { const l = this.grid[bz * this.n + bx]; if (l) for (const c of l) f(c); }
    for (const c of this.extra) f(c);
  }
  /** Moves the point p [x, z] out of any wall closer than r. */
  push(p, r) {
    for (let k = 0; k < 3; k++) {
      let moved = false;
      this.#near(p[0], p[1], r + .15, c => {
        const dx = p[0] - clamp(p[0], c.minX, c.maxX), dz = p[1] - clamp(p[1], c.minZ, c.maxZ), d = hypot(dx, dz);
        if (d >= r - 1e-4) return;
        if (d > 1e-4) { p[0] += dx / d * (r - d); p[1] += dz / d * (r - d); } else {
          const l = p[0] - c.minX, rr = c.maxX - p[0], t = p[1] - c.minZ, bb = c.maxZ - p[1], m = min(l, rr, t, bb);
          if (m === l) p[0] = c.minX - r; else if (m === rr) p[0] = c.maxX + r; else if (m === t) p[1] = c.minZ - r; else p[1] = c.maxZ + r;
        }
        moved = true;
      });
      if (!moved) return;
    }
  }
  /** Fraction of the segment that is clear of walls grown by pad (1 = all of it). */
  clear(ax, az, bx, bz, pad = 0) {
    let best = 1; const dx = bx - ax, dz = bz - az;
    this.#near((ax + bx) / 2, (az + bz) / 2, hypot(dx, dz) / 2 + pad, c => {
      let t0 = 0, t1 = 1;
      if (abs(dx) < 1e-6) { if (ax < c.minX - pad || ax > c.maxX + pad) return; } else { const a = (c.minX - pad - ax) / dx, e = (c.maxX + pad - ax) / dx; t0 = max(t0, min(a, e)); t1 = min(t1, max(a, e)); }
      if (abs(dz) < 1e-6) { if (az < c.minZ - pad || az > c.maxZ + pad) return; } else { const a = (c.minZ - pad - az) / dz, e = (c.maxZ + pad - az) / dz; t0 = max(t0, min(a, e)); t1 = min(t1, max(a, e)); }
      if (t0 <= t1 && t0 < best) best = t0;
    });
    return best;
  }
}

/** Everything placed in a maze apart from its walls. Uses its own random stream, so it can change without moving a wall. */
export class Dressing {
  constructor(m) {
    this.m = m; this.items = []; this.fixtures = []; this.lamps = []; this.screens = []; this.drips = []; this.stencils = []; this.solids = [];
    this.r = new Rng(Math.imul(m.spec.seed, 7919) + 13);
    for (const d of m.doors) this.#put(d.exit ? 'exit_door' : 'office_door', d.x, 0, d.z, d.angle);
    this.#halls(); this.#washrooms(); this.#corridors(); this.#fixtures(); this.#stencils();
  }
  #put(prop, x, y, z, yaw, scale = 1) { const i = { prop, x, y, z, yaw, scale }; this.items.push(i); return i; }
  #solid(x, z, hx, hz) { this.solids.push(box(x - hx, x + hx, z - hz, z + hz)); }
  #screen(x, y, z, yaw) { const roll = this.r.next(); this.screens.push(this.#put(roll < .28 ? 'crt_bsod' : roll < .55 ? 'crt_term' : 'crt_desk', x, y, z, yaw)); }
  #lamp(x, z, yaw) { this.lamps.push(this.#put('lamp', x, 0, z, yaw)); }
  /** A desk faces its own +Z; the monitor sits back from the edge and looks the same way. */
  #desk(x, z, yaw, monitor) {
    this.#put('desk', x, 0, z, yaw); this.#solid(x, z, .74, .40);
    if (monitor) this.#screen(x + cos(yaw) * .15 - sin(yaw) * .12, .78, z - sin(yaw) * .15 - cos(yaw) * .12, yaw + this.r.range(-.25, .25));
  }
  #halls() {
    const r = this.r;
    for (const h of this.m.halls) {
      this.#desk(h.cx - 3, h.cz + 2.4, .08, true); this.#desk(h.cx + 3, h.cz - 2.3, PI + .06, r.next() < .75);
      this.#put('chair', h.cx - 2.3, 0, h.cz + 3.4, .7); this.#put('chair', h.cx + 2.6, 0, h.cz - 3.3, 2.3);
      this.#put('trash_pile', h.cx + .6, 0, h.cz + .2, r.range(0, 6.28), 1.2); this.#put('trash_pile', h.cx - 3.6, 0, h.cz - 2.9, r.range(0, 6.28), .9);
      for (const dx of [-4.6, 4.6]) for (const dz of [-4.6, 4.6]) if (r.next() < .6) {
        this.#put('filing_cabinet', h.cx + dx * 1.18, 0, h.cz + dz, dx < 0 ? PI / 2 : -PI / 2); this.#solid(h.cx + dx * 1.18, h.cz + dz, .39, .24);
      }
      if (h.id > 0) this.#put('stop_sign', h.cx + 1.1, 0, h.cz + 2.9, r.range(0, 6.28));
      const lx = h.cx - 1.3 + r.range(-.4, .4); this.#lamp(lx, h.cz - 1.4, r.range(0, 6.28));
      if (r.next() < .6) this.#screen(h.cx + 2.2, 0, h.cz + 1.9, r.range(0, 6.28));
    }
  }
  #washrooms() {
    const r = this.r;
    for (const w of this.m.washrooms) {
      const d = w.back, off = CELL / 2 - WALL_T / 2, yaw = faceAngle(d), sx = -d.dz, sz = d.dx;        // sideways along the back wall
      const at = (side, out) => [w.px + d.dx * (off - out) + sx * side, w.pz + d.dz * (off - out) + sz * side];
      for (const s of [-1.15, -.25]) { const p = at(s, 0); this.#put('basin', p[0], 0, p[1], yaw); const q = at(s, .2); this.#solid(q[0], q[1], .24, .24); }
      const t = at(1.15, 0); this.#put('toilet', t[0], 0, t[1], yaw); const q = at(1.15, .35); this.#solid(q[0], q[1], .24, .24);
      const p1 = at(-.6, .9); this.#put('puddle', p1[0], 0, p1[1], r.range(0, 6), 1.3); this.#put('puddle', w.px - d.dx * 1.2, 0, w.pz - d.dz * 1.2, r.range(0, 6), .9);
      const tap = at(-1.15, .17); this.drips.push({ x: tap[0], y: 1, z: tap[1], period: r.range(1.1, 1.7) });
      const leak = at(.5, 1.4); this.drips.push({ x: leak[0], y: .1, z: leak[1], period: r.range(2.3, 3.7) });
    }
  }
  #corridors() {
    const { m, r } = this, used = new Set(), area = m.size * m.size;
    const beside = (x, z, d, off, side) => { const k = CELL / 2 - WALL_T / 2 - off; return [m.center(x) + d.dx * k + d.dz * side, m.center(z) + d.dz * k - d.dx * side]; };
    // The first thing seen: a lamp on the floor pointing back at the entrance.
    const first = DIRS.find(d => !m.isWall(m.spawnCx, m.spawnCz, d)) ?? N, wall = DIRS.find(d => m.isWall(m.spawnCx, m.spawnCz, d));
    const across = wall && wall.alongX !== first.alongX;
    const sideX = across ? wall.dx * 1.1 : first.dz * 1.1, sideZ = across ? wall.dz * 1.1 : -first.dx * 1.1;
    this.#lamp(m.spawnX + first.dx * 3.1 + sideX, m.spawnZ + first.dz * 3.1 + sideZ, faceAngle(first) + r.range(-.25, .25));
    used.add(m.spawnCz * m.size + m.spawnCx);
    const scatter = (count, f) => {
      let n = 0, tries = 0;
      while (n < count && tries++ < count * 60) {
        const x = r.int(0, m.size - 1), z = r.int(0, m.size - 1), d = r.pick(DIRS), id = z * m.size + x;
        if (m.hallAt(x, z) || m.washroomAt(x, z) || !m.isWall(x, z, d) || m.doorAt(x, z, d) || used.has(id)) continue;
        used.add(id); f(x, z, d); n++;
      }
    };
    const some = share => floor(Math.fround(area * Math.fround(share)));               // the app counts in single precision
    scatter(some(.030) + 1, (x, z, d) => { const p = beside(x, z, d, .55, r.range(-.8, .8)); this.#lamp(p[0], p[1], faceAngle(d) + r.range(-1.1, 1.1)); });
    scatter(some(.022) + 1, (x, z, d) => { const p = beside(x, z, d, .45, r.range(-1, 1)); this.#screen2(p, d); });
    scatter(some(.010), (x, z, d) => { const p = beside(x, z, d, .26, r.range(-1, 1)); this.#put('filing_cabinet', p[0], 0, p[1], faceAngle(d)); this.#solid(p[0], p[1], .3, .3); });
    scatter(some(.040), (x, z, d) => { const p = beside(x, z, d, .02, r.range(-1.2, 1.2)); const y = 1.1 + r.range(0, .8); this.#put('peeling_wallpaper', p[0], y, p[1], faceAngle(d), r.range(.9, 1.4)); });
    scatter(some(.045) + 1, (x, z, d) => { const p = beside(x, z, d, .8, r.range(-1, 1)); const yaw = r.range(0, 6.28); this.#put('trash_pile', p[0], 0, p[1], yaw, r.range(.6, 1)); });
    scatter(some(.018), (x, z, d) => { const p = beside(x, z, d, .6, r.range(-1, 1)); this.#put('chair', p[0], 0, p[1], r.range(0, 6.28)); });
  }
  /** A monitor dumped on the floor. */
  #screen2(p, d) { this.#screen(p[0], 0, p[1], faceAngle(d) + this.r.range(-.7, .7)); this.#solid(p[0], p[1], .2, .2); }
  #fixtures() {
    const { m, r } = this;
    for (let z = 0; z < m.size; z++) for (let x = 0; x < m.size; x++) {
      const hall = !!m.hallAt(x, z), entrance = x === m.spawnCx && z === m.spawnCz, wash = !!m.washroomAt(x, z);
      if (!hall && !entrance && !wash && ((x + z) % (m.size < 15 ? 2 : 3) !== 0 || r.next() >= m.spec.lit)) continue;
      const dead = !entrance && r.next() < m.spec.dead * (hall ? .5 : 1), phase = r.range(0, 100), sick = !dead && (wash || r.next() < .10 + m.spec.dead * .5);
      this.fixtures.push({ x: m.center(x), y: (hall ? H_HALL : H_CORRIDOR) - .14, z: m.center(z), yaw: m.isWall(x, z, N) ? 0 : PI / 2, phase, dead, sick });
    }
  }
  #stencils() {
    const { m, r } = this;
    const texts = [['THIS WAY', '->'], ['KEEP LEFT', 'I I I'], ['NO EXIT', 'RECEPTION'], ['ARCHIVES', '<-'], ['STAFF ONLY', '04'], ['DO NOT', 'TURN BACK'], ['GREEN', 'DOOR'], ['SECTOR 04', '???'], ['IT LOOPS', 'BACK'], ['DO NOT', 'UNTIE IT']];
    r.shuffle(texts); const want = m.size < 10 ? 2 : m.size < 15 ? 4 : 10; let tries = 0;
    while (this.stencils.length < want && tries++ < 600) {
      const x = r.int(0, m.size - 1), z = r.int(0, m.size - 1), d = r.pick(DIRS), n = this.stencils.length;
      if (m.hallAt(x, z) || m.washroomAt(x, z) || !m.isWall(x, z, d) || m.doorAt(x, z, d)) continue;
      const k = CELL / 2 - WALL_T / 2 - .012;
      this.stencils.push({ x: m.center(x) + d.dx * k, y: 1.5 + (n % 3) * .2, z: m.center(z) + d.dz * k, angle: faceAngle(d), lines: texts[n] });
    }
  }
}

export const newInput = () => ({ x: 0, y: 0, run: false, lookX: 0, lookY: 0, use: false });
export const WALK = 2.55, RUN = 4.15, RADIUS = .30;
const LIFT = 5 / 24, LAND = 20 / 24;                     // airborne part of the Hop clip
export const turn = (from, to) => { let d = (to - from) % (2 * PI); if (d > PI) d -= 2 * PI; if (d < -PI) d += 2 * PI; return d; };

/** Rules of one maze. ev may have: step markFound hallEntered doorOpened exitLocked exitOpened hauntStarted hauntEnded hopLanded caught respawned won. */
export class Game {
  constructor(maze, dressing, ev = {}, seed = maze.spec.seed) {
    this.maze = maze; this.dressing = dressing; this.ev = ev; this.rng = new Rng(Math.imul(seed, 17) + 3);
    this.colliders = new Colliders(maze); dressing.solids.forEach(b => this.colliders.add(b));
    /** What hides the player from the camera: walls and doors, not desks and chairs, which it looks over. */
    this.sight = new Colliders(maze);
    this.p = [maze.spawnX, maze.spawnZ]; this.mode = 'PLAY'; this.yaw = this.#startYaw(); this.pitch = -.08; this.bodyYaw = this.yaw;
    this.gait = 'IDLE'; this.speed = 0; this.stamina = 1; this.elapsed = 0; this.caughtCount = 0; this.modeTime = 0;
    this.found = maze.marks.map(() => false); this.visited = maze.halls.map(() => false);
    this.doors = maze.doors.map(door => { const open = door.exit ? 0 : .30; return { door, open, target: open, used: false }; });
    this.exit = this.doors.find(d => d.door.exit); this.exitUnlocked = false;
    this.pocong = { active: false, x: 0, z: 0, yaw: 0, hop: 0, period: .8, path: [], repath: 0 };
    this.threat = 99; this.nextHaunt = maze.spec.firstHaunt; this.stride = 0; this.cam = [0, 0, 0]; this.look = [0, 0, 0];
    const d = this.exit.door, g = DOOR_GAP / 2;
    this.colliders.extra = this.sight.extra = [d.dir.alongX ? box(d.x - g, d.x + g, d.z - .06, d.z + .06) : box(d.x - .06, d.x + .06, d.z - g, d.z + g)];
    this.#camera(1);
  }
  get x() { return this.p[0]; } set x(v) { this.p[0] = v; }
  get z() { return this.p[1]; } set z(v) { this.p[1] = v; }
  get foundCount() { return this.found.filter(Boolean).length; }
  #tell(name, ...a) { this.ev[name]?.(...a); }
  /** Face the way out of the first cell. yaw 0 looks along -Z. */
  #startYaw() { const m = this.maze, d = DIRS.find(q => !m.isWall(m.spawnCx, m.spawnCz, q)) ?? N; return atan2(-d.dx, -d.dz); }
  /** Index of the unread mark within reach, or -1. */
  nearestMark() { return this.maze.marks.findIndex((k, i) => !this.found[i] && dist(k.x, k.z, this.x, this.z) < 2); }
  atExit() { const d = this.exit.door; return dist(d.x, d.z, this.x, this.z) < 2.4 && this.exit.target < 1; }

  update(dt, i) {
    this.modeTime += dt;
    if (this.mode === 'PLAY') this.#play(dt, i); else if (this.mode === 'CAUGHT' && this.modeTime > 1.9) this.#respawn();
    i.use = false; i.lookX = 0; i.lookY = 0; this.#camera(min(1, dt * 14));
  }
  #play(dt, i) {
    this.elapsed += dt; this.yaw -= i.lookX; this.pitch = clamp(this.pitch - i.lookY, -.62, .42);
    const { p, yaw, maze } = this, push = min(1, hypot(i.x, i.y)), run = i.run && push > .3 && this.stamina > .02;
    this.stamina = run ? max(0, this.stamina - dt * .20) : min(1, this.stamina + dt * .14);
    this.speed += ((push < .05 ? 0 : run ? RUN : WALK * push) - this.speed) * min(1, dt * 10);
    if (push >= .05) {
      const fx = -sin(yaw), fz = -cos(yaw), rx = cos(yaw), rz = -sin(yaw), mx = (rx * i.x + fx * i.y) / push, mz = (rz * i.x + fz * i.y) / push;
      p[0] += mx * this.speed * dt; p[1] += mz * this.speed * dt; this.colliders.push(p, RADIUS);
      this.bodyYaw += turn(this.bodyYaw, atan2(-mx, -mz)) * min(1, dt * 10); this.stride += this.speed * dt;
      if (this.stride > (run ? 1.15 : .78)) { this.stride = 0; this.#tell('step', run); }
    }
    this.gait = this.speed < .15 ? 'IDLE' : this.speed > WALK * 1.15 ? 'RUN' : 'WALK';
    this.#updateDoors(dt);
    const h = maze.hallAtPos(this.x, this.z); if (h && !this.visited[h.id]) { this.visited[h.id] = true; this.#tell('hallEntered', h); }
    if (i.use) this.#use();
    const e = this.exit; if (e.open > .8 && dist(e.door.x, e.door.z, this.x, this.z) < 1) { this.mode = 'WON'; this.modeTime = 0; this.#endHaunt(); this.#tell('won'); return; }
    this.#updatePocong(dt);
  }
  #use() {
    const k = this.nearestMark();
    if (k >= 0) { this.found[k] = true; this.#tell('markFound', k, this.foundCount); if (this.foundCount === this.found.length) this.exitUnlocked = true; return; }
    if (!this.atExit()) return;
    if (this.exitUnlocked) { this.exit.target = 1.05; this.colliders.extra = this.sight.extra = []; this.#tell('exitOpened'); } else this.#tell('exitLocked');
  }
  #updateDoors(dt) {
    const q = this.pocong;
    for (const d of this.doors) {
      if (!d.door.exit) {
        const near = dist(d.door.x, d.door.z, this.x, this.z) < 1.9 || (q.active && dist(d.door.x, d.door.z, q.x, q.z) < 1.6);
        if (near && d.target < 1) { d.target = 1.05; if (!d.used) { d.used = true; this.#tell('doorOpened', d.door); } }
      }
      d.open += (d.target - d.open) * min(1, dt * 3.2);
    }
  }
  #updatePocong(dt) {
    const { maze, colliders, pocong: q } = this, m = maze, hall = !!m.hallAtPos(this.x, this.z);
    if (!q.active) {
      this.threat = 99; this.nextHaunt -= dt;
      if (this.nextHaunt <= 0 && !hall) { if (this.#spawnPocong()) this.#tell('hauntStarted'); this.nextHaunt = m.spec.hauntGap * (1 + this.rng.next() * .5); }
      return;
    }
    if (hall) { this.#endHaunt(); return; }                                          // halls are safe ground
    const before = q.hop; q.period = .8 * sqrt(1.45 / m.spec.hopSpeed); q.hop += dt / q.period;
    if (before < LAND && q.hop >= LAND) this.#tell('hopLanded', q.x, q.z);
    if (q.hop >= 1) q.hop -= 1;
    q.repath -= dt; if (q.repath <= 0) { q.path = m.path(m.cell(q.x), m.cell(q.z), m.cell(this.x), m.cell(this.z)); q.repath = .4; }
    const cx = c => m.center(c % m.size), cz = c => m.center(floor(c / m.size));
    while (q.path.length > 1 && m.cell(q.x) + m.cell(q.z) * m.size === q.path[1] && dist(q.x, q.z, cx(q.path[1]), cz(q.path[1])) < .5) q.path = q.path.slice(1);
    const direct = q.path.length <= 1 || colliders.clear(q.x, q.z, this.x, this.z, .28) === 1;
    const dx = (direct ? this.x : cx(q.path[1])) - q.x, dz = (direct ? this.z : cz(q.path[1])) - q.z, d = hypot(dx, dz);
    if (d > .02) q.yaw += turn(q.yaw, atan2(dx, dz)) * min(1, dt * 7);
    if (q.hop > LIFT && q.hop < LAND && d > .02) { const s = min(d, m.spec.hopSpeed / (LAND - LIFT) * dt); q.x += dx / d * s; q.z += dz / d * s; }     // it only travels while off the ground
    this.threat = dist(q.x, q.z, this.x, this.z);
    if (this.threat < 1.05) { this.mode = 'CAUGHT'; this.modeTime = 0; this.caughtCount++; this.speed = 0; this.gait = 'IDLE'; q.yaw = atan2(this.x - q.x, this.z - q.z); this.#tell('caught'); }
  }
  /** Starts somewhere out of sight, a fair walk away. */
  #spawnPocong() {
    const { maze: m, rng } = this, lo = min(24, m.size * CELL * .40), hi = max(46, lo * 2);
    for (let n = 0; n < 80; n++) {
      const x = rng.int(0, m.size - 1), z = rng.int(0, m.size - 1); if (m.hallAt(x, z)) continue;
      const wx = m.center(x), wz = m.center(z), d = dist(wx, wz, this.x, this.z);
      if (d < lo || d > hi || this.colliders.clear(wx, wz, this.x, this.z) === 1) continue;
      this.place(wx, wz); return true;
    }
    return false;
  }
  place(x, z) { Object.assign(this.pocong, { active: true, x, z, hop: 0, repath: 0, yaw: atan2(this.x - x, this.z - z) }); }
  /** Breathing and camera only, behind the title. */
  idle(dt) { this.pitch = -.08; this.#camera(min(1, dt * 6)); }
  /** Moves the player without playing. */
  stand(x, z) { this.p[0] = x; this.p[1] = z; this.#camera(1); }
  #endHaunt() { if (this.pocong.active) { this.pocong.active = false; this.threat = 99; this.#tell('hauntEnded'); } }
  #respawn() {
    this.p[0] = this.maze.spawnX; this.p[1] = this.maze.spawnZ; this.yaw = this.bodyYaw = this.#startYaw(); this.pitch = -.08; this.stamina = 1;
    this.mode = 'PLAY'; this.modeTime = 0; this.nextHaunt = this.maze.spec.hauntGap; this.#endHaunt(); this.#camera(1); this.#tell('respawned');
  }
  #camera(k) {
    const { cam, look, x, z, sight, yaw, pitch, pocong: q, modeTime: t } = this, caught = this.mode === 'CAUGHT'; let tx, ty, tz;
    if (caught) {                                                                    // from the player's eyes, straight into its face
      const sx = sin(q.yaw), sz = cos(q.yaw), shake = max(0, 1 - t) * .025;
      tx = q.x + sx * 1.18 + sin(t * 71) * shake; ty = 1.56 + sin(t * 57) * shake; tz = q.z + sz * 1.18; look[0] = q.x + sx * .45; look[1] = 1.52; look[2] = q.z + sz * .45;
    } else {
      const cp = cos(pitch), fx = -sin(yaw) * cp, fy = sin(pitch), fz = -cos(yaw) * cp, rx = cos(yaw), rz = -sin(yaw), side = .46, back = 2;
      // Swing out to the shoulder first, then back, each stopped by walls.
      const s = side * sight.clear(x, z, x + rx * side, z + rz * side, .16), hx = x + rx * s, hz = z + rz * s, c = sight.clear(hx, hz, hx - fx * back, hz - fz * back, .16);
      tx = hx - fx * back * c; tz = hz - fz * back * c; ty = clamp(1.60 - fy * back * c, .35, 2.85); look[0] = hx + fx * 4; look[1] = 1.52 + fy * 4; look[2] = hz + fz * 4;
    }
    const f = caught ? 1 : k; cam[0] += (tx - cam[0]) * f; cam[1] += (ty - cam[1]) * f; cam[2] += (tz - cam[2]) * f;
    if (!caught) { const c = sight.clear(x, z, cam[0], cam[2], .10); if (c < 1) { cam[0] = x + (cam[0] - x) * c; cam[2] = z + (cam[2] - z) * c; } }      // easing can cut a corner, so pull back inside the walls
  }
}

/** Plays by itself with the same inputs a person gives. For tests. */
export function steer(g, i) {
  const m = g.maze, k = g.found.indexOf(false), e = g.exit.door; let tx, tz;
  if (k >= 0) { tx = m.marks[k].x; tz = m.marks[k].z; if (dist(g.x, g.z, tx, tz) < 1.6) i.use = true; }
  else if (g.exit.target > 1) { tx = e.x + e.dir.dx * .5; tz = e.z + e.dir.dz * .5; }
  else { tx = e.x - e.dir.dx * 1.3; tz = e.z - e.dir.dz * 1.3; if (dist(g.x, g.z, tx, tz) < .5) i.use = true; }
  const path = g.exit.target > 1 ? [] : m.path(m.cell(g.x), m.cell(g.z), m.cell(tx), m.cell(tz));
  if (path.length > 1) {
    const at = c => [m.center(c % m.size), m.center(floor(c / m.size))], [hx, hz] = at(path[0]); [tx, tz] = at(path[1]);
    const off = tx === hx ? g.x - hx : g.z - hz;
    if (abs(off) > .25 && dist(g.x, g.z, tx, tz) > CELL * .55) { if (tx === hx) tz = g.z + (tz - g.z) * .15; else tx = g.x + (tx - g.x) * .15; }
  }
  const want = atan2(-(tx - g.x), -(tz - g.z)), t = turn(g.yaw, want); i.lookX = -t * .25;
  const a = turn(g.yaw + t * .25, want); i.x = -sin(a); i.y = cos(a); i.run = g.stamina > .3;
}
