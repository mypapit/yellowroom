"""New props: fallen desk lamp, early-2000s CRT (three screens), basin, toilet, puddle."""
import bpy, sys, os, math
import numpy as np
from mathutils import Matrix, Vector
OUT, TMP = map(os.path.abspath, sys.argv[sys.argv.index('--') + 1:][:2]); os.makedirs(TMP, exist_ok=True)
D = math.radians
def reset(): bpy.ops.wm.read_factory_settings(use_empty=True)
def mat(name, col, rough=.6, metal=0, emit=None, strength=1, tex=None, alpha=None):
    m = bpy.data.materials.new(name); m.use_nodes = True; m.use_backface_culling = True; b = m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (*col, 1); b.inputs['Roughness'].default_value = rough; b.inputs['Metallic'].default_value = metal
    if emit: b.inputs['Emission Color'].default_value = (*emit, 1); b.inputs['Emission Strength'].default_value = strength
    if tex:
        t = m.node_tree.nodes.new('ShaderNodeTexImage'); t.image = bpy.data.images.load(tex); m.node_tree.links.new(t.outputs['Color'], b.inputs['Emission Color']); b.inputs['Emission Strength'].default_value = 1
    if alpha is not None: b.inputs['Alpha'].default_value = alpha; m.surface_render_method = 'BLENDED'
    return m
def obj(name, v, f, m, uv=None, smooth=True):
    me = bpy.data.meshes.new(name); me.from_pydata([tuple(p) for p in v], [], f); me.materials.append(m); me.update()
    l = me.uv_layers.new(name='UVMap')
    if uv is not None:
        for lp in me.loops: l.data[lp.index].uv = uv[lp.vertex_index]
    me.polygons.foreach_set('use_smooth', [smooth] * len(me.polygons)); o = bpy.data.objects.new(name, me); bpy.context.collection.objects.link(o); return o
def lathe(name, prof, m, seg=28, sx=1, sy=1, M=Matrix()):
    v = [M @ Vector((r * math.cos(a) * sx, r * math.sin(a) * sy, z)) for r, z in prof for a in np.linspace(0, 2 * math.pi, seg, endpoint=False)]
    f = [(i * seg + j, i * seg + (j + 1) % seg, (i + 1) * seg + (j + 1) % seg, (i + 1) * seg + j) for i in range(len(prof) - 1) for j in range(seg)]
    return obj(name, v, f, m)
def box(name, c, s, m, bevel=.004, M=Matrix(), taper=None):
    x, y, z = [k / 2 for k in s]; v = [(sx * x, sy * y, sz * z) for sx in (-1, 1) for sy in (-1, 1) for sz in (-1, 1)]
    if taper: v = [(px * (taper if py > 0 else 1), py, pz * (taper if py > 0 else 1)) for px, py, pz in v]
    v = [M @ (Vector(p) + Vector(c)) for p in v]
    o = obj(name, v, [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)], m, smooth=False)
    if bevel: b = o.modifiers.new('b', 'BEVEL'); b.width = bevel; b.segments = 2; b.limit_method = 'ANGLE'
    return o
def tube(name, pts, r, m, seg=10):
    pts = [Vector(p) for p in pts]; v, f = [], []
    for i, p in enumerate(pts):
        d = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized(); s = d.cross(Vector((0, 0, 1)) if abs(d.z) < .9 else Vector((1, 0, 0))).normalized(); u = s.cross(d)
        v += [p + r * (math.cos(a) * s + math.sin(a) * u) for a in np.linspace(0, 2 * math.pi, seg, endpoint=False)]
        if i: f += [((i - 1) * seg + k, (i - 1) * seg + (k + 1) % seg, i * seg + (k + 1) % seg, i * seg + k) for k in range(seg)]
    return obj(name, v, f, m)
def finish(file, groups):
    done = []
    for name, objs in groups.items():
        for o in objs:
            bpy.ops.object.select_all(action='DESELECT'); o.select_set(True); bpy.context.view_layer.objects.active = o
            bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); 
            if o.name.split('.')[0] not in ('Glass', 'Puddle', 'ShadeIn'): bpy.ops.mesh.normals_make_consistent(inside=False)
            bpy.ops.object.mode_set(mode='OBJECT')
            for md in list(o.modifiers): bpy.ops.object.modifier_apply(modifier=md.name)
        bpy.ops.object.select_all(action='DESELECT'); [o.select_set(True) for o in objs]; bpy.context.view_layer.objects.active = objs[0]
        if len(objs) > 1: bpy.ops.object.join()
        objs[0].name = name; done.append(objs[0])
    bpy.ops.export_scene.gltf(filepath=f'{OUT}/{file}.glb', export_format='GLB', export_image_format='JPEG', export_jpeg_quality=88, export_animations=False)
    print('PROP', file, sum(len(p.vertices) - 2 for o in done for p in o.data.polygons), os.path.getsize(f'{OUT}/{file}.glb'))
    preview(file, done)
