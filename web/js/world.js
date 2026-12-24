/** Turns a maze into chunks of textured quads, and paints its notes and stencils. Ported from android/.../render/{MazeMesh,Decals}.kt. */
import { BufferAttribute, BufferGeometry, CanvasTexture, SRGBColorSpace } from 'three';
import { Rng, clamp, opposite, N, E, S, W, CELL, H_CORRIDOR, H_HALL } from './core.js';

const { min, max, floor, cos, sin, hypot } = Math, unit = v => clamp(v, 0, 1);
export const WALL_A = 0, WALL_B = 1, WALL_HALL = 2, TILE = 3, FLOOR = 4, CEIL = 5, TRIM = 6;
const CHUNK = 5, ROWS = [0, .18, .85, 1], FLAT = [.8, .8, .8, .8], CUTS = [0, .09, .55, 3.45, 3.91, 4];

class QuadMesh {
  constructor() { this.pos = []; this.nor = []; this.uv = []; this.col = []; }
  /** Corner o plus edges a and b; the front faces a x b. uv is u0,v0,u1,v1 and shade is for o, o+a, o+a+b, o+b. */
  quad(o, a, b, uv, shade) {
    const n = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]], l = hypot(...n);
    for (let k = 0; k < 4; k++) {
      const i = k === 1 || k === 2 ? 1 : 0, j = k > 1 ? 1 : 0, g = floor(unit(shade[k]) * 255);
      this.pos.push(o[0] + a[0] * i + b[0] * j, o[1] + a[1] * i + b[1] * j, o[2] + a[2] * i + b[2] * j); this.nor.push(n[0] / l, n[1] / l, n[2] / l); this.uv.push(i ? uv[2] : uv[0], j ? uv[3] : uv[1]); this.col.push(g, g, g, 255);
    }
  }
  geometry() {
    const g = new BufferGeometry(), quads = this.pos.length / 12, idx = new Uint32Array(quads * 6);
    for (let q = 0; q < quads; q++) idx.set([0, 1, 2, 0, 2, 3].map(i => q * 4 + i), q * 6);
    g.setAttribute('position', new BufferAttribute(new Float32Array(this.pos), 3)); g.setAttribute('normal', new BufferAttribute(new Float32Array(this.nor), 3)); g.setAttribute('uv', new BufferAttribute(new Float32Array(this.uv), 2));
    g.setAttribute('color', new BufferAttribute(new Uint8Array(this.col), 4, true)); g.setIndex(new BufferAttribute(idx, 1)); return g;
  }
}

/** Returns [{ surface, geometry }]. Each wall face takes the material of the cell it looks into. */
export function buildMaze(m) {
  const chunks = floor(m.size / CHUNK) + 1, grid = Array.from({ length: chunks * chunks }, () => Array.from({ length: 7 }, () => new QuadMesh()));
  const mesh = (x, z, mat) => grid[floor(z / CHUNK) * chunks + floor(x / CHUNK)][mat], rng = new Rng(m.spec.seed ^ 0x5A5A), variant = Array.from({ length: m.size * m.size }, () => rng.next() < .42);
  for (let z = 0; z < m.size; z++) for (let x = 0; x < m.size; x++) {
    const wash = m.washroomAt(x, z); shaded(mesh(x, z, wash ? TILE : FLOOR), m, x, z, 0, true, wash ? 6.1 : 4); shaded(mesh(x, z, CEIL), m, x, z, m.hallAt(x, z) ? H_HALL : H_CORRIDOR, false, 2.4);
  }
  for (const w of m.walls) { face(m, w, w.x, w.z, true, variant, mesh); face(m, w, w.x + w.dir.dx, w.z + w.dir.dz, false, variant, mesh); ends(w, mesh); }
  return grid.flatMap(c => c.map((q, surface) => q.pos.length ? { surface, geometry: q.geometry() } : null)).filter(Boolean);
}

export function decalGeometry(k, wide, high) {
  const q = new QuadMesh(), rx = cos(k.angle), rz = -sin(k.angle);
  q.quad([k.x - rx * wide / 2, k.y - high / 2, k.z - rz * wide / 2], [rx * wide, 0, rz * wide], [0, high, 0], [0, 1, 1, 0], [1, 1, 1, 1]); return q.geometry();
}

