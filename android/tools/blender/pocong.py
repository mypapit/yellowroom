"""Builds the pocong: shroud mesh, sunken face, ties, 4-bone rig, Idle/Hop/Lunge clips."""
import bpy, sys, os, math
import numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from texlib import *
OUT = os.path.abspath(sys.argv[sys.argv.index('--') + 1]); PREV = os.path.abspath(sys.argv[sys.argv.index('--') + 2])
os.makedirs(PREV, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
rng = np.random.default_rng(7)

# ---------------- textures
N = 1024
y = np.linspace(0, 1, N)[:, None] * np.ones((1, N))          # 0 = head, 1 = feet
weave = 0.5 + 0.25 * np.sin(np.arange(N) * math.pi / 2)[None, :] + 0.25 * np.sin(np.arange(N) * math.pi / 2)[:, None]
stain = spectral(N, N, 2.6, 1); blot = spectral(N, N, 2.0, 2); fine = spectral(N, N, 1.0, 3)
drip = spectral(N, N, 2.0, 4, (9, 1))
folds = spectral(N, N, 2.6, 5, (5, 1), 2)
c = mix(rgb(0xb9b09a), rgb(0x8d8069), stain)
c = mix(c, rgb(0x5d4a31), smooth(0.58, 0.95, blot) * 0.75)
c = mix(c, rgb(0x3b2c1c), smooth(0.62, 0.95, drip) * 0.55)
c = mix(c, rgb(0x2b2118), smooth(0.60, 1.0, y + (blot - .5) * .35) * 0.92)       # grave soil at the feet
seep = np.exp(-(((np.arange(N) / N - .5) / .11) ** 2))[None, :] * smooth(.04, .10, y) * (1 - smooth(.22, .42, y + (drip - .5) * .3))
c = mix(c, rgb(0x2a1710), np.clip(seep, 0, 1) * (0.45 + 0.4 * drip))              # seepage under the face
c = c * (0.80 + 0.30 * folds + 0.10 * weave * 0.6)[..., None] * (0.93 + 0.14 * fine)[..., None]
h = blur(folds, 2) * 9 + fine * 0.18 + weave * 0.12
save_png(PREV + '/shroud_c.png', c); save_png(PREV + '/shroud_n.png', normal_map(h, 1.5))
F = 512
m1 = spectral(F, F, 2.2, 11); m2 = spectral(F, F, 1.4, 12); cr = np.abs(spectral(F, F, 1.9, 13) - .5)
f = mix(rgb(0x8f8a76), rgb(0x5f5c4a), m1); f = mix(f, rgb(0x3d2a1e), smooth(.55, .9, m2) * .75); f = mix(f, rgb(0x150d09), (1 - smooth(0, .03, cr)) * .85)
gx, gy = np.meshgrid(np.linspace(-1, 1, F), np.linspace(1, -1, F)); blob = lambda x, y, a, b: np.exp(-((gx - x) / a) ** 2 - ((gy - y) / b) ** 2)
hol = np.clip(1.5 * (blob(-.32, .17, .24, .19) + blob(.32, .17, .24, .19)) + 1.5 * blob(0, -.50, .24, .24) + .7 * (blob(-.5, -.36, .16, .22) + blob(.5, -.36, .16, .22)) + .8 * (blob(-.05, -.17, .035, .035) + blob(.05, -.17, .035, .035)), 0, 1)
f = mix(f, rgb(0x070403), hol); f = mix(f, rgb(0x1c0f0a), np.clip(blob(0, -.95, .3, .45), 0, 1) * .8)
f = mix(f, rgb(0x120b08), smooth(.72, 1.0, np.sqrt(gx ** 2 + gy ** 2)))
save_png(PREV + '/face_c.png', f); save_png(PREV + '/face_n.png', normal_map(blur(m2, 1.5) * 3 + smooth(0, .05, cr) * 1.2, 1.2))

def material(name, tex=None, nrm=None, rough=0.95, color=(1, 1, 1, 1), emit=None, double=False):
    m = bpy.data.materials.new(name); m.use_nodes = True; m.use_backface_culling = not double
    nt = m.node_tree; b = nt.nodes['Principled BSDF']; b.inputs['Roughness'].default_value = rough
    b.inputs['Base Color'].default_value = color
    if tex:
        t = nt.nodes.new('ShaderNodeTexImage'); t.image = bpy.data.images.load(tex); nt.links.new(t.outputs['Color'], b.inputs['Base Color'])
    if nrm:
        t = nt.nodes.new('ShaderNodeTexImage'); t.image = bpy.data.images.load(nrm); t.image.colorspace_settings.name = 'Non-Color'
        n = nt.nodes.new('ShaderNodeNormalMap'); nt.links.new(t.outputs['Color'], n.inputs['Color']); nt.links.new(n.outputs['Normal'], b.inputs['Normal'])
    if emit: b.inputs['Emission Color'].default_value = emit; b.inputs['Emission Strength'].default_value = 1
    return m
CLOTH = material('Shroud', PREV + '/shroud_c.png', PREV + '/shroud_n.png', double=True)
TIE = material('Tie', rough=.95, color=(.13, .10, .065, 1))
FACE = material('Face', PREV + '/face_c.png', PREV + '/face_n.png', .7)
EYE = material('Eye', rough=.12, color=(.20, .17, .13, 1), emit=(.05, .035, .02, 1))
GLINT = material('Glint', rough=.2, color=(.5, .42, .3, 1), emit=(.9, .55, .30, 1))

def mesh(name, v, faces, uv, mats, midx=None):
    me = bpy.data.meshes.new(name); me.from_pydata([tuple(p) for p in v], [], faces); me.update()
    for m in mats: me.materials.append(m)
    l = me.uv_layers.new(name='UVMap'); vi = np.zeros(len(me.loops), int); me.loops.foreach_get('vertex_index', vi)
    l.data.foreach_set('uv', np.asarray(uv)[vi].ravel())
    if midx is not None: me.polygons.foreach_set('material_index', midx)
    me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    o = bpy.data.objects.new(name, me); bpy.context.collection.objects.link(o); return o

# ---------------- shroud: profile (z, half-width x, half-depth y); ties pinch it
P = np.array([(0.00, .165, .150), (.03, .150, .135), (.09, .085, .080), (.13, .070, .068), (.17, .092, .088), (.30, .125, .115), (.50, .150, .130),
    (.56, .146, .127), (.62, .158, .134), (.80, .188, .140), (.95, .200, .146), (1.02, .196, .143), (1.10, .212, .148), (1.28, .232, .146), (1.36, .222, .138), (1.42, .165, .118),
    (1.46, .108, .102), (1.49, .098, .098), (1.53, .112, .112), (1.60, .134, .138), (1.68, .139, .146), (1.75, .127, .133), (1.80, .092, .098), (1.835, .046, .048),
    (1.855, .036, .036), (1.88, .052, .050), (1.93, .085, .078), (1.965, .098, .088)])
SEG, RINGS = 72, 150
zs = np.interp(np.linspace(0, 1, RINGS), np.linspace(0, 1, 400), np.linspace(P[0, 0], P[-1, 0], 400))
def prof(z, k):
    s = np.interp(z, P[:, 0], P[:, k]); return s
TIES = [(.115, .072), (.56, .15), (1.02, .20), (1.485, .10), (1.85, .037)]
FZ, FH, FW = 1.635, .118, .088                    # face opening centre / half height / half width
wn = spectral(RINGS, SEG, 2.2, 21, (4, 1.0)); wn2 = spectral(RINGS, SEG, 1.6, 22, (1.0, .5))
V, UV = [], []
for i, z in enumerate(zs):
    ax, ay = prof(z, 1), prof(z, 2)
    pinch = max(math.exp(-((z - t) / .055) ** 2) for t, _ in TIES)
    for j in range(SEG + 1):
        a = 2 * math.pi * j / SEG + math.pi / 2     # seam at the back (+Y)
        jj = j % SEG
        r = 1 + (wn[i, jj] - .5) * .13 + (wn2[i, jj] - .5) * .05
        r += pinch * .11 * math.sin(a * 13 + 1.3 * math.sin(z * 9)) + (.10 * math.sin(a * 6 + z * 4) if z > 1.86 or z < .06 else 0)
        # crossed-arm bulge under the cloth
        bul = .020 * math.exp(-((z - 1.17 - .10 * math.cos(a)) / .055) ** 2) * max(0, -math.sin(a))
        x, yy = math.cos(a) * (ax * r + bul), math.sin(a) * (ay * r + bul)
        # overlapping cloth edge spiralling down the front
        d = (math.cos(a) * .9 - (z - .8) * .45); 
        if math.sin(a) < 0: yy -= .012 * (1 / (1 + math.exp(-d * 60))) * (1 if .15 < z < 1.42 else 0)
        V.append((x, yy, z + (.012 * math.sin(a * 5) if i in (0, RINGS - 1) else 0))); UV.append((j / SEG, z / P[-1, 0]))
W = SEG + 1; faces = []
for i in range(RINGS - 1):
    for j in range(SEG):
        q = (i * W + j, i * W + j + 1, (i + 1) * W + j + 1, (i + 1) * W + j)
        c0 = np.mean([V[k] for k in q], axis=0)
        if c0[1] < 0 and (c0[0] / FW) ** 2 + ((c0[2] - FZ) / FH) ** 2 < 1: continue
        faces.append(q)
# snap the ragged opening onto the oval, and roll the hem inwards
for k, p in enumerate(V):
    if p[1] < 0 and abs(p[2] - FZ) < FH * 1.5 and abs(p[0]) < FW * 1.5:
        e = math.hypot(p[0] / FW, (p[2] - FZ) / FH)
        if .84 < e < 1.13:
            s = (1.02 + .03 * math.sin(math.atan2(p[2] - FZ, p[0]) * 7)) / e
            V[k] = (p[0] * s, p[1] - .006, FZ + (p[2] - FZ) * s)
# caps
b0, t0 = len(V), len(V) + 1; V += [(0, 0, .03), (0, 0, 1.90)]; UV += [(.5, 0), (.5, 1)]
for j in range(SEG): faces += [(j + 1, j, b0), ((RINGS - 1) * W + j, (RINGS - 1) * W + j + 1, t0)]
shroud = mesh('Shroud', V, faces, UV, [CLOTH])

# ---------------- ties (twisted cord with loose ends)
def tube(pts, rad, segs=8):
    v, fc = [], []
    pts = np.array(pts)
    for i, p in enumerate(pts):
        d = pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]; d = d / (np.linalg.norm(d) + 1e-9)
        s = np.cross(d, (0, 0, 1) if abs(d[2]) < .9 else (1, 0, 0)); s /= np.linalg.norm(s); u = np.cross(s, d)
        for k in range(segs):
            an = 2 * math.pi * k / segs + i * .5; rr = rad * (1 + .18 * math.sin(3 * an))
            v.append(p + rr * (math.cos(an) * s + math.sin(an) * u))
        if i: fc += [((i - 1) * segs + k, (i - 1) * segs + (k + 1) % segs, i * segs + (k + 1) % segs, i * segs + k) for k in range(segs)]
    return v, fc
