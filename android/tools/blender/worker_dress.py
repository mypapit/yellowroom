"""Office worker, part 2: collar, cuffs, tie, lanyard, belt, watch, weights, baked cloth textures, walk cycles, export.
Usage: blender -b -P worker_dress.py -- BODY.blend OUT.glb PREVIEW_DIR"""
import bpy, bmesh, sys, math, os, time
import numpy as np
from mathutils import Vector, Matrix, Quaternion
from mathutils.kdtree import KDTree
from mathutils.bvhtree import BVHTree
SRC, OUT, PREV = [os.path.abspath(a) for a in sys.argv[sys.argv.index('--') + 1:][:3]]
bpy.ops.wm.open_mainfile(filepath=SRC); D = bpy.data; C = bpy.context; scn = C.scene
rig = D.objects['Worker']; body = D.objects['Human']; shirt = D.objects['Shirt']; trousers = D.objects['Trousers']; rng = np.random.default_rng(5)
extra = [o for o in D.objects if o.get('part')]                      # hair, eyes, brows, shoes from part 1
B = {b.name: (b.head_local.copy(), b.tail_local.copy()) for b in rig.data.bones}
def active(o):
    for x in C.selected_objects: x.select_set(False)
    o.select_set(True); C.view_layer.objects.active = o
def new(name, verts, faces, mat, uv=None, smooth=True):
    me = D.meshes.new(name); me.from_pydata([tuple(v) for v in verts], [], faces); me.update(); o = D.objects.new(name, me); C.collection.objects.link(o); me.materials.append(mat)
    l = me.uv_layers.new(name='UVMap')
    if uv: 
        for p in me.polygons:
            for i in p.loop_indices: l.data[i].uv = uv[me.loops[i].vertex_index]
    for p in me.polygons: p.use_smooth = smooth
    bm = bmesh.new(); bm.from_mesh(me); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(me); bm.free(); return o
def material(n, c, r=.75, m=0., tex=None, alpha=False):
    k = D.materials.new(n); k.use_nodes = True; b = k.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = (*c, 1); b.inputs['Roughness'].default_value = r; b.inputs['Metallic'].default_value = m
    if tex:
        t = k.node_tree.nodes.new('ShaderNodeTexImage'); t.image = tex; k.node_tree.links.new(t.outputs['Color'], b.inputs['Base Color'])
        if alpha: k.node_tree.links.new(t.outputs['Alpha'], b.inputs['Alpha'])
    return k
def strip(rings, mat, name, closed=False, uv=None):                 # rings: list of equally long point lists
    n = len(rings[0]); v = [p for r in rings for p in r]; f = [(i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j) for i in range(len(rings) - 1) for j in range(n if closed else n - 1)]
    return new(name, v, f, mat, uv or [(j / max(1, n - 1), i / max(1, len(rings) - 1)) for i in range(len(rings)) for j in range(n)])

def tree(o): dg = C.evaluated_depsgraph_get(); return BVHTree.FromObject(o, dg)
ts = tree(shirt); tb = tree(body); tt = tree(trousers)
def front(x, z, lift=.004, t=None, back=False):                     # point on the chest at x, z
    s = 1 if back else -1; h = (t or ts).ray_cast(Vector((x, s * .6, z)), Vector((0, -s, 0)))
    return (h[0] + Vector((0, s * lift, 0))) if h[0] else None
M_SHIRT = material('Shirt', (.62, .60, .54), .82); M_TROUSERS = material('Trousers', (.035, .037, .045), .85); M_TIE = material('Tie', (.20, .022, .022), .55); M_LEATHER = material('Leather', (.018, .013, .010), .42); M_METAL = material('Metal', (.62, .58, .48), .3, 1); M_BAND = material('Lanyard', (.02, .05, .16), .7); M_BUTTON = material('Button', (.62, .60, .52), .35)
for o, m in ((shirt, M_SHIRT), (trousers, M_TROUSERS)): o.data.materials.clear(); o.data.materials.append(m)
parts = []

# ---- shirt cuffs: the sleeve end folded back on itself twice
neck = B['neck_01'][0] + Vector((0, 0, .028)); nax = Vector((0, -.42, .9)).normalized()
def ring(points, c, ax, n, front_dir):                              # radius by angle around an axis, smoothed
    u = (front_dir - ax * front_dir.dot(ax)).normalized(); w = ax.cross(u); a = np.array([math.atan2((p - c).dot(w), (p - c).dot(u)) for p in points]); r = np.array([((p - c) - ax * (p - c).dot(ax)).length for p in points])
    out = []
    for k in range(n):
        t = 2 * math.pi * k / n; d = np.abs((a - t + math.pi) % (2 * math.pi) - math.pi); g = np.exp(-(d / .30) ** 2) + 1e-6; out.append((t, float((r * g).sum() / g.sum())))
    return u, w, out
