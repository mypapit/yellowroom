"""Google Play feature graphic plate: the office worker running from the pocong in a worn yellow corridor.
Built from the game's own models and textures. Usage: blender -b -P store_art.py -- ASSETS OUT.png [scale%] [samples]"""
import bpy, sys, os, math
from mathutils import Matrix, Vector
a = sys.argv[sys.argv.index('--') + 1:]; A, OUT = map(os.path.abspath, a[:2]); PCT = int(a[2]) if len(a) > 2 else 50; SPP = int(a[3]) if len(a) > 3 else 48
bpy.ops.wm.read_factory_settings(use_empty=True); s = bpy.context.scene; D = bpy.data
E = lambda k, d: float(os.environ.get(k, d))
W, H, NEAR, FAR = 2.0, 3.05, -9.0, 9.0

def mat(name, tint=(1, 1, 1), rough=.93):
    m = D.materials.new(name); m.use_nodes = True; nt = m.node_tree; b = nt.nodes['Principled BSDF']; b.inputs['Roughness'].default_value = rough
    t = nt.nodes.new('ShaderNodeTexImage'); t.image = D.images.load(f'{A}/textures/{name}_c.jpg')
    x = nt.nodes.new('ShaderNodeVectorMath'); x.operation = 'MULTIPLY'; x.inputs[1].default_value = tint
    nt.links.new(t.outputs['Color'], x.inputs[0]); nt.links.new(x.outputs[0], b.inputs['Base Color'])
    n = nt.nodes.new('ShaderNodeTexImage'); n.image = D.images.load(f'{A}/textures/{name}_n.jpg'); n.image.colorspace_settings.name = 'Non-Color'
    k = nt.nodes.new('ShaderNodeNormalMap'); nt.links.new(n.outputs['Color'], k.inputs['Color']); nt.links.new(k.outputs['Normal'], b.inputs['Normal']); return m
def flat(name, c, rough=.7, emit=0):
    m = D.materials.new(name); m.use_nodes = True; b = m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = (*c, 1); b.inputs['Roughness'].default_value = rough
    if emit: b.inputs['Emission Color'].default_value = (*c, 1); b.inputs['Emission Strength'].default_value = emit
    return m
def quad(pts, uv, m):
    me = D.meshes.new('q'); me.from_pydata(pts, [], [(0, 1, 2, 3)]); l = me.uv_layers.new()
    for i, c in enumerate(uv): l.data[i].uv = c
    me.materials.append(m); o = D.objects.new('q', me); s.collection.objects.link(o)
def box(x0, x1, y0, y1, z0, z1, m):
    o = D.objects.new('b', D.meshes.new('b')); s.collection.objects.link(o); v = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
    o.data.from_pydata(v, [], [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]); o.data.materials.append(m)
wa, wb, fl, ce, trim = mat('wall_a'), mat('wall_b'), mat('floor', (.94, .91, .85)), mat('ceiling'), flat('trim', (.05, .035, .02))
S = 2 * H; T = FAR - NEAR
quad([(-W, NEAR, 0), (-W, FAR, 0), (-W, FAR, H), (-W, NEAR, H)], [(.2, 0), (.2 + T / S, 0), (.2 + T / S, 1), (.2, 1)], wa)
quad([(W, FAR, 0), (W, NEAR, 0), (W, NEAR, H), (W, FAR, H)], [(.6, 0), (.6 + T / S, 0), (.6 + T / S, 1), (.6, 1)], wb)
quad([(-W, FAR, 0), (W, FAR, 0), (W, FAR, H), (-W, FAR, H)], [(0, 0), (2 * W / S, 0), (2 * W / S, 1), (0, 1)], wa)
quad([(-W, NEAR, 0), (W, NEAR, 0), (W, FAR, 0), (-W, FAR, 0)], [(0, 0), (1, 0), (1, T / 4), (0, T / 4)], fl)
quad([(-W, FAR, H), (W, FAR, H), (W, NEAR, H), (-W, NEAR, H)], [(0, T / 2.4), (2 * W / 2.4, T / 2.4), (2 * W / 2.4, 0), (0, 0)], ce)
for z0, z1, t in ((0, .16, .02), (1.03, 1.09, .025)):
    box(-W, -W + t, NEAR, FAR, z0, z1, trim); box(W - t, W, NEAR, FAR, z0, z1, trim); box(-W, W, FAR - t, FAR, z0, z1, trim)