def preview(file, objs):
    s = bpy.context.scene; s.world = bpy.data.worlds.new('W'); s.world.color = (.12, .12, .12)
    lo = Vector([min((o.matrix_world @ Vector(c))[i] for o in objs for c in o.bound_box) for i in range(3)]); hi = Vector([max((o.matrix_world @ Vector(c))[i] for o in objs for c in o.bound_box) for i in range(3)])
    c, R = (lo + hi) / 2, (hi - lo).length
    l = bpy.data.objects.new('L', bpy.data.lights.new('L', 'SUN')); l.data.energy = 2.5; l.rotation_euler = (D(50), 0, D(-30)); s.collection.objects.link(l)
    cam = bpy.data.objects.new('C', bpy.data.cameras.new('C')); s.collection.objects.link(cam); s.camera = cam; cam.location = c + Vector((.75, -1.5, .7)) * R; cam.rotation_euler = (c - cam.location).to_track_quat('-Z', 'Y').to_euler()
    s.render.resolution_x = s.render.resolution_y = 420; s.render.filepath = f'{TMP}/{file}.png'; bpy.ops.render.render(write_still=True)

# Fallen lamp. Bulb at Blender (0, -.02, .125); beam towards -Y, 24 degrees up  (glTF: +Z, up).
reset(); paint = mat('LampPaint', (.030, .075, .055), .38, .3); steel = mat('LampSteel', (.45, .43, .38), .35, .9); inner = mat('LampInner', (.9, .85, .7), .5, 0, (1, .78, .42), 1.2); bulb = mat('LampBulb', (1, 1, 1), .3, 0, (1, .80, .48), 6)
S = Matrix.Translation((0, 0, .125)) @ Matrix.Rotation(D(90 - 24), 4, 'X')
parts = [lathe('Shade', [(.014, -.105), (.034, -.105), (.040, -.060), (.055, -.045), (.098, .060), (.101, .062)], paint, M=S), lathe('ShadeIn', [(.099, .060), (.054, -.042), (.036, -.058), (.001, -.060)], inner, M=S),
    lathe('Bulb', [(.001, .034), (.018, .028), (.029, .008), (.027, -.012), (.014, -.035), (.013, -.055)], bulb, 18, M=S)]
back = S @ Vector((0, 0, -.10)); elbow = Vector((.17, .36, .055)); foot = Vector((-.05, .62, .10))
parts += [tube('Arm1', [back, elbow], .007, steel), tube('Arm1b', [back + Vector((.02, 0, .01)), elbow + Vector((.02, 0, .01))], .004, steel), tube('Arm2', [elbow, foot], .007, steel), tube('Arm2b', [elbow + Vector((0, 0, .02)), foot + Vector((0, 0, .02))], .004, steel)]
B = Matrix.Translation(foot) @ Matrix.Rotation(D(82), 4, 'X') @ Matrix.Rotation(D(9), 4, 'Y')
parts += [lathe('Base', [(.001, .012), (.02, .012), (.098, .006), (.105, -.004), (.105, -.018), (.001, -.018)], paint, M=B), lathe('Knob', [(.001, .016), (.016, .016), (.016, -.016), (.001, -.016)], steel, 12, M=Matrix.Translation(elbow) @ Matrix.Rotation(D(90), 4, 'X'))]
cord = [foot + Vector((.02, .02, -.09)), Vector((.05, .80, .006)), Vector((.25, .92, .006)), Vector((.42, .80, .006)), Vector((.60, .95, .006)), Vector((.95, 1.02, .006))]
parts.append(tube('Cord', cord, .004, mat('Cord', (.02, .02, .02), .6), 6)); finish('lamp', {'Body': parts})

# CRT, origin at the foot; screen faces -Y (glTF +Z)
for v in ('desk', 'bsod', 'term'):
    reset(); beige = mat('Beige', (.56, .50, .36), .62); dark = mat('Vent', (.05, .045, .035), .9); g = 24
    p = [box('Bezel', (0, -.155, .245), (.41, .09, .37), beige, .014), box('Tube', (0, .04, .25), (.37, .33, .33), beige, .022, taper=.62), box('Neck', (0, .22, .25), (.17, .06, .16), beige, .01),
         lathe('Foot', [(.001, .0), (.135, .0), (.135, .012), (.10, .026), (.055, .062), (.001, .062)], beige, M=Matrix.Translation((0, -.02, 0))), box('Inset', (0, -.1985, .258), (.345, .006, .275), dark, .002),
         box('Btn', (.165, -.202, .092), (.022, .008, .012), dark, .002), box('Badge', (-.13, -.2012, .092), (.06, .003, .012), dark, 0), box('Led', (.135, -.2015, .092), (.007, .005, .007), mat('Led', (.1, .5, .1), .4, 0, (.2, 1, .3), 2), 0)]
    p += [box('Slot', (0, .02 + k * .022, .25 + .165 * (1 - .0) - .012 - k * .0095), (.20, .007, .004), dark, 0) for k in range(5)]
    vs, uv = [], []
    for i in range(g + 1):
        for j in range(g + 1):
            a, b = j / g * 2 - 1, i / g * 2 - 1; vs.append((a * .160 * (1 - .03 * b * b), -.2025 - .016 * (1 - .5 * (a * a + b * b)), .258 + b * .122 * (1 - .03 * a * a))); uv.append((j / g, i / g))
    sc = obj('Glass', vs, [(i * (g + 1) + j, i * (g + 1) + j + 1, (i + 1) * (g + 1) + j + 1, (i + 1) * (g + 1) + j) for i in range(g) for j in range(g)], mat('Screen', (.015, .015, .018), .12, tex=f'{TMP}/screen_{v}.png'), uv)
    finish('crt_' + v, {'Body': p, 'Screen': [sc]})