function face(m, w, cx, cz, inner, variant, mesh) {
  if (!m.inGrid(cx, cz)) return;
  const hall = !!m.hallAt(cx, cz), y1 = hall ? w.y1 : min(w.y1, H_CORRIDOR); if (y1 <= w.y0) return;
  const mat = m.washroomAt(cx, cz) ? TILE : hall ? WALL_HALL : variant[cz * m.size + cx] ? WALL_B : WALL_A, out = inner ? opposite(w.dir) : w.dir;       // direction the face looks
  const full = hall ? H_HALL : H_CORRIDOR, span = full * 2, len = w.b - w.a, steps = len > 2 ? 5 : 2, b = w.box, along = w.dir.alongX;
  // Walk along the wall so that (along x up) points out of the face.
  const sign = out === S || out === W ? 1 : -1, px = along ? (sign > 0 ? b.minX : b.maxX) : out === E ? b.maxX : b.minX, pz = along ? (out === S ? b.maxZ : b.minZ) : sign > 0 ? b.minZ : b.maxZ;
  const u0 = (along ? px : pz) * sign / span + (cx * 7 + cz * 13) % 5 * .37, q = mesh(w.x, w.z, mat), h = y1 - w.y0, ds = len / steps;
  const sh = (s, y) => { const edge = min(s + w.a, CELL - (s + w.a)); return (.55 + .45 * unit(edge / .7)) * (.60 + .40 * unit(y / .6)) * (.70 + .30 * unit((full - y) / .5)); };
  for (let i = 0; i < steps; i++) for (let j = 0; j < 3; j++) {
    const s0 = ds * i, ya = w.y0 + h * ROWS[j], yb = w.y0 + h * ROWS[j + 1];
    q.quad(along ? [px + s0 * sign, ya, pz] : [px, ya, pz + s0 * sign], along ? [ds * sign, 0, 0] : [0, 0, ds * sign], [0, yb - ya, 0], [u0 + s0 / span, 1 - ya / full, u0 + (s0 + ds) / span, 1 - yb / full], [sh(s0, ya), sh(s0 + ds, ya), sh(s0 + ds, yb), sh(s0, yb)]);
  }
  if (w.y0 === 0 && mat !== TILE) { rail(mesh(w.x, w.z, TRIM), b, out, 0, .16, .018); rail(mesh(w.x, w.z, TRIM), b, out, 1.03, 1.09, .022); }                  // skirting board and chair rail
}

function rail(q, b, out, y0, y1, t) {
  const u = [0, 0, 1.5, .05], h = [0, y1 - y0, 0], lx = b.maxX - b.minX, lz = b.maxZ - b.minZ;
  const [x, z, a, back] = out === S ? [b.minX, b.maxZ + t, [lx, 0, 0], [0, 0, -t]] : out === N ? [b.maxX, b.minZ - t, [-lx, 0, 0], [0, 0, t]] : out === E ? [b.maxX + t, b.maxZ, [0, 0, -lz], [-t, 0, 0]] : [b.minX - t, b.minZ, [0, 0, lz], [t, 0, 0]];
  q.quad([x, y0, z], a, h, u, FLAT); q.quad([x, y1, z], a, back, u, FLAT);
}

/** End caps, and the underside of door lintels. */
function ends(w, mesh) {
  const b = w.box, q = mesh(w.x, w.z, w.hall ? WALL_HALL : WALL_A), h = [0, w.y1 - w.y0, 0], full = w.hall ? H_HALL : H_CORRIDOR, uv = [.31, 1 - w.y0 / full, .34, 1 - w.y1 / full], lx = b.maxX - b.minX, lz = b.maxZ - b.minZ;
  if (w.y0 > 0) { q.quad([b.minX, w.y0, b.minZ], [lx, 0, 0], [0, 0, lz], [.3, .4, .5, .42], FLAT); return; }
  if (w.dir.alongX) { q.quad([b.maxX, 0, b.maxZ], [0, 0, -lz], h, uv, FLAT); q.quad([b.minX, 0, b.minZ], [0, 0, lz], h, uv, FLAT); }
  else { q.quad([b.minX, 0, b.maxZ], [lx, 0, 0], h, uv, FLAT); q.quad([b.maxX, 0, b.minZ], [-lx, 0, 0], h, uv, FLAT); }
}

/** Floor or ceiling of one cell, darkened towards its walls. */
function shaded(q, m, x, z, y, up, tile) {
  const X = x * CELL, Z = z * CELL, dim = (d, v) => m.isWall(x, z, d) ? .5 + .5 * unit(v / .5) : 1, sh = (fx, fz) => dim(W, fx) * dim(E, CELL - fx) * dim(N, fz) * dim(S, CELL - fz);
  for (let i = 0; i < 5; i++) for (let j = 0; j < 5; j++) {
    const a0 = CUTS[i], a1 = CUTS[i + 1], b0 = up ? CUTS[j + 1] : CUTS[j], b1 = up ? CUTS[j] : CUTS[j + 1];
    q.quad([X + a0, y, Z + b0], [a1 - a0, 0, 0], [0, 0, b1 - b0], [(X + a0) / tile, (Z + b0) / tile, (X + a1) / tile, (Z + b1) / tile], [sh(a0, b0), sh(a1, b0), sh(a1, b1), sh(a0, b1)]);
  }
}