bv = [v.co for v in shirt.data.vertices]
for s, sx in (('l', 1), ('r', -1)):
    a, e = B[f'upperarm_{s}'][0], B[f'lowerarm_{s}'][0]; ax = (e - a).normalized(); c = a.lerp(e, .90)
    pts = [p for p in bv if p.x * sx > .15 and -.05 < (p - c).dot(ax) < .02 and ((p - c) - ax * (p - c).dot(ax)).length < .078]; cc = sum(pts, Vector()) / len(pts); cc = c + (cc - c) - ax * (cc - c).dot(ax); u, w, rr = ring(pts, cc, ax, 28, Vector((0, -1, 0)))
    prof = [(.004, -.004), (.018, -.001), (.021, .005), (.016, .0125), (-.012, .0135), (-.030, .012), (-.036, .008), (-.034, .001)]
    parts.append(strip([[cc + ax * h + (u * math.cos(t) + w * math.sin(t)) * (r + o + .0022 * math.sin(3 * t + sx) + .0015 * math.sin(7 * t + h * 90)) for t, r in rr] for h, o in prof], M_SHIRT, 'Cuff_' + s, True))
# ---- collar, top button open
pts = [p for p in bv if abs(p.x) < .13 and -.03 < (p - neck).dot(nax) < .012]; cc = sum(pts, Vector()) / len(pts); u, w, rr = ring(pts, cc, nax, 72, Vector((0, -1, 0)))
rows = []
for h, o, leaf in ((-.012, .000, 0), (.006, .001, 0), (.020, -.006, 0), (.031, -.008, 0), (.034, -.005, 0), (.030, .001, 0), (.0, .011, .5), (0, .017, 1)):
    row = []
    for k in range(61):
        t = math.radians(17 + (360 - 34) * k / 60); r = np.interp(t, [q[0] for q in rr] + [2 * math.pi], [q[1] for q in rr] + [rr[0][1]]); fr = max(0, math.cos(t)); drop = (.012 + .036 * fr ** 3 + .006) * leaf if leaf else 0; hh = h if not leaf else .026 - .045 * leaf - drop * .9
        spread = .012 * fr * leaf; p = cc + nax * (hh - .010 * max(0, fr - .6)) + (u * math.cos(t + (.10 * leaf * fr * (1 if t < math.pi else -1))) + w * math.sin(t + (.10 * leaf * fr * (1 if t < math.pi else -1)))) * (r + o + spread)
        row.append(p)
    rows.append(row)
collar = strip(rows, M_SHIRT, 'Collar'); 
for v in collar.data.vertices:                                      # leaf lies on the shirt, never in it
    n = ts.find_nearest(v.co)
    if n[0] and (v.co - n[0]).dot(n[1]) < .005 and v.index >= 61 * 5: v.co = n[0] + n[1] * .006
cv = collar.data.vertices
for _ in range(6):                                                   # and has no dents
    q = [v.co.copy() for v in cv]
    for i in range(61 * 5, 61 * 8):
        k = i % 61
        if 0 < k < 60: cv[i].co = q[i] * .5 + (q[i - 1] + q[i + 1]) * .25
parts.append(collar)
# ---- loosened tie
knot = front(.004, neck.z - .052, .016); wz = B['spine_01'][0].z - .035
prof = [(.0, .017, .010), (.012, .022, .015), (.028, .019, .014), (.043, .0135, .010)]
parts.append(strip([[knot + Vector((x * math.cos(q) , -y * math.sin(q), .012 - h)) for q in np.linspace(0, 2 * math.pi, 14, endpoint=False)] for h, x, y in prof], M_TIE, 'Knot', True))
def ribbon(path, widths, mat, name, thick=.0035, lift=.006, cols=5, twist=None):   # follows the chest; path = (x, z)
    rs = []; keep = None
    for i, ((x, z), wd) in enumerate(zip(path, widths)):
        a = path[max(0, i - 1)]; b = path[min(len(path) - 1, i + 1)]; d = Vector((b[0] - a[0], b[1] - a[1])).normalized(); nx, nz = -d.y, d.x; row = []
        ys = [front(x + nx * wd * k, z + nz * wd * k, lift) for k in np.linspace(-.5, .5, cols)]; ok = [p.y for p in ys if p]; y0 = min(ok) if ok else keep if keep is not None else next(p.y for q in path[i:] for p in [front(*q, lift)] if p); keep = y0
        for k, p in zip(np.linspace(-.5, .5, cols), ys): yy = (p.y * .45 + y0 * .55) if p else y0; row.append(Vector((x + nx * wd * k, yy - .0015 * math.cos(k * math.pi) , z + nz * wd * k)))
        rs.append(row)
    for _ in range(3): 
        for j in range(cols):
            q = [r[j].y for r in rs]; 
            for i in range(1, len(rs) - 1): rs[i][j].y = min(rs[i][j].y, (q[i - 1] + q[i] + q[i + 1]) / 3)
    back = [[p + Vector((0, thick, 0)) for p in reversed(r)] for r in rs]; return strip([r + b for r, b in zip(rs, back)], mat, name, True)
