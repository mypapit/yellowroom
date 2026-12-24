"""Office worker, part 1: MakeHuman body in a relaxed pose, plus shirt and trousers draped with a cloth simulation.
Needs the MPFB add-on. Usage: blender -b -P worker_body.py -- OUT.blend PREVIEW_DIR"""
import bpy, bmesh, sys, math, os, time
import numpy as np
from mathutils import Vector, Matrix, Quaternion
from bl_ext.user_default.mpfb.services.humanservice import HumanService
from bl_ext.user_default.mpfb.services.targetservice import TargetService
from bl_ext.user_default.mpfb.services.locationservice import LocationService
OUT, PREV = sys.argv[sys.argv.index('--') + 1:][:2]
for o in list(bpy.data.objects): bpy.data.objects.remove(o)
D = bpy.data; C = bpy.context; scn = C.scene
def active(o): 
    for x in C.selected_objects: x.select_set(False)
    o.select_set(True); C.view_layer.objects.active = o

# ---- body
body = HumanService.create_human(macro_detail_dict={'gender': 1., 'age': .56, 'muscle': .56, 'weight': .56, 'proportions': .62, 'height': .52, 'cupsize': .5, 'firmness': .5, 'race': {'asian': .86, 'caucasian': .14, 'african': 0}})
T = os.path.join(LocationService.get_mpfb_data(), 'targets')
def target(part, name, w):
    for s in (('l-', 'r-') if os.path.exists(f'{T}/{part}/l-{name}.target.gz') else ('',)): TargetService.load_target(body, f'{T}/{part}/{s}{name}.target.gz', weight=w, name=s + name)
for a in (('eyes', 'eye-bag-incr', .45), ('eyes', 'eye-scale-incr', .15), ('nose', 'nose-scale-horiz-incr', .25), ('chin', 'chin-width-incr', .2), ('chin', 'chin-prominent-incr', .2), ('cheek', 'cheek-bones-incr', .3), ('cheek', 'cheek-inner-decr', .2), ('mouth', 'mouth-angles-down', .25), ('head', 'head-rectangular', .25), ('neck', 'neck-scale-horiz-incr', .1)):
    try: target(*a)
    except Exception as e: print('no target', a, e)
TargetService.bake_targets(body)
rig = HumanService.add_builtin_rig(body, 'game_engine'); rig.name = 'Worker'
extra = []
exec(open(os.path.join(os.path.dirname(__file__), 'worker_assets.py')).read()) if os.environ.get('MH_ASSETS') else None

# ---- relaxed pose becomes the rest pose
def turn(bone, axis, deg):                 # world-axis rotation about the head of the bone
    p = rig.pose.bones[bone]; C.view_layer.update(); m = p.matrix.copy(); h = m.translation.copy()
    p.matrix = Matrix.Translation(h) @ Matrix.Rotation(math.radians(deg), 4, axis) @ Matrix.Translation(-h) @ m; C.view_layer.update()
def aim(bone, to):
    p = rig.pose.bones[bone]; C.view_layer.update(); m = p.matrix.copy(); h = m.translation.copy(); d = (p.tail - p.head).normalized(); q = d.rotation_difference(Vector(to).normalized())
    p.matrix = Matrix.Translation(h) @ q.to_matrix().to_4x4() @ Matrix.Translation(-h) @ m; C.view_layer.update()
for s, x in (('l', 1), ('r', -1)):
    aim(f'upperarm_{s}', (x * .27, .03, -1)); aim(f'lowerarm_{s}', (x * .10, -.22, -1)); aim(f'hand_{s}', (x * .02, -.16, -1))
    turn(f'hand_{s}', 'Z', x * 14)
    aim(f'thigh_{s}', (x * .035, -.03, -1)); aim(f'calf_{s}', (x * .02, .045, -1)); aim(f'foot_{s}', (x * .10, -.115, -.058)); aim(f'ball_{s}', (x * .05, -.12, .0))
skinned = [body] + extra
for o in skinned:
    active(o)
    if o.data.shape_keys: bpy.ops.object.shape_key_remove(all=True, apply_mix=True)
    for m in list(o.modifiers):
        if m.type == 'ARMATURE': bpy.ops.object.modifier_apply(modifier=m.name)
        elif m.type != 'SUBSURF': o.modifiers.remove(m)
