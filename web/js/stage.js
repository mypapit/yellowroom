/** Draws the maze. Lights, haze and movement follow android/.../render/Stage.kt. */
import * as THREE from 'three';
import { GLTFLoader } from '../../vendor/GLTFLoader.js';
import { WALK, RUN, clamp, dist } from './core.js';
import { buildMaze, decalGeometry, markText, paint, FLOOR } from './world.js';
import { Post } from './post.js';

const { sin, cos, abs, max, min, PI, random } = Math, HERE = new URL('..', import.meta.url);
const CEILING_LIGHTS = 6, LAMP_LIGHTS = 3, SCREEN_LIGHTS = 2;

/** Picture quality chosen in the settings: smallest and largest share of the full resolution, lights, view distance, edge smoothing. */
export const DETAIL = {
  LOW: { hint: 'Softest picture, no shadows', min: .40, max: .60, lights: 3, see: 20, samples: 0, pixels: 1.0e6, levels: 5 },
  MEDIUM: { hint: 'One shadow, softer picture', min: .55, max: .80, lights: 4, see: 27, samples: 2, pixels: 2.1e6, levels: 6 },
  HIGH: { hint: 'Full shadows and corner shading', min: .60, max: 1, lights: 6, see: 34, samples: 4, pixels: 2.4e6, levels: 6 },
  ULTRA: { hint: 'Sharpest, for strong graphics cards', min: 1, max: 1, lights: 6, see: 44, samples: 4, pixels: 8.3e6, levels: 6 },
};