# Basin on a wall (wall plane at y = 0, room towards -Y), with cracked mirror and dripping tap at (0, -.17, 1.02)
reset(); cer = mat('Ceramic', (.52, .50, .40), .22); st = mat('Tap', (.40, .37, .30), .3, .9); rust = mat('Rust', (.16, .07, .025), .9); mir = mat('Mirror', (.42, .45, .41), .22, .75); frame = mat('Frame', (.035, .033, .028), .7)
p = [lathe('Bowl', [(.05, .66), (.15, .70), (.235, .80), (.255, .865), (.262, .872), (.236, .872), (.215, .82), (.13, .755), (.02, .745), (.001, .745)], cer, 32, 1, .82, Matrix.Translation((0, -.235, 0))), box('Back', (0, -.03, .87), (.50, .06, .10), cer, .012),
     tube('Trap', [(0, -.235, .70), (0, -.235, .55), (0, -.20, .50), (0, -.10, .52), (0, 0, .54)], .022, rust), tube('Tap', [(0, -.05, .90), (0, -.05, 1.03), (0, -.09, 1.065), (0, -.15, 1.06), (0, -.17, 1.03)], .013, st), box('Stain', (0, -.2, .7465), (.05, .16, .002), rust, 0)]
p += [lathe('H', [(.001, .03), (.020, .03), (.022, .0), (.001, .0)], st, 8, M=Matrix.Translation((s * .10, -.05, .92))) for s in (-1, 1)]
def shard(pts, tilt): return obj('Mirror', [(x, -.012 - tilt * (x + z - 1.5), z) for x, z in pts], [tuple(range(len(pts)))], mir, smooth=False)
p += [box('Frame', (0, -.004, 1.58), (.52, .008, .66), frame, 0), shard([(-.24, 1.27), (.05, 1.27), (-.02, 1.55), (-.24, 1.62)], .03), shard([(.055, 1.27), (.24, 1.27), (.24, 1.70), (-.012, 1.555)], -.02), shard([(-.24, 1.63), (-.02, 1.56), (.02, 1.89), (-.24, 1.89)], -.03), shard([(-.01, 1.565), (.24, 1.71), (.24, 1.89), (.03, 1.89)], .02)]
finish('basin', {'Body': p})
# Toilet, back to the wall at y = 0
reset(); cer = mat('Ceramic', (.50, .47, .36), .25); wat = mat('Water', (.05, .045, .02), .05); seat = mat('Seat', (.10, .08, .055), .5)
T = Matrix.Translation((0, -.42, 0))
p = [lathe('Pan', [(.11, 0), (.115, .06), (.09, .16), (.13, .28), (.185, .37), (.195, .395), (.165, .395), (.13, .30), (.05, .24), (.001, .24)], cer, 32, .92, 1.25, T), lathe('Seat', [(.135, .398), (.198, .398), (.200, .412), (.190, .420), (.140, .420), (.133, .410)], seat, 32, .92, 1.25, T), lathe('Water', [(.118, .285), (.001, .285)], wat, 24, .92, 1.25, T),
     box('Cistern', (0, -.10, .60), (.38, .18, .36), cer, .02), box('Lid', (.03, -.10, .795), (.40, .20, .03), cer, .008, Matrix.Rotation(D(3), 4, 'Z')), box('Link', (0, -.17, .30), (.18, .22, .20), cer, .03), tube('Pipe', [(.23, -.02, .0), (.23, -.02, .55), (.17, -.06, .60)], .009, mat('Pipe', (.3, .2, .1), .7, .6))]
finish('toilet', {'Body': p})
reset(); r = np.random.default_rng(4); a = np.linspace(0, 2 * math.pi, 48, endpoint=False); rad = .55 * (1 + .22 * np.sin(2 * a + 1) + .13 * np.sin(3 * a) + .07 * np.sin(5 * a + 2) + .04 * np.sin(9 * a))
finish('puddle', {'Body': [obj('Puddle', [(0, 0, .006)] + [(k * math.cos(t), k * math.sin(t), .006) for t, k in zip(a, rad)], [(0, i + 1, (i + 1) % 48 + 1) for i in range(48)], mat('Puddle', (.035, .03, .018), .04, alpha=.72))]})
