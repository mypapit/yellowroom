"""Joins each web-version prop into few meshes with its texture embedded, and converts textures to JPEG."""
import bpy, os, sys, glob
a = sys.argv[sys.argv.index('--') + 1:]; SRC, TEX, OUT = map(os.path.abspath, a[:3])
os.makedirs(OUT + '/models', exist_ok=True); os.makedirs(OUT + '/textures', exist_ok=True)
def jpg(src, dst, q=90):
    i = bpy.data.images.load(src); i.file_format = 'JPEG'; i.save(filepath=dst, quality=q); bpy.data.images.remove(i)
for f in glob.glob(TEX + '/*.png'): jpg(f, f'{OUT}/textures/{os.path.basename(f)[:-4]}.jpg', 92 if f.endswith('_n.png') else 88)
MAP = {'MAT_DOOR': 'door', 'MAT_STOPFACE': 'stopsign', 'MAT_PLASTER': 'plaster', 'MAT_WALLPAPER': 'wallpaper_heavy'}
for n in ('office_door', 'exit_door', 'fluorescent', 'stop_sign', 'trash_pile', 'peeling_wallpaper', 'desk', 'chair', 'filing_cabinet'):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=f'{SRC}/assets/{n}.glb')
    for m in bpy.data.materials:
        b = next(x for x in m.node_tree.nodes if x.type == 'BSDF_PRINCIPLED'); t = MAP.get(m.name.split('.')[0])
        if t and not b.inputs['Base Color'].links:
            i = m.node_tree.nodes.new('ShaderNodeTexImage'); i.image = bpy.data.images.load(f'{SRC}/textures/{t}.png'); i.image.scale(512, 1024 if t == 'door' else 512)
            m.node_tree.links.new(i.outputs['Color'], b.inputs['Base Color'])
        if m.name.startswith('MAT_TUBE'):
            b.inputs['Base Color'].default_value = (1, 1, 1, 1); b.inputs['Emission Color'].default_value = (.96, 1, .80, 1); b.inputs['Emission Strength'].default_value = 1
        if m.name.startswith('MAT_EXITGLOW'): b.inputs['Emission Color'].default_value = (.15, 1, .35, 1); b.inputs['Emission Strength'].default_value = 1
    for o in [o for o in bpy.data.objects if n == 'desk' and o.type == 'MESH' and not o.name.startswith('Keyboard') and any('MONITOR' in m.name for m in o.data.materials)]: print('PACK drop', o.name, tuple(round(x, 2) for x in o.matrix_world.translation), tuple(round(x, 2) for x in o.dimensions)); bpy.data.objects.remove(o)
    leaf = next((o for o in bpy.data.objects if o.name in ('DoorLeafPivot', 'ExitDoorLeafPivot')), None)
    kids = set(leaf.children_recursive) if leaf else set()
    pivot = leaf.matrix_world.copy() if leaf else None
    groups = {'Body': [o for o in bpy.data.objects if o.type == 'MESH' and o not in kids], 'Leaf': [o for o in kids if o.type == 'MESH']}
    done = []
    for g, objs in groups.items():
        if not objs: continue
        bpy.ops.object.select_all(action='DESELECT')
        for o in objs:
            if not o.data.uv_layers: o.data.uv_layers.new()
            o.data.uv_layers[0].name = 'UVMap'; w = o.matrix_world.copy(); o.parent = None; o.matrix_world = w; o.data = o.data.copy(); o.select_set(True)
        bpy.context.view_layer.objects.active = objs[0]
        if len(objs) > 1: bpy.ops.object.join()
        o = bpy.context.object; bpy.ops.object.transform_apply(location=True, rotation=True, scale=True); o.name = g
        if g == 'Leaf': o.data.transform(pivot.inverted()); o.matrix_world = pivot
        done.append(o)
    for o in list(bpy.data.objects):
        if o not in done: bpy.data.objects.remove(o)
    if n == 'stop_sign':                                              # bare metal behind the sign, not mirrored lettering
        me = done[0].data; names = [m.name.split('.')[0] for m in me.materials]
        for f in me.polygons:
            if f.material_index == names.index('MAT_STOPFACE') and f.normal.y > .5: f.material_index = names.index('MAT_METAL')
    bpy.ops.export_scene.gltf(filepath=f'{OUT}/models/{n}.glb', export_format='GLB', export_image_format='JPEG', export_jpeg_quality=85, export_animations=False)
    print('PACK', n, [(o.name, len(o.data.polygons), len(o.data.materials), tuple(round(x, 2) for x in o.dimensions), tuple(round(x, 2) for x in o.location)) for o in done])