kz = knot.z - .030; zs = np.linspace(kz, wz, 26); bl = []
for z in zs: q = (kz - z) / (kz - wz); bl.append((.004 + .020 * q ** 1.4 + .003 * math.sin(q * 7), z))
wd = [.024 + .058 * min(1, (kz - z) / (kz - wz) * 1.15) for z in zs]; end = bl[-1]; bl += [(end[0] + .001, end[1] - .018), (end[0] + .001, end[1] - .040)]; wd += [.046, .006]
parts.append(ribbon(bl, wd, M_TIE, 'Tie', lift=.010))
for sx in (1, -1):                                                   # the band, running up under the collar
    p0 = knot + Vector((sx * .006, .002, .008)); p1 = knot + Vector((sx * .034, .022, .040))
    m = p0.lerp(p1, .5) + Vector((0, -.012, -.004)); side = Vector((0, .15, 1)); parts.append(strip([[p + side * k * .008 for k in (-1, 0, 1)] for p in (p0, p0.lerp(m, .5) + Vector((0, -.003, 0)), m, m.lerp(p1, .5), p1)], M_TIE, f'TieBand{sx}'))
# ---- buttons
for i, z in enumerate(np.linspace(neck.z - .030, wz + .05, 7)):
    p = front(0, z, .0025)
    if p: parts.append(strip([[p + Vector((math.cos(q) * r, -d, math.sin(q) * r)) for q in np.linspace(0, 2 * math.pi, 10, endpoint=False)] for r, d in ((.0055, -.002), (.0055, .0008), (.0042, .0014), (.0, .0008))], M_BUTTON, f'Button{i}', True))
# ---- lanyard with a staff card
lz = 1.115; card = front(-.020, lz - .06, .014)
for sx in (1, -1):
    path = []; 
    for q in np.linspace(0, 1, 18): path.append((sx * .074 * (1 - q) ** .85 + -.020 * q + sx * .004 * q, neck.z - .022 - (neck.z - .022 - lz) * q))
    parts.append(ribbon(path, [.012] * 18, M_BAND, f'Lanyard{sx}', .0015, .011 if sx > 0 else .013, 3))
