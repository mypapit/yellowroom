# Run by worker_body.py: skin, eyes, brows, lashes, hair and shoes from the CC0 MakeHuman system assets (folder in MH_ASSETS).
MH = os.environ['MH_ASSETS']
def picture(path, size, tint=(1, 1, 1), name=None, sat=1):
    i = D.images.load(path); i.scale(size, size); p = np.array(i.pixels, np.float32).reshape(-1, 4); g = p[:, :3].mean(1, keepdims=True); p[:, :3] = g + (p[:, :3] - g) * sat; p[:, :3] = np.clip(p[:, :3] * np.array(tint), 0, 1)
    o = D.images.new(name, size, size, alpha=True); o.pixels = p.ravel(); o.pack(); D.images.remove(i); return o
def dress_mat(name, img, rough, alpha=None, cut=.42):
    m = D.materials.new(name); m.use_nodes = True; N = m.node_tree.nodes; L = m.node_tree.links; b = N['Principled BSDF']; b.inputs['Roughness'].default_value = rough
    t = N.new('ShaderNodeTexImage'); t.image = img; L.new(t.outputs['Color'], b.inputs['Base Color'])
    if alpha == 'mask': g = N.new('ShaderNodeMath'); g.operation = 'GREATER_THAN'; g.inputs[1].default_value = cut; L.new(t.outputs['Alpha'], g.inputs[0]); L.new(g.outputs[0], b.inputs['Alpha'])
    return m
def asset(path, kind, part, mat):
    o = HumanService.add_mhclo_asset(f'{MH}/{path}.mhclo', body, asset_type=kind, subdiv_levels=0, material_type='MAKESKIN'); o.data.materials.clear(); o.data.materials.append(mat()); o['part'] = part; o.name = part; extra.append(o); print('ASSET', part, len(o.data.vertices)); return o
HAIR = os.environ.get('HAIR', 'short04')
asset('eyes/low-poly/low-poly', 'Eyes', 'eyes', lambda: dress_mat('Eyes', picture(f'{MH}/eyes/materials/brown_eye.png', 512, (.88, .80, .74), 'eye_tex', .40), .12))
asset('eyebrows/eyebrow012/eyebrow012', 'Eyebrows', 'brows', lambda: dress_mat('Brows', picture(f'{MH}/eyebrows/eyebrow012/eyebrow012.png', 256, (.35, .30, .28), 'brow_tex'), .8, 'mask', .30))
asset('eyelashes/eyelashes01/eyelashes01', 'Eyelashes', 'lashes', lambda: dress_mat('Lashes', picture(f'{MH}/eyelashes/eyelashes01/eyelashes01.png', 256, (.3, .3, .3), 'lash_tex'), .8, 'mask', .30))
asset(f'hair/{HAIR}/{HAIR}', 'Hair', 'hair', lambda: dress_mat('Hair', picture(f'{MH}/hair/{HAIR}/{HAIR}_diffuse.png', 1024, (.62, .58, .58), 'hair_tex'), .52, 'mask'))
asset('clothes/shoes03/shoes03', 'Clothes', 'shoes', lambda: dress_mat('Shoes', picture(f'{MH}/clothes/shoes03/shoes03_diffuse.png', 512, (.85, .82, .80), 'shoe_tex'), .38))
body.data.materials.clear(); body.data.materials.append(dress_mat('Skin', picture(f'{MH}/skins/young_asian_male/young_lightskinned_male_diffuse3.png', 1024, (.80, .72, .64), 'skin_tex'), .50))
