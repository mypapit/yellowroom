/** Glow, lens flare, vignette and colour grading, set up like the app's renderer. */
import { DataTexture, HalfFloatType, LinearFilter, Mesh, OrthographicCamera, PlaneGeometry, RawShaderMaterial, RGBAFormat, Scene, Vector2, WebGLRenderTarget, GLSL3, NoBlending, AdditiveBlending, DepthTexture, UnsignedIntType } from 'three';

const VERT = 'in vec3 position; out vec2 uv; void main() { uv = position.xy * .5 + .5; gl_Position = vec4(position.xy, 0., 1.); }';
const HEAD = 'precision highp float; precision highp sampler2D; in vec2 uv; out vec4 o;';

/** 13-tap box; the first pass keeps only what is brighter than 1. */
const DOWN = `${HEAD} uniform sampler2D map; uniform vec2 px; uniform bool first;
vec3 t(float x, float y) { vec3 c = textureLod(map, uv + vec2(x, y) * px, 0.).rgb; if (!first) return c; c = min(c, vec3(600.)); float m = max(c.r, max(c.g, c.b)); return c * max(0., m - 1.) / max(m, 1e-4) / (1. + m / 600.); }
void main() {
  vec3 c = (t(-1., -1.) + t(1., -1.) + t(-1., 1.) + t(1., 1.)) * .125 + t(0., 0.) * .125;
  c += (t(-2., -2.) + t(2., -2.) + t(-2., 2.) + t(2., 2.)) * .03125 + (t(0., -2.) + t(-2., 0.) + t(2., 0.) + t(0., 2.)) * .0625; o = vec4(c, 1.);
}`;
const UP = `${HEAD} uniform sampler2D map; uniform vec2 px;
vec3 t(float x, float y) { return textureLod(map, uv + vec2(x, y) * px, 0.).rgb; }
void main() { o = vec4((t(-1., -1.) + t(1., -1.) + t(-1., 1.) + t(1., 1.) + 2. * (t(0., -1.) + t(-1., 0.) + t(1., 0.) + t(0., 1.)) + 4. * t(0., 0.)) / 16., 1.); }`;
/** Ghosts and a halo from the brightest spots, with a starburst across the halo. */
const FLARE = `${HEAD} uniform sampler2D map; uniform float aspect; uniform vec2 view;
vec3 pick(vec2 p, float limit) { vec2 d = (p - .5) * .006; vec3 c = vec3(textureLod(map, p + d, 0.).r, textureLod(map, p, 0.).g, textureLod(map, p - d, 0.).b); return max(c - limit, 0.); }
float inside(vec2 p) { vec2 e = smoothstep(vec2(0.), vec2(.08), p) * smoothstep(vec2(0.), vec2(.08), 1. - p); return e.x * e.y; }
void main() {
  vec2 q = 1. - uv, g = (.5 - q) * .52; vec3 c = vec3(0.);
  for (int i = 0; i < 5; i++) { vec2 p = q + g * float(i); float w = 1. - smoothstep(0., .75, distance(p, vec2(.5))); c += pick(p, 6.) * w * w * inside(p) * mix(vec3(1., .8, .55), vec3(.55, .9, .8), float(i) / 4.); }
  vec2 v = (.5 - q) * vec2(aspect, 1.), n = normalize(v + 1e-5) / vec2(aspect, 1.) * .38; float a = atan(v.y, v.x);
  float ring = smoothstep(.08, 0., abs(length(v) - .38)), ray = .55 + .45 * sin(a * 23. + view.x * 9.) * sin(a * 37. - view.y * 7.);
  c += pick(q + n, 5.) * inside(q + n) * ring * ray; o = vec4(c, 1.);
}`;
/** Corner shading from depth, at half size. */
const SHADE = `${HEAD} uniform sampler2D depth; uniform vec2 lens; uniform vec2 px;
float z(vec2 p) { float d = textureLod(depth, p, 0.).r; return .06 * 80. / (80. - d * (80. - .06)); }
vec3 at(vec2 p) { return vec3((p * 2. - 1.) * lens, 1.) * z(p); }
float noise(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(.06711056, .00583715)))); }
void main() {
  vec3 c = at(uv); if (c.z > 30.) { o = vec4(1.); return; }
  vec3 l = c - at(uv - vec2(px.x, 0.)), r = at(uv + vec2(px.x, 0.)) - c, d = c - at(uv - vec2(0., px.y)), u = at(uv + vec2(0., px.y)) - c;
  vec3 n = normalize(cross(abs(u.z) < abs(d.z) ? u : d, abs(l.z) < abs(r.z) ? l : r)); float s = 0., turn = noise(gl_FragCoord.xy) * 6.2832;
  for (int i = 0; i < 10; i++) { float k = (float(i) + .5) / 10., a = float(i) * 2.4 + turn; vec2 p = uv + vec2(cos(a), sin(a)) * sqrt(k) * .35 / c.z / lens * .5; vec3 v = at(p) - c; float q = dot(v, v); s += max(0., dot(v, n) - .012 * c.z) / (q + .01) * max(0., 1. - q / .1225) * .35; }
  o = vec4(vec3(pow(clamp(1. - s * 1.1 * 2. / 10., 0., 1.), 1.2)), 1.);
}`;
const FINAL = `${HEAD} uniform sampler2D map, bloom, flare, shade; uniform vec2 px; uniform float glow, glare, corners, time;
const vec3 L = vec3(.2126, .7152, .0722);
vec3 fit(vec3 v) { vec3 a = v * (v + .0245786) - .000090537, b = v * (.983729 * v + .4329510) + .238081; return a / b; }
vec3 aces(vec3 c) {
  c = mat3(.59719, .07600, .02840, .35458, .90834, .13383, .04823, .01566, .83777) * (c / .6);
  return clamp(mat3(1.60475, -.10208, -.00327, -.53108, 1.10813, -.07276, -.07367, -.00605, 1.07602) * fit(c), 0., 1.);
}
void main() {
  vec3 c = texture(map, uv).rgb;
  if (corners > 0.) { float s = 0.; for (int i = 0; i < 4; i++) s += texture(shade, uv + (vec2(i & 1, i >> 1) * 2. - 1.) * px).r; float lum = dot(c, L); c *= mix(1., s * .25, corners * (1. - smoothstep(.5, 1.5, lum))); }
  c += texture(bloom, uv).rgb * glow + texture(flare, uv).rgb * glare;
  vec2 d = pow(clamp(abs(uv - .5) * 1.524, 0., 1.), vec2(2.21)); c *= pow(clamp(1. - dot(d, d), 0., 1.), 3.75);
  c *= exp2(.35); float y = dot(c, L), lo = 1. - smoothstep(0., .33, y), hi = smoothstep(.55, 1., y);
  c *= vec3(.94, 1., .90) * lo + vec3(1., 1., .97) * (1. - lo - hi) + vec3(1.02, 1., .95) * hi;
  c = .18 * pow(max(c, 0.) / .18, vec3(1.08)); c = max(vec3(0.), mix(vec3(dot(c, L)), c, .90)); c = aces(c);
  c = mix(c * 12.92, 1.055 * pow(c, vec3(1. / 2.4)) - .055, step(.0031308, c));
  float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy + time, vec2(.06711056, .00583715)))); o = vec4(c + (n - .5) / 255., 1.);
}`;