im = D.images.new('card', 160, 256); px = np.ones((256, 160, 4), np.float32); px[..., :3] = (.80, .78, .70); px[200:, :, :3] = (.62, .47, .10); px[196:200, :, :3] = .08
yy, xx = np.mgrid[0:256, 0:160]; px[92:186, 44:116, :3] = (.42, .46, .50); head = ((xx - 80) / 17) ** 2 + ((yy - 150) / 22) ** 2 < 1; px[head, :3] = (.45, .28, .18); px[(((xx - 80) / 18) ** 2 + ((yy - 163) / 14) ** 2 < 1) & (yy > 158), :3] = .03; sh = (((xx - 80) / 33) ** 2 + ((yy - 90) / 38) ** 2 < 1) & (yy >= 92) & (yy < 128) & ~head; px[sh, :3] = (.72, .72, .70)
for r, l in ((70, 100), (54, 76), (38, 88)): px[r:r + 7, 80 - l // 2:80 + l // 2, :3] = .12
px[10:26, 24:136, :3] = np.where((rng.random(112) > .5)[None, :, None], .08, .8); px[212:240, 20:140, :3] = np.where((np.arange(120) // 9 % 2 == 0)[None, :, None] & (np.arange(28)[:, None, None] > 6), .1, px[212:240, 20:140, :3])
px[..., :3] *= (.86 + .14 * rng.random((256, 160, 1))); im.pixels = px.ravel(); im.pack()
M_CARD = material('Card', (1, 1, 1), .3, 0, im); t = Quaternion((0, 1, 0), .10)
def cp(x, z, d=0): return card + t @ Vector((x, -d, z))
co = new('Card', [cp(x, z, d) for d in (0, .003) for x, z in ((-.028, -.045), (.028, -.045), (.028, .045), (-.028, .045))], [(4, 5, 6, 7), (3, 2, 1, 0), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], M_CARD, [(0, 0), (1, 0), (1, 1), (0, 1)] * 2, False); parts.append(co)
parts.append(strip([[cp(x, .060 - h, -.001), cp(x + .008, .060 - h, .002)] for x in (-.004,) for h in (0, .02)], M_METAL, 'Clip'))
# ---- belt, buckle
bz = B['spine_01'][0].z - .036; pts = [v.co for v in trousers.data.vertices if v.co.z > bz - .02]; bc = Vector((0, sum(p.y for p in pts) / len(pts), bz)); uu, ww, rr = ring(pts, bc, Vector((0, 0, 1)), 48, Vector((0, -1, 0)))
# never inside the shirt that hangs over it
parts.append(strip([[bc + Vector((0, 0, h)) + (uu * math.cos(q) + ww * math.sin(q)) * (r + o) for q, r in rr] for h, o in ((-.018, .001), (-.017, .008), (.017, .008), (.018, .001))], M_LEATHER, 'Belt', True))
f = bc + uu * (rr[0][1] + .010); parts.append(new('Buckle', [f + Vector((x, y, z)) for y in (0, -.004) for x, z in ((-.022, -.018), (.022, -.018), (.022, .018), (-.022, .018))], [(4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], M_METAL, smooth=False))
# ---- watch
a, e = B['lowerarm_l']; ax = (e - a).normalized(); wc = a.lerp(e, .90); pts = [v.co for v in body.data.vertices if (v.co - wc).length < .06 and abs((v.co - wc).dot(ax)) < .025]; wc = wc + (sum(pts, Vector()) / len(pts) - wc); u2, w2, rr = ring(pts, wc, ax, 24, Vector((1, -.2, 0)))
parts.append(strip([[wc + ax * h + (u2 * math.cos(q) + w2 * math.sin(q)) * (r + o) for q, r in rr] for h, o in ((-.009, .0005), (-.008, .003), (.008, .003), (.009, .0005))], M_LEATHER, 'Strap', True))
f = wc + u2 * (rr[0][1] + .002); parts.append(strip([[f + u2 * h + (ax * math.cos(q) + w2 * math.sin(q)) * r for q in np.linspace(0, 2 * math.pi, 18, endpoint=False)] for h, r in ((0, .017), (.007, .017), (.008, .0145), (.0075, 0))], M_METAL, 'Watch', True))

# ---- weights: garments from the body below, small parts from the garment they sit on
bones = [b.name for b in rig.data.bones]; idx = {n: i for i, n in enumerate(bones)}
def weights(o):
    gi = {g.index: idx[g.name] for g in o.vertex_groups if g.name in idx}; W = np.zeros((len(o.data.vertices), len(bones)), np.float32)
    for v in o.data.vertices:
        for g in v.groups:
            if g.group in gi: W[v.index, gi[g.group]] = g.weight
    s = W.sum(1, keepdims=True); return W / np.maximum(s, 1e-6)
def put(o, W):
    o.vertex_groups.clear(); vg = [o.vertex_groups.new(name=n) for n in bones]
    for i, w in enumerate(W):
        k = np.argsort(-w)[:4]; s = w[k].sum()
        for j in k:
            if w[j] > .004: vg[j].add([i], float(w[j] / s), 'REPLACE')
def near(o, src, W, k):
    t = KDTree(len(src.data.vertices)); [t.insert(v.co, v.index) for v in src.data.vertices]; t.balance(); R = np.zeros((len(o.data.vertices), len(bones)), np.float32)
    for v in o.data.vertices:
        for c, i, d in t.find_n(v.co, k): R[v.index] += W[i] / (d + .004)
    return R / R.sum(1, keepdims=True)
def relax(o, W, n):
    e = np.array([x.vertices[:] for x in o.data.edges]); deg = np.bincount(e.ravel(), minlength=len(W))[:, None]
    for _ in range(n): S = np.zeros_like(W); np.add.at(S, e[:, 0], W[e[:, 1]]); np.add.at(S, e[:, 1], W[e[:, 0]]); W = .5 * W + .5 * S / np.maximum(deg, 1)
    return W
WB = weights(body); arms = [idx[n] for n in bones if 'hand' in n or 'index' in n or 'middle' in n or 'ring' in n or 'pinky' in n or 'thumb' in n]
def nohands(W): W = W.copy(); W[:, arms] = 0; return W / np.maximum(W.sum(1, keepdims=True), 1e-6)
WS = nohands(weights(shirt)); x = np.array([v.co.x for v in shirt.data.vertices]); z = np.array([v.co.z for v in shirt.data.vertices]); torso = (np.abs(x) < .20) & (z < 1.15) & (sum(WS[:, idx[b + s]] for s in 'lr' for b in ('upperarm_', 'lowerarm_')) < .5)
for s in 'lr':                                                       # the arm hanging beside it must not drag the torso cloth along
    for b in ('upperarm_', 'lowerarm_'): WS[torso, idx[b + s]] = 0
WS /= np.maximum(WS.sum(1, keepdims=True), 1e-6); WS = relax(shirt, WS, 8); put(shirt, WS); WT = relax(trousers, nohands(weights(trousers)), 8); put(trousers, WT)
for o in parts:
    n = o.name; base, W = (trousers, WT) if n.startswith(('Belt', 'Buckle')) else (body, WB) if n.startswith(('Strap', 'Watch')) else (shirt, WS); R = near(o, base, W, 6)
    if n.startswith('Cuff'):                                         # the cuff belongs to the arm alone, however close the ribs are
        only = [idx['upperarm_' + n[5]], idx['lowerarm_' + n[5]]]; K = np.zeros_like(R); K[:, only] = R[:, only] + 1e-5; K[:, only[0]] += 1e-3; R = K / K.sum(1, keepdims=True)
    if n.startswith(('Card', 'Clip', 'Watch', 'Button', 'Knot')): R = np.repeat(R.mean(0, keepdims=True), len(R), 0)
    put(o, R)
for o in extra:                                                      # face parts and hair move with the head
    W = weights(o)
    if o['part'] != 'shoes': W[:] = 0; W[:, idx['head']] = 1
    put(o, W)
# hide the skin that is never seen
bm = bmesh.new(); bm.from_mesh(body.data); bm.verts.ensure_lookup_table(); arm = [idx[n] for n in bones if n.startswith('lowerarm')] + arms; headb = [idx['head'], idx['neck_01']]; foot = [idx[n] for n in bones if n.startswith(('foot', 'ball'))]; shoes = any(o.get('part') == 'shoes' for o in extra)
def seen(v):
    w = WB[v.index]; c = v.co
    if (c - neck).dot(nax) > -.045 and abs(c.x) < .14: return True
    if w[arm].sum() > .05: return True
    for s, sx in (('l', 1), ('r', -1)):
        a, e = B[f'upperarm_{s}'][0], B[f'lowerarm_{s}'][0]
        if c.x * sx > .15 and (c - a.lerp(e, .80)).dot((e - a).normalized()) > 0 and c.z > .7: return True
    return not shoes and c.z < min(q.co.z for q in bm.verts[:1]) - 9 or (not shoes and w[foot].sum() > .05)
bmesh.ops.delete(bm, geom=[v for v in bm.verts if not seen(v)], context='VERTS'); bm.to_mesh(body.data); bm.free(); print('skin verts', len(body.data.vertices))

# ---- cloth textures: colour, dirt, sweat and shading baked together
def baked(o, size, build):
    active(o); 
    if not o.data.uv_layers: o.data.uv_layers.new(name='UVMap')
    bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.smart_project(angle_limit=math.radians(70), island_margin=.012); bpy.ops.object.mode_set(mode='OBJECT')
    img = D.images.new(o.name + '_tex', size, size); k = o.data.materials[0].copy(); o.data.materials[0] = k; nt = k.node_tree; N = nt.nodes; L = nt.links; surf = N['Material Output'].inputs['Surface']; old = surf.links[0].from_socket
    em = N.new('ShaderNodeEmission'); L.new(build(N, L), em.inputs['Color']); L.new(em.outputs[0], surf); t = N.new('ShaderNodeTexImage'); t.image = img; N.active = t; scn.render.engine = 'CYCLES'; scn.cycles.samples = 24; scn.cycles.device = 'CPU'; scn.render.bake.margin = 8
    bpy.ops.object.bake(type='EMIT'); img.pack(); L.new(old, surf); m = material(o.name, (1, 1, 1), .84, 0, img); o.data.materials.clear(); o.data.materials.append(m); print('baked', o.name)
def cloth(base, dirt, sweat, stripe):
    def build(N, L):
        g = N.new('ShaderNodeNewGeometry'); sep = N.new('ShaderNodeSeparateXYZ'); L.new(g.outputs['Position'], sep.inputs[0])
        def math_(op, a, b=0., c=0.):
            n = N.new('ShaderNodeMath'); n.operation = op
            for i, v in enumerate((a, b, c)):
                if hasattr(v, 'links') or hasattr(v, 'is_output'): L.new(v, n.inputs[i])
                else: n.inputs[i].default_value = v
            return n.outputs[0]
        def noise(sc, det, lo, hi): n = N.new('ShaderNodeTexNoise'); n.inputs['Scale'].default_value = sc; n.inputs['Detail'].default_value = det; L.new(g.outputs['Position'], n.inputs['Vector']); r = N.new('ShaderNodeMapRange'); r.inputs['From Min'].default_value = lo; r.inputs['From Max'].default_value = hi; L.new(n.outputs[0], r.inputs['Value']); return r.outputs[0]
        def mix(f, a, b): n = N.new('ShaderNodeMix'); n.data_type = 'RGBA'; L.new(f, n.inputs[0]) if hasattr(f, 'links') else None; [L.new(v, n.inputs[i]) if hasattr(v, 'links') else setattr(n.inputs[i], 'default_value', (*v, 1)) for i, v in ((6, a), (7, b))]; return n.outputs[2]
        c = mix(noise(5, 6, .35, .75), base, tuple(v * .82 for v in base))
        if stripe: c = mix(math_('MULTIPLY', math_('LESS_THAN', math_('FRACT', math_('MULTIPLY', sep.outputs[0], 62)), .10), .42), c, tuple(v * .62 for v in base))
        c = mix(math_('MULTIPLY', noise(11, 9, .52, .72), .75), c, dirt)
        if sweat:                                                    # under the arms, down the back and at the collar
            for (x, y, z), r in (((.17, .02, 1.20), .10), ((-.17, .02, 1.20), .10), ((0, .13, 1.22), .13), ((0, -.10, 1.30), .07)):
                d = N.new('ShaderNodeVectorMath'); d.operation = 'DISTANCE'; L.new(g.outputs['Position'], d.inputs[0]); d.inputs[1].default_value = (x, y, z); f = math_('SUBTRACT', 1, math_('DIVIDE', math_('ADD', d.outputs['Value'], math_('MULTIPLY', noise(17, 4, .3, .7), .05)), r)); f = math_('MULTIPLY', math_('MINIMUM', math_('MAXIMUM', math_('MULTIPLY', f, 2.2), 0), 1), .50); c = mix(f, c, sweat)
            pl = math_('LESS_THAN', math_('ABSOLUTE', math_('SUBTRACT', math_('ABSOLUTE', sep.outputs[0]), .0165)), .0011); pl = math_('MULTIPLY', pl, math_('LESS_THAN', sep.outputs[1], -.04)); c = mix(math_('MULTIPLY', pl, .55), c, tuple(v * .45 for v in base))
        ao = N.new('ShaderNodeAmbientOcclusion'); ao.inputs['Distance'].default_value = .05; ao.samples = 12; a = math_('MAXIMUM', math_('POWER', ao.outputs['AO'], .9), .42); return mix(a, tuple(v * .10 for v in base), c)
    return build
t0 = time.time(); SH = cloth((.62, .60, .53), (.30, .235, .13), (.40, .375, .29), True)
active(shirt); shirtparts = [o for o in parts if o.name.startswith(('Cuff', 'Collar'))]
for o in shirtparts: o.select_set(True)
bpy.ops.object.join(); parts = [o for o in parts if o not in shirtparts]
sol = shirt.data
baked(shirt, 1024, SH); active(trousers); baked(trousers, 1024, cloth((.050, .052, .062), (.12, .095, .055), None, False)); print('bake', round(time.time() - t0, 1))
for m in (shirt.data.materials[0],): m.use_backface_culling = False

# ---- movement
rest = {b.name: b.matrix_local.to_3x3() for b in rig.data.bones}; scn.render.fps = 60
for p in rig.pose.bones: p.rotation_mode = 'QUATERNION'
def E(x=0, y=0, z=0): return Quaternion((0, 0, 1), math.radians(z)) @ Quaternion((0, 1, 0), math.radians(y)) @ Quaternion((1, 0, 0), math.radians(x))
def wave(keys):                                                      # smooth periodic curve through (phase, value)
    k = sorted(keys); xs = np.array([a for a, _ in k]); ys = np.array([b for _, b in k]); n = len(k)
    def f(t):
        t %= 1; i = int(np.searchsorted(xs, t, 'right')) - 1; X = lambda j: xs[j % n] + math.floor(j / n); Y = lambda j: ys[j % n]
        if i < 0: t += 1; i = n - 1
        h = X(i + 1) - X(i); s = (t - X(i)) / h; m0 = (Y(i + 1) - Y(i - 1)) / (X(i + 1) - X(i - 1)) * h; m1 = (Y(i + 2) - Y(i)) / (X(i + 2) - X(i)) * h
        return (2 * s ** 3 - 3 * s ** 2 + 1) * Y(i) + (s ** 3 - 2 * s ** 2 + s) * m0 + (3 * s ** 2 - 2 * s ** 3) * Y(i + 1) + (s ** 3 - s ** 2) * m1
    return f
sole = [(n, p) for s in 'lr' for n, p in ((f'foot_{s}', B[f'foot_{s}'][0] + Vector((0, .055, 0))), (f'foot_{s}', B[f'ball_{s}'][0]), (f'ball_{s}', B[f'ball_{s}'][1]))]; sole = [(n, Vector((p.x, p.y, 0))) for n, p in sole]
z0 = min(v.co.z for v in body.data.vertices) if not shoes else min((v.co.z for o in extra if o.get('part') == 'shoes' for v in o.data.vertices)); sole = [(n, Vector((p.x, p.y, z0))) for n, p in sole]
def clip(name, frames, step, pose, ground):
    act = D.actions.new(name); act.use_fake_user = True; rig.animation_data_create(); rig.animation_data.action = act; prev = {}
    for f in range(0, frames + 1, step):
        q, off = pose(f / frames % 1 if f < frames else 0.); 
        for n in bones:
            p = rig.pose.bones[n]; r = rest[n].to_quaternion(); v = r.inverted() @ q.get(n, Quaternion()) @ r
            if n in prev and prev[n].dot(v) < 0: v.negate()
            prev[n] = v; p.rotation_quaternion = v; p.location = (0, 0, 0)
        C.view_layer.update(); low = min((rig.pose.bones[n].matrix @ rig.data.bones[n].matrix_local.inverted() @ p).z for n, p in sole); d = Vector(off); d.z += ground(f / frames) - low
        rig.pose.bones['pelvis'].location = rest['pelvis'].inverted() @ d
        for n in bones: rig.pose.bones[n].keyframe_insert('rotation_quaternion', frame=f)
        rig.pose.bones['pelvis'].keyframe_insert('location', frame=f)
    try: curves = act.fcurves
    except AttributeError: curves = act.layers[0].strips[0].channelbags[0].fcurves
    for c in curves:
        for k in c.keyframe_points: k.interpolation = 'LINEAR'
def fingers(q, s, curl):
    x = 1 if s == 'l' else -1; r = (B[f'middle_01_{s}'][0] - B[f'hand_{s}'][0]).normalized(); ax = Vector((x, -.25, 0)).normalized().cross(r).normalized()
    for f, m in (('index', .75), ('middle', .95), ('ring', 1.1), ('pinky', 1.2)):
        for j, w in (('01', .8), ('02', 1.), ('03', .7)): q[f'{f}_{j}_{s}'] = Quaternion(ax, math.radians(curl * m * w))
    q[f'thumb_02_{s}'] = Quaternion(ax, math.radians(curl * .35))
def gait(hip, knee, ankle, arm, elbow, lean, sway, twist, curl, bend, out):
    H, K, A = wave(hip), wave(knee), wave(ankle)
    def pose(t):
        q = {}; tau = 2 * math.pi
        for s, x, ph in (('l', 1, 0.), ('r', -1, .5)):
            p = (t + ph) % 1; h, k, a = H(p), K(p), A(p); q[f'thigh_{s}'] = E(-h + lean * .4, 0, -x * 2); q[f'calf_{s}'] = E(k); q[f'foot_{s}'] = E(-a); q[f'ball_{s}'] = E(-max(0., -a) * 1.1)
            w = -math.cos(tau * p + .25); q[f'upperarm_{s}'] = E(-w * arm - bend, -x * out, x * 4); q[f'lowerarm_{s}'] = E(-elbow - max(0, w) * elbow * .45, 0, 0); q[f'hand_{s}'] = E(-4, 0, 0); q[f'clavicle_{s}'] = E(0, 0, -x * w * 4); fingers(q, s, curl)
        c = math.cos(tau * t); d = math.cos(2 * tau * t)
        q['pelvis'] = E(lean * .4, sway * .8 * math.sin(tau * t), twist * c); q['spine_01'] = E(lean * .2, 0, -twist * .5 * c); q['spine_02'] = E(lean * .2, -sway * .5 * math.sin(tau * t), -twist * .6 * c); q['spine_03'] = E(lean * .2 + d * .8, 0, -twist * .8 * c); q['neck_01'] = E(-lean * .35, 0, twist * .4 * c); q['head'] = E(-lean * .45 - d * .6, 0, twist * .5 * c)
        return q, (.014 * math.sin(tau * t), 0, 0)
    return pose
clip('Idle', 240, 8, lambda t: (lambda q: (fingers(q, 'l', 16), fingers(q, 'r', 20), (q, (.006 * math.sin(2 * math.pi * t), 0, 0)))[-1])({
    'spine_01': E(1 + .6 * math.sin(2 * math.pi * t)), 'spine_03': E(2 + 1.4 * math.sin(4 * math.pi * t), 0, 2 * math.sin(2 * math.pi * t)), 'neck_01': E(3), 'head': E(-3 + 1.5 * math.sin(2 * math.pi * t + 1), 0, 11 * math.sin(2 * math.pi * t) ** 3), 'clavicle_l': E(0, -1.5 - math.sin(4 * math.pi * t)), 'clavicle_r': E(0, 1.5 + math.sin(4 * math.pi * t)),
    'upperarm_l': E(-4 + math.sin(4 * math.pi * t), -3), 'upperarm_r': E(-2 + math.sin(4 * math.pi * t), 3), 'lowerarm_l': E(-10), 'lowerarm_r': E(-14)}), lambda t: 0)
clip('Walk', 38, 2, gait([(0, 29), (.12, 24), (.32, 5), (.50, -13), (.60, -6), (.73, 20), (.87, 33)], [(0, 5), (.12, 19), (.32, 7), (.48, 12), (.60, 40), (.72, 63), (.86, 28), (.96, 4)], [(0, 1), (.08, -7), (.30, 6), (.45, 10), (.60, -20), (.72, -4), (.88, 2)], 24, 20, 5, 3, 6, 34, 0, 6), lambda t: 0)
def air(t): p = (t % .5) / .5; return .055 * math.sin(math.pi * (p - .66) / .34) if p > .66 else 0
clip('Run', 33, 1, gait([(0, 36), (.10, 27), (.22, 6), (.34, -16), (.45, -6), (.60, 32), (.76, 56), (.90, 46)], [(0, 24), (.12, 42), (.24, 30), (.34, 18), (.46, 58), (.60, 104), (.74, 88), (.90, 28)], [(0, 4), (.14, 16), (.26, 6), (.36, -26), (.50, -14), (.70, 0), (.88, 4)], 40, 74, 15, 4, 9, 52, -8, 7), air)
rig.animation_data.action = D.actions['Idle']; scn.frame_set(0)

# ---- join by material, export
allp = [body, shirt, trousers] + parts + extra
for o in allp:
    for m in list(o.modifiers): o.modifiers.remove(m)
    o.parent = rig; o.matrix_parent_inverse = Matrix(); o.location = (0, 0, 0)
groups = {}
for o in parts: groups.setdefault(o.data.materials[0].name, []).append(o)
parts = []
for g in groups.values():
    active(g[0]); [o.select_set(True) for o in g]
    if len(g) > 1: bpy.ops.object.join()
    parts.append(g[0])
allp = [body, shirt, trousers] + parts + extra
if not body.data.materials: body.data.materials.append(material('Skin', (.42, .25, .16), .5))
for o, k in ((shirt, .60), (trousers, .32), (body, .55), *((o, .45) for o in extra if o['part'] == 'shoes')):   # thin out for phones; the folds stay in the baked texture
    active(o); m = o.modifiers.new('Thin', 'DECIMATE'); m.ratio = k; bpy.ops.object.modifier_apply(modifier='Thin')
for o in allp: m = o.modifiers.new('Armature', 'ARMATURE'); m.object = rig
for o in D.objects: o.select_set(o in allp or o is rig)
rig.location.z = -z0; H = 1.72 / (max(v.co.z for o in [body] + extra for v in o.data.vertices) - z0); rig.scale = (H,) * 3; rig.location.z *= H; print('scale', H)
bpy.ops.export_scene.gltf(filepath=OUT, export_format='GLB', use_selection=True, export_animation_mode='ACTIONS', export_image_format='AUTO', export_jpeg_quality=88, export_yup=True, export_force_sampling=True, export_optimize_animation_size=True, export_def_bones=False)
print('TRIS', {o.name: sum(len(p.vertices) - 2 for p in o.data.polygons) for o in allp}, 'SIZE', os.path.getsize(OUT))
bpy.ops.wm.save_as_mainfile(filepath=os.path.join(PREV, 'worker.blend'))

# ---- previews
for l in [o for o in D.objects if o.type in ('LIGHT', 'CAMERA')]: D.objects.remove(l)
def light(loc, e, size): l = D.lights.new('L', 'AREA'); l.energy = e; l.size = size; o = D.objects.new('L', l); o.location = loc; C.collection.objects.link(o); o.rotation_euler = (Vector((0, 0, 1)) - o.location).to_track_quat('-Z', 'Y').to_euler()
light((1.2, -2, 2.6), 60, .6); light((-2.4, -.6, 1.6), 22, .8); light((.5, 2.4, 2.4), 50, .6)
cam = D.objects.new('C', D.cameras.new('C')); C.collection.objects.link(cam); scn.camera = cam; scn.render.engine = 'BLENDER_EEVEE'; scn.render.resolution_x, scn.render.resolution_y = 520, 900; scn.eevee.taa_render_samples = 16
def shot(n, a, tz, dist, lens, act='Idle', f=0):
    rig.animation_data.action = D.actions[act]; scn.frame_set(f); cam.data.lens = lens; cam.location = (math.sin(a) * dist, -math.cos(a) * dist, tz + .1); cam.rotation_euler = (Vector((0, 0, tz)) - cam.location).to_track_quat('-Z', 'Y').to_euler(); scn.render.filepath = os.path.join(PREV, n + '.png'); bpy.ops.render.render(write_still=True)
if '--quick' in sys.argv:
    shot('p_face', -.3, 1.62, .62, 75); shot('p_chest', -.15, 1.25, 1.5, 62); shot('p_walk0', -1.35, 1.1, 1.8, 55, 'Walk', 0); shot('p_run2', -1.35, 1.1, 1.8, 55, 'Run', 16); shot('p_back', math.pi - .5, 1.3, 1.6, 55); shot('p_front', .9, 1.3, 1.6, 55); sys.exit()
shot('p_front', -.3, .88, 3.3, 55); shot('p_back', math.pi - .5, .88, 3.3, 55); shot('p_face', -.4, 1.56, 1.2, 75); shot('p_chest', -.15, 1.25, 1.5, 62)
for k in range(4): shot(f'p_walk{k}', -1.35, .88, 3.3, 55, 'Walk', k * 9)
for k in range(4): shot(f'p_run{k}', -1.35, .88, 3.3, 55, 'Run', k * 8)