tv, tf = [], []
for z, _ in TIES:
    ax, ay = prof(z, 1) * 1.09, prof(z, 2) * 1.09
    for turn in (0, 1):
        ring = [(math.cos(a) * ax, math.sin(a) * ay, z + (turn - .5) * .016 + .008 * math.sin(a * 2 + turn)) for a in np.linspace(0, 2 * math.pi, 41)]
        v, f_ = tube(ring, .0085); o = len(tv); tv += v; tf += [tuple(k + o for k in q) for q in f_]
    for s in (-1, 1):
        L = .10 if z > .2 else .06
        end = [(s * (.008 + .035 * t), -ay - .010 - .012 * math.sin(t * 3), z - L * t * t - .01 * t) for t in np.linspace(0, 1, 9)]
        v, f_ = tube(end, .0065); o = len(tv); tv += v; tf += [tuple(k + o for k in q) for q in f_]
ties = mesh('Ties', tv, tf, np.zeros((len(tv), 2)), [TIE])

# ---------------- face: sunken height field
G = 64; fv, fuv = [], []
g = lambda x, z, cx, cz, sx, sz: math.exp(-((x - cx) / sx) ** 2 - ((z - cz) / sz) ** 2)
def depth(x, z):
    e = 1 - (x / .118) ** 2 - (z / .155) ** 2; d = .112 * math.sqrt(max(e, .02))
    d -= .052 * (g(x, z, -.034, .024, .025, .021) + g(x, z, .034, .024, .025, .021))          # sockets
    d += .010 * (g(x, z, -.034, .052, .030, .010) + g(x, z, .034, .052, .030, .010))          # brow
    d += .024 * g(x, z, 0, -.012, .010, .026) + .008 * g(x, z, 0, -.028, .017, .010)          # nose
    d += .011 * (g(x, z, -.052, -.012, .020, .014) + g(x, z, .052, -.012, .020, .014))        # cheekbones
    d -= .022 * (g(x, z, -.045, -.052, .016, .024) + g(x, z, .045, -.052, .016, .024))        # hollow cheeks
    d -= .046 * g(x, z, 0, -.070, .022, .026)                                                 # open mouth
    d += .010 * g(x, z, 0, -.106, .026, .014)
    return d