// Haze that starts 1.5 m away and never quite closes, and lights that cost nothing while they are off.
THREE.ShaderChunk.fog_vertex = '#ifdef USE_FOG\n vFogDepth = length(mvPosition.xyz);\n#endif';
THREE.ShaderChunk.fog_fragment = '#ifdef USE_FOG\n gl_FragColor.rgb = mix(gl_FragColor.rgb, fogColor, min(.97, 1. - exp(-fogDensity * max(0., vFogDepth - 1.5))));\n#endif';
THREE.ShaderChunk.lights_fragment_begin = THREE.ShaderChunk.lights_fragment_begin.replace(/(\t|\s)RE_Direct\( directLight/g, '$1if ( directLight.visible ) RE_Direct( directLight');

class Actor {
  constructor(gltf) {
    this.root = gltf.scene; this.mixer = new THREE.AnimationMixer(this.root); this.clip = this.prev = ''; this.t = this.prevT = 0; this.fade = 1; this.clips = {};
    for (const c of gltf.animations) { const a = this.mixer.clipAction(c); a.play(); a.paused = true; a.setEffectiveWeight(0); this.clips[c.name] = a; }
    this.root.traverse(o => { if (o.isMesh) { o.frustumCulled = false; o.castShadow = o.receiveShadow = true; } });
  }
  /** at, when given, is how far through the clip to be, 0 to 1. */
  animate(name, dt, rate, at) {
    if (name !== this.clip) { this.prev = this.clip; this.prevT = this.t; this.clip = name; this.fade = this.prev ? 0 : 1; if (at === undefined) this.t = 0; }
    const len = this.clips[name].getClip().duration; this.t = at !== undefined ? at * len : name === 'Lunge' ? min(this.t + dt, len) : (this.t + dt * rate) % len; this.fade = min(1, this.fade + dt * 6);
    for (const k in this.clips) { const a = this.clips[k], w = k === name ? this.fade : k === this.prev ? 1 - this.fade : 0; a.setEffectiveWeight(w); a.time = k === name ? this.t : this.prevT; }
    this.mixer.update(0);
  }
}

export class Stage {
  constructor(canvas) {
    const r = this.renderer = new THREE.WebGLRenderer({ canvas, antialias: false, alpha: false, depth: false, stencil: false, powerPreference: 'high-performance' });
    if (!r.extensions.has('EXT_color_buffer_float') && !r.extensions.has('EXT_color_buffer_half_float')) throw new Error('This browser cannot draw the glow');
    r.toneMapping = THREE.NoToneMapping; r.outputColorSpace = THREE.LinearSRGBColorSpace; r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFShadowMap; r.setClearColor(0x000000, 1); r.setPixelRatio(1);
    this.canvas = canvas; this.scene = new THREE.Scene(); this.camera = new THREE.PerspectiveCamera(52, 1, .06, 80); this.post = new Post(r); this.scale = 1; this.slow = 0;
    this.manager = new THREE.LoadingManager(); this.gltf = new GLTFLoader(this.manager); this.images = new THREE.TextureLoader(this.manager); this.models = {}; this.maze = new THREE.Group(); this.scene.add(this.maze);
    this.clock = 0; this.brownout = 0; this.nextBrownout = 14; this.cull = 0; this.eye = null; this.ready = false; this.hums = [0, 1, 2].map(() => ({ x: 0, z: 0, level: 0, sick: false, on: false })); this.keyFor = null; this.keyLevel = 0; this.#reset();
    this.#ambient(); this.#lights(); this.detail = DETAIL.HIGH;
  }
  #reset() { this.placed = []; this.tubes = []; this.screens = []; this.lamps = []; this.leaves = []; this.markMats = []; this.keyFor = null; }

  /** A dim room to reflect: pale ceiling, dark floor, a bright strip where a tube would be. */
  #ambient() {
    const face = f => { const d = new Uint8Array(256); for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) { const v = f === 2 ? (x === 3 || x === 4 ? 210 : 74) : f === 3 ? 16 : 20 + (7 - y) * 7; d.set([v, v * .92, v * .66, 255], (y * 8 + x) * 4); } const t = new THREE.DataTexture(d, 8, 8); t.needsUpdate = true; return t; };
    const cube = new THREE.CubeTexture([0, 1, 2, 3, 4, 5].map(face)); cube.magFilter = cube.minFilter = THREE.LinearFilter; cube.generateMipmaps = false; cube.needsUpdate = true;
    const pm = new THREE.PMREMGenerator(this.renderer); this.scene.environment = pm.fromCubemap(cube).texture; this.scene.environmentIntensity = .55; pm.dispose();
    // The app adds an even light on top of the reflections; this is the part of it that the environment does not already give.
    const h = this.hemi = new THREE.HemisphereLight(0, 0, .55 * PI); h.color.setRGB(.26, .23, .16); h.groundColor.setRGB(.33, .29, .19); this.scene.add(h);
    this.scene.fog = new THREE.FogExp2(0, .05); this.scene.background = new THREE.Color().setRGB(.02, .017, .01);
  }
  #lights() {
    const point = (r, g, b, reach) => { const l = new THREE.PointLight(0xffffff, 0, reach, 2); l.color.setRGB(r, g, b); this.scene.add(l); return l; };
    const spot = (r, g, b, reach, inner, outer) => { const l = new THREE.SpotLight(0xffffff, 0, reach, outer, 1 - inner / outer, 2); l.color.setRGB(r, g, b); l.shadow.mapSize.set(1024, 1024); l.shadow.bias = -.0015; l.shadow.normalBias = .02; l.shadow.camera.near = .08; this.scene.add(l, l.target); return l; };
    this.ceilingLights = Array.from({ length: CEILING_LIGHTS }, () => point(1, .92, .66, 11)); this.lampLights = Array.from({ length: LAMP_LIGHTS }, () => spot(1, .74, .42, 14, .30, .92)); this.screenLights = Array.from({ length: SCREEN_LIGHTS }, () => point(.35, .55, 1, 3.6));
    this.exitLight = point(.25, 1, .42, 7); this.key = spot(1, .94, .72, 7, .5, 1.15);
  }

  quality(name, glow) {
    const d = this.detail = DETAIL[name], high = name === 'HIGH' || name === 'ULTRA'; this.cull = 0; this.scale = d.max; this.slow = 0;
    this.ceilingLights.forEach((l, i) => { l.visible = i < d.lights; }); this.key.castShadow = name !== 'LOW'; this.lampLights[0].castShadow = high;
    this.post.options({ glow, flares: name !== 'LOW', corners: high, levels: d.levels, samples: d.samples }); this.resize(); this.warm = true;
  }
  resize() {
    const w = innerWidth, h = innerHeight, d = this.detail, k = min(devicePixelRatio || 1, 2, Math.sqrt(d.pixels / (w * h))), W = max(2, Math.round(w * k)), H = max(2, Math.round(h * k));
    this.renderer.setSize(W, H, false); this.camera.aspect = w / h; this.camera.updateProjectionMatrix(); const a = max(2, Math.round(W * this.scale)), b = max(2, Math.round(H * this.scale)); if (a !== this.post.w || b !== this.post.h || !this.post.main) this.post.size(a, b);
  }
  /** Lowers the drawing size when pictures come too slowly. */
  pace(real) {
    this.slow = clamp(this.slow + (real > 1 / 42 ? real : -real * .5), 0, 2); if (this.slow < 1.2 || this.scale <= this.detail.min) return;
    this.slow = 0; this.scale = max(this.detail.min, this.scale * .85); this.resize();
  }

  /** Things every maze needs. */
  async start() {
    const tex = async (n, color) => { const t = await this.images.loadAsync(new URL(`textures/${n}.webp`, HERE).href); t.flipY = false; t.wrapS = t.wrapT = THREE.RepeatWrapping; t.anisotropy = 8; if (color) t.colorSpace = THREE.SRGBColorSpace; return t; };
    const names = ['wall_a', 'wall_b', 'wall_hall', 'tile', 'floor', 'ceiling'], [maps, normals, worker, pocong] = await Promise.all([Promise.all(names.map(n => tex(`${n}_c`, true))), Promise.all(names.map(n => tex(`${n}_n`))), this.#model('worker'), this.#model('pocong')]);
    // No tangents, so the up direction of the bumps is flipped, as GLTFLoader does.
    const mat = (i, tint, roughness, bumps = true) => { const m = new THREE.MeshStandardMaterial({ map: maps[i], normalMap: bumps ? normals[i] : null, vertexColors: true, roughness, metalness: 0 }); m.normalScale.set(1, -1); this.#tint(m, tint); return m; };
    this.surfaces = [mat(0, 0xFFFFFF, .93), mat(1, 0xFFFFFF, .93), mat(2, 0xFFFFFF, .93), mat(3, 0xFFFFFF, .32), mat(4, 0xF0E8D8, .97), mat(5, 0xFFFFFF, .97), mat(4, 0x9A7A50, .7, false)];
    [...maps, ...normals].forEach(t => this.renderer.initTexture(t)); this.player = new Actor(worker); this.ghost = new Actor(pocong); this.scene.add(this.player.root, this.ghost.root);
  }
  #tint(m, c) { const l = v => (v / 255) ** 2.2; m.color.setRGB(l(c >> 16 & 255), l(c >> 8 & 255), l(c & 255)); }
  #model(n) { return this.models[n] ??= this.gltf.loadAsync(new URL(`models/${n}.glb`, HERE).href).catch(e => { delete this.models[n]; throw e; }); }

  /** Builds a maze and gets every shader ready before it is shown. */
  async load(maze, dressing) {
    this.ready = false; const need = [...new Set([...dressing.items.map(i => i.prop), 'fluorescent'])], got = await Promise.all(need.map(n => this.#model(n)));
    this.maze.traverse(o => { if (o.userData.own) { o.geometry.dispose(); o.material.map?.dispose(); } if (o.userData.world) o.geometry.dispose(); o.userData.mats?.forEach(m => m.dispose()); }); this.maze.clear(); this.#reset();
    const g = 1 - (maze.spec.number - 1) * .045; this.scene.fog.color.setRGB(.105 * g * .55, .088 * g * .55, .046 * g * .55); this.scene.fog.density = .05 / g; [0, 1, 2, 5].forEach(i => this.#tint(this.surfaces[i], maze.spec.tint));
    for (const { surface, geometry } of buildMaze(maze)) { const o = new THREE.Mesh(geometry, this.surfaces[surface]); o.receiveShadow = true; o.castShadow = surface !== FLOOR && surface !== 5; o.userData.world = true; this.maze.add(o); }
    const decal = (k, wide, high, map) => { const m = new THREE.MeshStandardMaterial({ map, roughness: .9, metalness: 0, transparent: true, depthWrite: false }), o = new THREE.Mesh(decalGeometry(k, wide, high), m); o.receiveShadow = true; o.userData.own = true; this.maze.add(o); return m; };
    dressing.stencils.forEach((s, i) => decal(s, 1.15, .72, paint(s.lines, false, i + 50))); this.markMats = maze.marks.map((k, i) => decal({ ...k, y: 1.68 }, 1.7, 1.06, paint(markText(i, maze.marks.length), true, i + 1)));
    need.forEach((prop, n) => {
      const at = prop === 'fluorescent' ? dressing.fixtures : dressing.items.filter(i => i.prop === prop);
      at.forEach((it, i) => {
        const o = got[n].scene.clone(); o.position.set(it.x, it.y, it.z); o.rotation.y = it.yaw; o.scale.setScalar(it.scale ?? 1); const mats = o.userData.mats = [], own = {};
        o.traverse(q => { if (!q.isMesh) return; q.receiveShadow = true; q.castShadow = !['lamp', 'fluorescent', 'puddle', 'peeling_wallpaper'].includes(prop); if (/^(MAT_TUBE|LampBulb|LampInner|Screen|Led)/.test(q.material.name)) { q.material = own[q.material.name] ??= q.material.clone(); if (!mats.includes(q.material)) mats.push(q.material); } else if (q.material.name === 'MAT_EXITGLOW') q.material.emissiveIntensity = 3; });
        const mat = s => mats.find(m => m.name.startsWith(s)); o.visible = true; this.maze.add(o); this.placed.push({ o, x: it.x, z: it.z });
        if (prop === 'fluorescent') this.tubes.push({ f: it, mat: mat('MAT_TUBE'), level: 1 }); else if (prop === 'lamp') this.lamps.push({ item: it, bulb: mat('LampBulb'), inner: mat('LampInner'), phase: i * 7.3, level: 1 });
        else if (prop.startsWith('crt')) this.screens.push({ item: it, glass: mat('Screen'), phase: i * 3.1 + it.x, level: 0 });
      });
    });
    this.maze.traverse(o => { if (!o.isMesh) return; o.updateWorldMatrix(true, false); o.matrixWorldAutoUpdate = true; }); this.cull = 0;
    this.player.root.visible = this.ghost.root.visible = true; await this.renderer.compileAsync(this.scene, this.camera); this.ready = this.warm = true;
  }
  /** Connects door models to the running game, matched by position. */
  bind(g) { this.leaves = []; for (const d of g.doors) for (const p of this.placed) if (p.x === d.door.x && p.z === d.door.z) p.o.traverse(o => { if (o.name === 'Leaf') this.leaves.push([d, o]); }); this.markMats.forEach(m => m.color.setRGB(1, 1, 1)); }

  frame(dt, g) {
    if (!g || !this.ready) return;
    this.clock += dt; this.cull -= dt; if (this.cull <= 0) { this.cull = .2; for (const p of this.placed) p.o.visible = dist(p.x, p.z, g.x, g.z) < this.detail.see; }
    const caught = g.mode === 'CAUGHT', { player, ghost, eye, camera } = this, q = g.pocong; player.root.visible = !caught && (!eye || eye.length > 6); ghost.root.visible = q.active;
    player.root.position.set(g.x, 0, g.z); player.root.rotation.y = g.bodyYaw + PI;
    if (g.gait === 'IDLE') player.animate('Idle', dt, 1); else if (g.gait === 'WALK') player.animate('Walk', dt, max(.5, g.speed / WALK) * 1.15); else player.animate('Run', dt, g.speed / RUN);
    if (q.active) { ghost.root.position.set(q.x, 0, q.z); ghost.root.rotation.y = q.yaw; if (caught) ghost.animate('Lunge', dt, 1); else ghost.animate('Hop', dt, 1, q.hop); }
    for (const [d, o] of this.leaves) { o.position.set(-.59, 0, 0); o.rotation.set(0, -d.open * 1.45, 0); }
    this.markMats.forEach((m, i) => { if (g.found[i]) m.color.setRGB(.28, .25, .20); });
    this.#shine(dt, g); const c = eye ?? [...g.cam, ...g.look]; camera.position.set(c[0], c[1], c[2]); camera.up.set(eye ? 0 : sin(this.clock * 1.1) * .0025, 1, 0); camera.lookAt(c[3], c[4], c[5]);
    if (!this.warm) { this.post.render(this.scene, camera, [g.yaw, g.pitch], this.clock); return; }
    // Once after loading or a change of detail: draw everything, so that nothing has to be prepared in the middle of a chase.
    this.warm = false; this.cull = 0; const hidden = [], { root } = ghost; if (!q.active) root.position.y = -40; root.visible = player.root.visible = true;
    this.maze.traverse(o => { if (!o.visible) { o.visible = true; hidden.push(o); } if (o.isMesh) o.frustumCulled = false; }); this.post.render(this.scene, camera, [g.yaw, g.pitch], this.clock);
    this.maze.traverse(o => { if (o.isMesh) o.frustumCulled = true; }); hidden.forEach(o => { o.visible = false; });
  }

  #shine(dt, g) {
    const { detail: D, clock } = this, by = (x, z) => dist(x, z, g.x, g.z);
    if ((this.nextBrownout -= dt) <= 0) { this.brownout = .6 + .4 * random(); this.nextBrownout = 16 + 22 * random(); }
    this.brownout = max(0, this.brownout - dt * 1.1); const fear = g.pocong.active ? clamp((15 - g.threat) / 15, 0, 1) : 0;
    const near = this.tubes.filter(t => abs(t.f.x - g.x) < D.see && abs(t.f.z - g.z) < D.see); for (const t of near) t.d = by(t.f.x, t.f.z); near.sort((a, b) => a.d - b.d);
    near.forEach((t, i) => {
      const f = t.f, s = clock + f.phase, before = t.level; let v = f.dead ? (sin(s * 1.7) * sin(s * .61) > .93 && sin(s * 53) > 0 ? .55 : .015) : f.sick ? (sin(s * 2.3) + sin(s * 3.7) + sin(s * .7) > 1.1 ? (sin(s * 47) > -.1 ? .95 : .12) : .88) : .96 + .04 * sin(s * 13);
      v *= 1 - this.brownout * (.55 + .45 * abs(sin(s * 41))); v *= 1 - fear * .75 * (sin(s * 27) + sin(s * 11) > .4 ? 1 : .35); t.level = v; t.mat.emissive.setRGB(v * 3.6, v * 3.5, v * 2.5);
      if (i < 3) Object.assign(this.hums[i], { x: f.x, z: f.z, level: v, sick: f.sick || f.dead, on: true });
      if (i < D.lights) {                                    // fade the furthest ones so that swapping lights never pops
        const fade = near.length > D.lights ? clamp((near[D.lights].d - t.d) / 2.5, 0, 1) : 1, l = this.ceilingLights[i]; l.position.set(f.x, f.y - .28, f.z); l.intensity = v * 4 * fade * (f.y > 4 ? 1.7 : 1);
        if (i < 3 && abs(v - before) > .45) this.onFlicker?.(f.x, f.z);
      }
    });
    for (let i = near.length; i < CEILING_LIGHTS; i++) this.ceilingLights[i].intensity = 0; for (let i = near.length; i < 3; i++) this.hums[i].on = false;
    // One overhead spot casts body shadows from the closest working tube; it dips to zero before moving on.
    const want = near.find(t => !t.f.dead) ?? null, { key } = this; if (want !== this.keyFor) { this.keyLevel -= dt * 4; if (this.keyLevel <= 0) { this.keyLevel = 0; this.keyFor = want; } } else this.keyLevel = min(1, this.keyLevel + dt * 4);
    const k = this.keyFor; if (k) { key.position.set(k.f.x, k.f.y - .2, k.f.z); key.target.position.set(k.f.x, 0, k.f.z + .001); key.intensity = k.level * this.keyLevel * 5; } else key.intensity = 0;

    for (const l of this.lamps) l.d = by(l.item.x, l.item.z); this.lamps.sort((a, b) => a.d - b.d);
    this.lamps.forEach((l, i) => {
      const s = clock + l.phase, { x, z, yaw } = l.item, v = l.level = (sin(s * 1.3) * sin(s * .37) > .80 && sin(s * 61) > 0 ? .25 : 1) * (1 - this.brownout * .5), o = this.lampLights[i]; if (l.d > D.see) { if (o) o.intensity = 0; return; }
      l.bulb.emissive.setRGB(v, v * .76, v * .42); l.bulb.emissiveIntensity = 260; l.inner.emissive.setRGB(v * .8, v * .8 * .76, v * .8 * .42); l.inner.emissiveIntensity = 12;
      if (o) { const sy = sin(yaw), cy = cos(yaw); o.position.set(x + sy * .10, .17, z + cy * .10); this.#aim(o, sy * cos(.42), sin(.42), cy * cos(.42)); o.intensity = v * 13; }
    });
    for (const c of this.screens) c.d = by(c.item.x, c.item.z); this.screens.sort((a, b) => a.d - b.d);
    this.screens.forEach((c, i) => {
      const s = clock + c.phase, { x, y, z, yaw, prop } = c.item, drop = sin(s * .9) * sin(s * 2.1) > .86 ? (sin(s * 67) > .1 ? 1.5 : .08) : 1; c.level = (.86 + .14 * sin(s * 46)) * drop; c.glass?.emissive.setScalar(c.level * 1.9); const o = this.screenLights[i]; if (!o) return;
      if (prop === 'crt_bsod') o.color.setRGB(.10, .16, 1); else if (prop === 'crt_term') o.color.setRGB(.2, 1, .35); else o.color.setRGB(.35, .8, .8); o.position.set(x + sin(yaw) * .42, y + .3, z + cos(yaw) * .42); o.intensity = c.level * (prop === 'crt_term' ? .5 : 1.1);
    });
    for (let i = this.lamps.length; i < LAMP_LIGHTS; i++) this.lampLights[i].intensity = 0; for (let i = this.screens.length; i < SCREEN_LIGHTS; i++) this.screenLights[i].intensity = 0;
    const e = g.exit.door; this.exitLight.position.set(e.x - e.dir.dx * .6, 2.55, e.z - e.dir.dz * .6); this.exitLight.intensity = (g.exitUnlocked ? 3.4 : 1.1) * (.9 + .1 * sin(clock * 9));
    if (g.mode === 'CAUGHT') { const q = g.pocong, o = this.lampLights[0], sx = sin(q.yaw), sz = cos(q.yaw); o.position.set(q.x + sx * 1.15, .95, q.z + sz * 1.15); this.#aim(o, -sx * .8, .6, -sz * .8); o.intensity = sin(clock * 60) > -.2 ? 8 : 1.5; }
  }
  #aim(l, x, y, z) { l.target.position.set(l.position.x + x, l.position.y + y, l.position.z + z); }
}