active(rig); bpy.ops.object.mode_set(mode='POSE'); bpy.ops.pose.armature_apply(); bpy.ops.object.mode_set(mode='OBJECT')
g = {v.index: v for v in body.vertex_groups}; keep = body.vertex_groups['body'].index
bm = bmesh.new(); bm.from_mesh(body.data); dl = bm.verts.layers.deform.verify(); bmesh.ops.delete(bm, geom=[v for v in bm.verts if keep not in v[dl]], context='VERTS'); bm.to_mesh(body.data); bm.free()
body.location.z -= min(v.co.z for v in body.data.vertices); lift = body.location.z
print('BODY', len(body.data.vertices), 'height', max(v.co.z for v in body.data.vertices) + lift); body.location.z = 0
B = {b.name: (b.head_local.copy(), b.tail_local.copy()) for b in rig.data.bones}
floor = min(v.co.z for v in body.data.vertices)

# ---- garments: cut from the body, smoothed, enlarged, then dropped onto it
names = {v.index: v.name for v in body.vertex_groups}; bones = set(B)
def owner(v, dl):
    w = [(x, names[i]) for i, x in v[dl].items() if names.get(i) in bones]; return max(w)[1] if w else ''
WAIST = B['spine_01'][0].z - .018; neck = B['neck_01'][0]
def garment(name, use, planes, cut, smooth, off, sub):
    bm = bmesh.new(); bm.from_mesh(body.data); dl = bm.verts.layers.deform.verify()
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if sum(owner(v, dl) in use for v in f.verts) < 2], context='FACES')
    for co, no in planes: bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=co, plane_no=no, dist=1e-4)
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if cut(f.calc_center_median())], context='FACES'); bmesh.ops.delete(bm, geom=[v for v in bm.verts if not v.link_faces], context='VERTS')
    # largest piece only
    seen = set(); best = []
    for v in bm.verts:
        if v in seen: continue
        st = [v]; seen.add(v); isl = []
        while st:
            a = st.pop(); isl.append(a)
            for e in a.link_edges:
                b = e.other_vert(a)
                if b not in seen: seen.add(b); st.append(b)
        if len(isl) > len(best): best = isl
    ks = set(best); bmesh.ops.delete(bm, geom=[v for v in bm.verts if v not in ks], context='VERTS')
    for _ in range(sub): bmesh.ops.subdivide_edges(bm, edges=bm.edges[:], cuts=1, use_grid_fill=True, smooth=.0)
    edge = [v for v in bm.verts if v.is_boundary]; inner = [v for v in bm.verts if not v.is_boundary]
    for _ in range(smooth): bmesh.ops.smooth_vert(bm, verts=inner, factor=.5, use_axis_x=True, use_axis_y=True, use_axis_z=True)
    bm.normal_update()
    for v in bm.verts: v.co += v.normal * off(v.co, v.is_boundary)
    for l in list(bm.loops.layers.uv): bm.loops.layers.uv.remove(l)
    me = D.meshes.new(name); bm.to_mesh(me); bm.free(); o = D.objects.new(name, me); C.collection.objects.link(o)
    for f in me.polygons: f.use_smooth = True
    for i in sorted(names): o.vertex_groups.new(name=names[i])
    print(name, len(me.vertices)); return o
def drape(o, pin, grow, frames, stiff, bend, mass=.25):
    vg = o.vertex_groups.new(name='PIN')
    for v in o.data.vertices:
        w = pin(v.co)
        if w > 0: vg.add([v.index], w, 'REPLACE')
    m = o.modifiers.new('Cloth', 'CLOTH'); s = m.settings; s.quality = 7; s.mass = mass; s.tension_stiffness = s.compression_stiffness = stiff; s.shear_stiffness = stiff * .5; s.bending_stiffness = bend; s.air_damping = 2.5; s.vertex_group_mass = 'PIN'; s.shrink_min = -grow; s.pin_stiffness = 1
    c = m.collision_settings; c.use_collision = True; c.distance_min = .004; c.collision_quality = 3; c.use_self_collision = False
    m.point_cache.frame_start = 1; m.point_cache.frame_end = frames; t = time.time()
    for f in range(1, frames + 1): scn.frame_set(f)
    active(o); bpy.ops.object.modifier_apply(modifier='Cloth'); print('draped', o.name, round(time.time() - t, 1), 's'); scn.frame_set(1)
for o in extra:
    if o['part'] == 'shoes': o.modifiers.new('Collision', 'COLLISION'); o.collision.thickness_outer = .004
