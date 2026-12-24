/**
 * Makes the browser-sized art and sounds in web/ from the Android app's files, which it only reads.
 *   node web/tools/pack.mjs path/to/ffmpeg
 */
import { execFile } from 'node:child_process';
import { readFileSync, writeFileSync, readdirSync, mkdirSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

const web = join(dirname(fileURLToPath(import.meta.url)), '..'), app = join(web, '../android/app/src/main'), ffmpeg = process.argv[2] ?? 'ffmpeg';
const tmp = mkdtempSync(join(tmpdir(), 'yellowroom-')), run = promisify(execFile);
for (const d of ['textures', 'models', 'audio', 'img']) mkdirSync(join(web, d), { recursive: true });
const webp = (from, to, quality, scale) => run(ffmpeg, ['-v', 'error', '-y', '-i', from, ...(scale ? ['-vf', `scale=${scale}:flags=lanczos`] : []), '-c:v', 'libwebp', '-quality', quality, '-compression_level', 6, to].map(String));

async function textures() {
  await Promise.all(readdirSync(join(app, 'assets/textures')).map(f => webp(join(app, 'assets/textures', f), join(web, 'textures', f.replace('.jpg', '.webp')), f.includes('_n') ? 72 : 58)));
}

/** Copies a GLB, turning its pictures into WebP. */
async function model(f) {
  const b = readFileSync(join(app, 'assets/models', f)), len = b.readUInt32LE(12), j = JSON.parse(b.subarray(20, 20 + len)), bin = b.subarray(28 + len);
  const data = j.bufferViews.map(v => bin.subarray(v.byteOffset ?? 0, (v.byteOffset ?? 0) + v.byteLength));
  for (const [i, im] of (j.images ?? []).entries()) {
    const from = join(tmp, `${f}${i}.${im.mimeType.split('/')[1]}`), to = join(tmp, `${f}${i}.webp`);
    writeFileSync(from, data[im.bufferView]); await webp(from, to, 82); const w = readFileSync(to);
    if (w.length < data[im.bufferView].length) { data[im.bufferView] = w; im.mimeType = 'image/webp'; }
  }
  for (const t of j.textures ?? []) if (j.images[t.source].mimeType === 'image/webp') { t.extensions = { EXT_texture_webp: { source: t.source } }; delete t.source; j.extensionsUsed = [...new Set([...(j.extensionsUsed ?? []), 'EXT_texture_webp'])]; j.extensionsRequired = [...new Set([...(j.extensionsRequired ?? []), 'EXT_texture_webp'])]; }
  let at = 0; const parts = [];
  j.bufferViews.forEach((v, i) => { v.byteOffset = at; v.byteLength = data[i].length; const pad = (4 - data[i].length % 4) % 4; parts.push(data[i], Buffer.alloc(pad)); at += data[i].length + pad; });
  j.buffers = [{ byteLength: at }];
  let s = Buffer.from(JSON.stringify(j)); s = Buffer.concat([s, Buffer.alloc((4 - s.length % 4) % 4, 32)]);
  const head = Buffer.alloc(20), mid = Buffer.alloc(8); head.write('glTF'); head.writeUInt32LE(2, 4); head.writeUInt32LE(28 + s.length + at, 8); head.writeUInt32LE(s.length, 12); head.write('JSON', 16); mid.writeUInt32LE(at, 0); mid.write('BIN\0', 4);
  writeFileSync(join(web, 'models', f), Buffer.concat([head, s, mid, ...parts]));
}

/** All sounds in one file: 4-bit IMA ADPCM, which keeps the exact length, so loops stay seamless. See web/js/sound.js for the reader. */
const STEPS = Array.from({ length: 89 }, (_, i) => i).reduce((l, i) => { l.push(i ? Math.min(32767, Math.floor(l[i - 1] * 1.1) + (l[i - 1] < 20 ? 1 : 0)) : 7); return l; }, []);
const MOVE = [-1, -1, -1, -1, 2, 4, 6, 8];
function decodeStep(st, n) { const s = STEPS[st.i]; let d = s >> 3; if (n & 4) d += s; if (n & 2) d += s >> 1; if (n & 1) d += s >> 2; st.p = Math.max(-32768, Math.min(32767, st.p + (n & 8 ? -d : d))); st.i = Math.max(0, Math.min(88, st.i + MOVE[n & 7])); return st; }
function sounds() {
  const list = [], chunks = []; let at = 0, worst = ['', 99];
  for (const f of readdirSync(join(app, 'assets/audio'))) {
    const b = readFileSync(join(app, 'assets/audio', f)), n = (b.length - 44) / 2, out = Buffer.alloc((n + 1) >> 1), pcm = i => b.readInt16LE(44 + i * 2);
    let st = { p: pcm(0), i: 0 }, best = Infinity;                       // start with the step size that suits the first samples
    for (let i = 0; i < 89; i++) { const t = { p: pcm(0), i }; let e = 0; for (let k = 0; k < 64 && k < n; k++) { const v = pcm(k); let m = Infinity, pick; for (let c = 0; c < 16; c++) { const q = decodeStep({ ...t }, c), g = Math.abs(q.p - v); if (g < m) { m = g; pick = q; } } Object.assign(t, pick); e += m * m; } if (e < best) { best = e; st = { p: pcm(0), i }; } }
    const start = { ...st }; let sig = 0, err = 0;
    for (let k = 0; k < n; k++) {
      const v = pcm(k), s = STEPS[st.i]; let d = v - st.p, c = 0; if (d < 0) { c = 8; d = -d; }
      const q = Math.min(7, Math.floor(d * 4 / s)); decodeStep(st, c |= q); out[k >> 1] |= c << (k & 1 ? 4 : 0); sig += v * v; err += (v - st.p) ** 2;
    }
    const snr = 10 * Math.log10(sig / Math.max(1, err)); if (snr < worst[1]) worst = [f, snr];
    list.push([f.replace('.wav', ''), at, n, start.p, start.i]); chunks.push(out); at += out.length;
  }
  const head = Buffer.from(JSON.stringify({ steps: STEPS, list })), n = Buffer.alloc(4); n.writeUInt32LE(head.length);
  writeFileSync(join(web, 'audio/sounds.bin'), Buffer.concat([n, head, ...chunks])); console.log(`sounds: ${list.length}, least faithful ${worst[0]} at ${worst[1].toFixed(1)} dB above its noise`);
}

await Promise.all([textures(), ...readdirSync(join(app, 'assets/models')).map(model), sounds(),
  webp(join(app, 'res/drawable-nodpi/title.png'), join(web, 'img/title.webp'), 88), run(ffmpeg, ['-v', 'error', '-y', '-i', join(web, '../android/dist/store/play-icon-512.png'), '-vf', 'scale=192:192:flags=lanczos', join(web, 'img/icon.png')])]);
rmSync(tmp, { recursive: true });