for i in range(G + 1):
    for j in range(G + 1):
        x, z = (j / G * 2 - 1) * .108, (i / G * 2 - 1) * .142
        fv.append((x, -depth(x, z) - .018, FZ + z)); fuv.append((j / G, i / G))
ff = [(i * (G + 1) + j, i * (G + 1) + j + 1, (i + 1) * (G + 1) + j + 1, (i + 1) * (G + 1) + j) for i in range(G) for j in range(G)]
face = mesh('Face', fv, ff, fuv, [FACE])
def ball(name, loc, r, mat):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=10, radius=r, location=loc); o = bpy.context.object; o.name = name
    o.data.materials.append(mat); bpy.ops.object.shade_smooth(); bpy.ops.object.transform_apply(location=True, rotation=True, scale=True); return o
parts = [shroud, ties, face]
for s in (-1, 1):
    parts += [ball('Eye', (s * .034, -.060, FZ + .020), .0115, EYE), ball('Glint', (s * .0335, -.0700, FZ + .021), .0022, GLINT)]
tv, tf = [], []                                    # teeth
for row, dz in ((-1, -.050), (1, -.092)):
    for k in range(-3, 4):
        x = k * .0068; o = len(tv); w, hh = .0028, .0055
        y0 = -.098 + abs(k) * .0022
        tv += [(x + sx * w, y0 + sy * .003, FZ + dz + sz * hh) for sx in (-1, 1) for sy in (-1, 1) for sz in (-1, 1)]
        tf += [tuple(o + q for q in t) for t in ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3))]