const ROMAN = ['I', 'II', 'III', 'IV', 'V', 'VI'];
export function markText(i, total) {
  const head = `MARK ${ROMAN[i]} / ${ROMAN[total - 1]}`;
  if (i === total - 1) return [head, total === 1 ? 'THE MARK IS READ.' : 'ALL MARKS GATHERED.', 'OPEN THE GREEN DOOR.'];
  if (i === 0) return [head, 'NOT EVERY DOOR LEAVES.', 'SEEK THE OTHER HALLS.'];
  if (i === 1) return [head, 'IT CANNOT WALK.', 'LISTEN FOR THE LANDING.'];
  return [head, 'THE LAST HALL.', 'THE GREEN DOOR.'];
}

/** Colour from the app's 0xAARRGGBB. */
const argb = c => `rgba(${c >>> 16 & 255},${c >>> 8 & 255},${c & 255},${(c >>> 24) / 255})`;
export const MONO = '"Droid Sans Mono","Roboto Mono",Consolas,Menlo,"DejaVu Sans Mono",monospace';

/** A wall note on torn paper, or a stencil sprayed on the wall. */
export function paint(lines, paper, seed) {
  const r = new Rng(seed), canvas = document.createElement('canvas'), c = canvas.getContext('2d'); canvas.width = 512; canvas.height = 320;
  const fill = (color, x, y, w, h) => { c.fillStyle = argb(color); c.fillRect(x, y, w, h); }, oval = (x, y, rx, ry) => { c.beginPath(); c.ellipse(x, y, rx, ry, 0, 0, 7); };
  if (paper) {
    const torn = new Path2D(); torn.moveTo(12, 14); for (let i = 1; i <= 16; i++) torn.lineTo(12 + i * 30.5, 12 + r.range(-3, 3)); for (let i = 1; i <= 12; i++) torn.lineTo(500 + r.range(-4, 3), 12 + i * 24);
    for (let i = 1; i <= 24; i++) torn.lineTo(500 - i * 20.3, 304 + r.range(-11, 6)); torn.closePath();
    c.save(); c.translate(6, 7); c.fillStyle = argb(0x70000000); c.fill(torn); c.restore(); c.save(); c.clip(torn); fill(0xFFC3B48A, 0, 0, 512, 320);
    for (let i = 0; i < 46; i++) { c.fillStyle = `rgba(84,60,28,${(8 + r.next() * 26) / 255})`; const x = r.range(0, 512), y = r.range(0, 320), s = r.range(8, 60); oval(x, y, s, s * .7); c.fill(); }
    c.lineWidth = 7; c.strokeStyle = argb(0x50452A10); oval(420, 70, 46, 46); c.stroke(); fill(0x30201408, 0, 158, 512, 3); fill(0x30201408, 254, 0, 3, 320); c.restore();
    fill(0xB0B8A36C, 40, 0, 84, 30); fill(0xB0B8A36C, 388, 2, 82, 29);
  } else { const g = c.createRadialGradient(256, 160, 0, 256, 160, 250); g.addColorStop(0, argb(0xB8181208)); g.addColorStop(1, argb(0x00181208)); c.fillStyle = g; c.fillRect(0, 0, 512, 320); }
  const size = min(paper ? 36 : 74, 470 / (max(...lines.map(s => s.length)) * .60)); c.font = `bold ${size}px ${MONO}`; c.textAlign = 'center'; c.fillStyle = argb(paper ? 0xE0140E06 : 0xD8DACFA0);
  lines.forEach((s, i) => { c.save(); c.translate(256 + r.range(-3, 3), 160 + (i - (lines.length - 1) / 2) * size * 1.5 + size * .35); c.rotate(r.range(-1.6, 1.6) * Math.PI / 180); c.fillText(s, 0, 0); c.restore(); });
  if (!paper) { c.globalCompositeOperation = 'destination-out'; for (let i = 0; i < 260; i++) { c.fillStyle = `rgba(0,0,0,${r.next() * 200 / 255})`; const x = r.range(0, 512), y = r.range(0, 320), s = r.range(.5, 5); oval(x, y, s, s); c.fill(); } }
  const t = new CanvasTexture(canvas); t.colorSpace = SRGBColorSpace; t.flipY = false; t.anisotropy = 8; return t;
}