cm = body.modifiers.new('Collision', 'COLLISION'); body.collision.thickness_outer = .004; body.collision.cloth_friction = 12

arm = {s: (B[f'upperarm_{s}'][0], B[f'lowerarm_{s}'][0], B[f'lowerarm_{s}'][1]) for s in 'lr'}
def cuffp(s): a, e, w = arm[s]; return a.lerp(e, .90), (e - a).normalized()
def shirt_cut(c):
    if c.z < WAIST - .06 and abs(c.x) < .19: return True
    if (c - (neck + Vector((0, 0, .028)))).dot(Vector((0, -.42, .9))) > 0 and abs(c.x) < .12: return True
    p, n = cuffp('l' if c.x > 0 else 'r'); return abs(c.x) > .17 and (c - p).dot(n) > 0
shirt = garment('Shirt', {'spine_01', 'spine_02', 'spine_03', 'pelvis', 'clavicle_l', 'clavicle_r', 'upperarm_l', 'upperarm_r', 'lowerarm_l', 'lowerarm_r', 'neck_01'},
    [((0, 0, WAIST - .06), (0, 0, 1)), (neck + Vector((0, 0, .028)), (0, -.42, .9)), cuffp('l'), cuffp('r')], shirt_cut, 14,
    lambda c, e: .004 if c.z < WAIST + .004 and abs(c.x) < .2 else .010 + (.024 * min(1, max(0, (1.25 - c.z) / .15)) if abs(c.x) < .2 and not e else .006 if abs(c.x) > .2 else 0), 1)
def shirt_pin(c):
    if c.z < WAIST - .004 and abs(c.x) < .19: return 1
    d = (c - (neck + Vector((0, 0, .028)))).dot(Vector((0, -.42, .9)))
    if d > -.022 and abs(c.x) < .12: return 1
    p, n = cuffp('l' if c.x > 0 else 'r'); return 1 if abs(c.x) > .17 and (c - p).dot(n) > -.012 else 0
drape(shirt, shirt_pin, .032, 34, 9, .12)
ank = floor + .052
trousers = garment('Trousers', {'spine_01', 'spine_02', 'pelvis', 'thigh_l', 'thigh_r', 'calf_l', 'calf_r', 'foot_l', 'foot_r'}, [((0, 0, WAIST), (0, 0, 1)), ((0, 0, ank), (0, 0, 1))], lambda c: c.z > WAIST or c.z < ank, 16,
    lambda c, e: .013 if c.z > WAIST - .05 else .012 + .012 * min(1, max(0, (.75 - c.z) / .4)), 1)
drape(trousers, lambda c: 1 if c.z > WAIST - .045 else 0, .035, 34, 14, .5, .35)
bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath(OUT))

if '--nopreview' in sys.argv: sys.exit()
# ---- preview
def mat(n, c, r=.7): m = D.materials.new(n); m.use_nodes = True; b = m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = (*c, 1); b.inputs['Roughness'].default_value = r; return m
for o, c in ((body, (.45, .27, .17)), (shirt, (.62, .64, .62)), (trousers, (.05, .055, .07))): o.data.materials.clear(); o.data.materials.append(mat(o.name, c))
def light(loc, e, size): l = D.lights.new('L', 'AREA'); l.energy = e; l.size = size; o = D.objects.new('L', l); o.location = loc; C.collection.objects.link(o); o.rotation_euler = (Vector((0, 0, 1)) - o.location).to_track_quat('-Z', 'Y').to_euler()
light((1.2, -2, 2.6), 70, .6); light((-2.4, -.6, 1.6), 25, .8); light((.5, 2.4, 2.4), 50, .6)
cam = D.objects.new('C', D.cameras.new('C')); C.collection.objects.link(cam); scn.camera = cam; scn.render.engine = 'BLENDER_EEVEE'; scn.render.resolution_x, scn.render.resolution_y = 520, 900
for n, a, tz, dist, lens in (('front', -.25, .84, 3.2, 55), ('back', math.pi - .5, .84, 3.2, 55), ('face', -.35, 1.45, 1.3, 75)):
    cam.data.lens = lens; cam.location = (math.sin(a) * dist, -math.cos(a) * dist, tz + .1); cam.rotation_euler = (Vector((0, 0, tz)) - cam.location).to_track_quat('-Z', 'Y').to_euler(); scn.render.filepath = os.path.join(os.path.abspath(PREV), n + '.png'); bpy.ops.render.render(write_still=True)