parts.append(mesh('Teeth', tv, tf, np.zeros((len(tv), 2)), [material('Teeth', rough=.5, color=(.20, .15, .08, 1))]))

# ---------------- join + rig
bpy.ops.object.select_all(action='DESELECT')
for o in parts: o.select_set(True)
bpy.context.view_layer.objects.active = shroud; bpy.ops.object.join(); body = shroud; body.name = 'Pocong'
arm = bpy.data.objects.new('Rig', bpy.data.armatures.new('Rig')); bpy.context.collection.objects.link(arm)
bpy.context.view_layer.objects.active = arm; bpy.ops.object.mode_set(mode='EDIT')
J = [('Root', 0, .30), ('Legs', .30, .95), ('Torso', .95, 1.47), ('Head', 1.47, 1.97)]; prev = None
for n, a, b in J:
    e = arm.data.edit_bones.new(n); e.head = (0, 0, a); e.tail = (0, 0, b); e.parent = prev; prev = e
bpy.ops.object.mode_set(mode='OBJECT')
co = np.zeros(len(body.data.vertices) * 3); body.data.vertices.foreach_get('co', co); zz = co[2::3]
s1, s2, s3 = smooth(.18, .45, zz), smooth(.80, 1.12, zz), smooth(1.42, 1.52, zz)
for (n, _, _), w in zip(J, [1 - s1, s1 * (1 - s2), s2 * (1 - s3), s3]):
    vg = body.vertex_groups.new(name=n)
    for k in np.nonzero(w > .003)[0]: vg.add([int(k)], float(w[k]), 'REPLACE')