export class Post {
  constructor(renderer) {
    this.r = renderer; this.scene = new Scene(); this.cam = new OrthographicCamera(-1, 1, 1, -1, 0, 1); this.quad = new Mesh(new PlaneGeometry(2, 2)); this.quad.frustumCulled = false; this.scene.add(this.quad);
    const make = (fragmentShader, uniforms, blending = NoBlending) => new RawShaderMaterial({ glslVersion: GLSL3, vertexShader: VERT, fragmentShader, uniforms: Object.fromEntries(Object.entries(uniforms).map(([k, value]) => [k, { value }])), depthTest: false, depthWrite: false, blending, transparent: blending !== NoBlending });
    this.black = new DataTexture(new Uint8Array([0, 0, 0, 255]), 1, 1); this.black.needsUpdate = true;
    this.down = make(DOWN, { map: null, px: new Vector2(), first: false }); this.up = make(UP, { map: null, px: new Vector2() }, AdditiveBlending); this.flare = make(FLARE, { map: null, aspect: 1, view: new Vector2() });
    this.shade = make(SHADE, { depth: null, lens: new Vector2(), px: new Vector2() }); this.final = make(FINAL, { map: null, bloom: null, flare: null, shade: null, px: new Vector2(), glow: 0, glare: 0, corners: 0, time: 0 });
    this.mips = []; this.levels = 6; this.samples = 4; this.glow = true; this.flares = true; this.corners = true;
  }
  #target(w, h, more = {}) { return new WebGLRenderTarget(Math.max(1, Math.round(w)), Math.max(1, Math.round(h)), { type: HalfFloatType, format: RGBAFormat, minFilter: LinearFilter, magFilter: LinearFilter, depthBuffer: false, ...more }); }
  options(o) { Object.assign(this, o); if (this.main) this.size(this.w, this.h); }
  size(w, h) {
    this.w = w; this.h = h; this.main?.dispose(); this.mips.forEach(m => m.dispose()); this.flareMap?.dispose(); this.shadeMap?.dispose();
    this.main = this.#target(w, h, { depthBuffer: true, samples: this.samples, depthTexture: new DepthTexture(w, h, UnsignedIntType) });
    const k = Math.min(1, 384 / h); this.mips = Array.from({ length: this.levels }, (_, i) => this.#target(w * k / 2 ** i, h * k / 2 ** i)); this.flareMap = this.#target(w * k / 2, h * k / 2); this.shadeMap = this.#target(w / 2, h / 2);
  }
  #pass(m, to) { this.quad.material = m; this.r.setRenderTarget(to); this.r.render(this.scene, this.cam); }
  render(scene, camera, view, time) {
    const { r, main, mips, down, up, final } = this; r.setRenderTarget(main); r.render(scene, camera); const keep = r.shadowMap.autoUpdate; r.shadowMap.autoUpdate = false;
    if (this.glow) {
      let from = main; for (const m of mips) { down.uniforms.map.value = from.texture; down.uniforms.px.value.set(from === main ? .5 / m.width : 1 / from.width, from === main ? .5 / m.height : 1 / from.height); down.uniforms.first.value = from === main; this.#pass(down, m); from = m; }
      if (this.flares) { this.flare.uniforms.map.value = mips[1].texture; this.flare.uniforms.aspect.value = camera.aspect; this.flare.uniforms.view.value.set(view[0], view[1]); this.#pass(this.flare, this.flareMap); }
      r.autoClear = false; for (let i = mips.length - 1; i > 0; i--) { up.uniforms.map.value = mips[i].texture; up.uniforms.px.value.set(1 / mips[i].width, 1 / mips[i].height); this.#pass(up, mips[i - 1]); } r.autoClear = true;
    }
    if (this.corners) { const u = this.shade.uniforms, t = Math.tan(camera.fov * Math.PI / 360); u.depth.value = main.depthTexture; u.lens.value.set(t * camera.aspect, t); u.px.value.set(1 / main.width, 1 / main.height); this.#pass(this.shade, this.shadeMap); }
    const u = final.uniforms; u.map.value = main.texture; u.bloom.value = this.glow ? mips[0].texture : this.black; u.flare.value = this.glow && this.flares ? this.flareMap.texture : this.black; u.shade.value = this.corners ? this.shadeMap.texture : this.black;
    u.px.value.set(1 / main.width, 1 / main.height); u.glow.value = .30 / this.levels; u.glare.value = .012; u.corners.value = this.corners ? 1 : 0; u.time.value = Math.floor(time * 60) % 64 * 5.588; this.#pass(final, null); r.shadowMap.autoUpdate = keep;
  }
}