def model(name, loc, turn, clip=None, frac=0):
    before = set(D.objects); acts = set(D.actions); bpy.ops.import_scene.gltf(filepath=f'{A}/models/{name}.glb'); new = [o for o in D.objects if o not in before]
    root = D.objects.new(name, None); s.collection.objects.link(root)
    for o in new:
        if o.parent is None: o.parent = root
    root.location = loc; root.rotation_euler = (0, 0, math.radians(turn))
    if clip:
        ac = [x for x in D.actions if x not in acts and clip in x.name][0]; arm = [o for o in new if o.type == 'ARMATURE'][0]
        for tr in arm.animation_data.nla_tracks: tr.mute = True
        arm.animation_data.action = ac; f0, f1 = ac.frame_range; f = f0 + (f1 - f0) * frac; print(name, 'clip', ac.name, f0, f1, 'at', f)
        s.frame_set(int(f), subframe=f % 1)
        # Freeze the pose so that each figure keeps its own moment.
        pose = {b.name: b.matrix_basis.copy() for b in arm.pose.bones}; arm.animation_data_clear()
        for b in arm.pose.bones: b.matrix_basis = pose[b.name]
        if name == 'worker':                                    # a glance back over the shoulder
            for n, k in (('neck', .4), ('head', .6)):
                for b in arm.pose.bones:
                    if b.name.lower().startswith(n): b.rotation_mode = 'QUATERNION'; b.matrix_basis = b.matrix_basis @ Matrix.Rotation(math.radians(E('HEAD', 52) * k), 4, 'Y')
    for o in new:
        if o.name.startswith('Icosphere'): o.hide_render = True
    return root
model('worker', (E('WX', -.5), E('WY', -2.5), 0), E('WT', 8), 'Run', E('WF', .55))
model('pocong', (E('PX', .56), E('PY', -1.2), E('PZ', 0)), E('PT', -8), 'Hop', E('PF', .7))
model('lamp', (E('LX', 1.5), E('LY', 3.6), 0), E('LT', 290))
for y in (-4.5, 3.4, 6.6): model('fluorescent', (0, y, H), 0)

def light(kind, loc, at, e, c, size=.4, angle=60, blend=.6):
    l = D.lights.new('L', kind); l.energy = e; l.color = c
    if kind == 'AREA': l.size = size
    else: l.shadow_soft_size = size
    if kind == 'SPOT': l.spot_size = math.radians(angle); l.spot_blend = blend
    o = D.objects.new('L', l); o.location = loc; s.collection.objects.link(o); o.rotation_euler = (Vector(at) - o.location).to_track_quat('-Z', 'Y').to_euler()
YEL = (1, .84, .48)
light('AREA', (0, -4.2, H - .1), (0, -2.0, .8), E('KEY', 42), YEL, .9)            # tube over the runner
light('AREA', (0, 3.4, H - .15), (0, 3.4, 0), E('BACK', 45), YEL, .9)              # tube behind the pocong
light('AREA', (0, 6.8, H - .15), (0, 6.8, 0), 90, YEL, .9)
light('SPOT', (E('LX', 1.5) - .25, E('LY', 3.6) - .1, .18), (E('PX', .56), E('PY', -1.2), 1.55), E('LAMP', 420), (1, .74, .42), .06, E('LANG', 34), 1)  # the fallen lamp, up into its face
light('SPOT', (1.5, -4.2, 2.3), (E('PX', .56), E('PY', -1.2), 1.6), E('FACE', 520), (1, .92, .74), .2, 28)
w = D.worlds.new('w'); s.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[0].default_value = (.5, .42, .25, 1); w.node_tree.nodes['Background'].inputs[1].default_value = .10
c = D.objects.new('C', D.cameras.new('C')); s.collection.objects.link(c); s.camera = c
c.location = (E('CX', 0), E('CY', -5.2), E('CZ', 1.45)); c.rotation_euler = (Vector((E('TX', 0), 0, E('AIM', 1.13))) - c.location).to_track_quat('-Z', 'Y').to_euler(); c.data.lens = E('LENS', 35)
s.render.engine = 'CYCLES'; p = bpy.context.preferences.addons['cycles'].preferences; p.compute_device_type = 'OPTIX'; p.refresh_devices()
for d in p.devices: d.use = d.type == 'OPTIX'
s.cycles.device = 'GPU'; s.cycles.samples = SPP; s.cycles.use_denoising = True; s.cycles.max_bounces = 5
s.view_settings.view_transform = 'Standard'; s.view_settings.look = 'None'; s.view_settings.exposure = E('EXP', .6)
s.render.resolution_x, s.render.resolution_y, s.render.resolution_percentage = 2048, 1000, PCT; s.render.image_settings.file_format = 'PNG'; s.render.image_settings.color_mode = 'RGB'
s.render.filepath = OUT; bpy.ops.render.render(write_still=True)