body.parent = arm; body.modifiers.new('Armature', 'ARMATURE').object = arm

scn = bpy.context.scene; scn.render.fps = 30
for b in arm.pose.bones: b.rotation_mode = 'XYZ'
D = math.radians
def clip(name, keys):
    arm.animation_data_create(); arm.animation_data.action = bpy.data.actions.new(name)
    for fr, (up, legs, torso, head, roll) in keys.items():
        for bn, rot in (('Root', 0), ('Legs', legs), ('Torso', torso), ('Head', head)):
            pb = arm.pose.bones[bn]; pb.rotation_euler = (D(rot), 0, D(roll) if bn != 'Root' else 0); pb.keyframe_insert('rotation_euler', frame=fr)
        pb = arm.pose.bones['Root']; pb.location = (0, up, 0); pb.keyframe_insert('location', frame=fr)
#        up    legs torso head roll      (+rot = lean forward)
clip('Hop', {0: (0, 9, 11, 12, 0), 5: (-.03, 13, 16, 16, 1), 9: (.10, 2, 3, 4, 1), 13: (.20, -4, -3, -6, 0), 17: (.09, -2, 2, 0, -1), 20: (0, 7, 12, 20, -1), 24: (0, 9, 11, 12, 0)})
clip('Idle', {0: (0, 0, 2, 6, 0), 30: (0, 1, 3, 10, 2), 60: (0, 0, 2, 5, 0), 90: (0, -1, 1, 12, -2), 120: (0, 0, 2, 6, 0)})
clip('Lunge', {0: (0, 0, 0, 14, 0), 4: (0, -6, -8, -12, 0), 9: (.06, 12, 15, -26, 5), 12: (.06, 12, 14, -32, -7), 15: (.06, 12, 15, -26, 7), 18: (.06, 12, 14, -31, -6), 22: (.06, 12, 15, -27, 4), 30: (.06, 13, 16, -30, 0)})
arm.animation_data.action = bpy.data.actions['Idle']
bpy.ops.export_scene.gltf(filepath=OUT, export_format='GLB', export_animation_mode='ACTIONS', export_image_format='JPEG', export_jpeg_quality=88, export_yup=True, export_tangents=False)
print('TRIS', sum(len(p.vertices) - 2 for p in body.data.polygons), 'SIZE', os.path.getsize(OUT))

# ---------------- previews
def aim(o, t):
    from mathutils import Vector
    o.rotation_euler = (Vector(t) - o.location).to_track_quat('-Z', 'Y').to_euler()
def light(loc, e, size, col):
    l = bpy.data.lights.new('L', 'AREA'); l.energy = e; l.size = size; l.color = col; o = bpy.data.objects.new('L', l); o.location = loc; bpy.context.collection.objects.link(o); aim(o, (0, 0, 1.2))
light((.6, -1.2, 3.0), 55, .8, (1, .95, .75)); light((-2, 1, 2), 25, 1, (.8, .85, 1))
scn.world = bpy.data.worlds.new('W'); scn.world.color = (.03, .03, .03)
cam = bpy.data.objects.new('C', bpy.data.cameras.new('C')); bpy.context.collection.objects.link(cam); scn.camera = cam
scn.render.engine = 'BLENDER_EEVEE'; scn.render.resolution_x, scn.render.resolution_y = 500, 750
for n, loc, tgt, fr, act in (('full', (.9, -3.3, 1.4), (0, 0, 1), 0, 'Idle'), ('face', (.12, -.75, 1.66), (0, 0, 1.62), 0, 'Idle'), ('hop', (2.6, -2.2, 1.2), (0, 0, 1), 13, 'Hop')):
    arm.animation_data.action = bpy.data.actions[act]; scn.frame_set(fr); cam.location = loc; aim(cam, tgt); scn.render.filepath = f'{PREV}/{n}.png'; bpy.ops.render.render(write_still=True)
