"""Icons: the pocong's face over worn yellow wallpaper. Usage: blender -b -P icon.py -- OUT_DIR ASSETS
Writes icon_front.png and icon_back.png (432 px, 108 dp launcher layers) and store_icon.png (512 px, full square, for Google Play)."""
import bpy, sys, os
import numpy as np
from mathutils import Vector
OUT, A = [os.path.abspath(p) for p in sys.argv[sys.argv.index('--') + 1:][:2]]; bpy.ops.wm.read_factory_settings(use_empty=True); s = bpy.context.scene; D = bpy.data; os.makedirs(OUT, exist_ok=True)
bpy.ops.import_scene.gltf(filepath=A + '/models/pocong.glb')
arm = [o for o in D.objects if o.type == 'ARMATURE'][0]; arm.animation_data.action = [a for a in D.actions if 'Idle' in a.name][0]; s.frame_set(1)
for o in D.objects:
    if o.name.startswith('Icosphere'): o.hide_render = True
def light(loc, e, size, c, at=(0, 0, 1.6)): l = D.lights.new('L', 'AREA'); l.energy = e; l.size = size; l.color = c; o = D.objects.new('L', l); o.location = loc; s.collection.objects.link(o); o.rotation_euler = (Vector(at) - o.location).to_track_quat('-Z', 'Y').to_euler()
light((.55, -1.6, 1.1), 62, .5, (1, .86, .56)); light((-.5, -1.7, 1.9), 30, .5, (1, .95, .85)); light((-1.2, .5, 2.2), 60, .4, (.85, .92, 1)); light((1.1, .6, 1.9), 70, .4, (1, .74, .36))
c = D.objects.new('C', D.cameras.new('C')); s.collection.objects.link(c); s.camera = c; c.data.lens = 85; c.data.sensor_width = 36
s.render.engine = 'CYCLES'; p = bpy.context.preferences.addons['cycles'].preferences; p.compute_device_type = 'OPTIX'; p.refresh_devices()
for d in p.devices: d.use = d.type == 'OPTIX'
s.cycles.device = 'GPU'; s.cycles.samples = 96; s.cycles.use_denoising = True; s.render.film_transparent = True; s.render.image_settings.file_format = 'PNG'; s.render.image_settings.color_mode = 'RGBA'; s.view_settings.view_transform = 'Standard'
def shoot(path, px, frame, mid):
    """Renders a square [frame] metres tall centred on height [mid]."""
    dist = frame * 85 / 36; c.location = (0, -dist - .15, mid - .05); c.rotation_euler = (Vector((0, -.15, mid)) - c.location).to_track_quat('-Z', 'Y').to_euler()
    s.render.resolution_x = s.render.resolution_y = px; s.render.filepath = path; bpy.ops.render.render(write_still=True)
    i = D.images.load(path); q = np.array(i.pixels, np.float32).reshape(px, px, 4); r = q[..., :3]; q[..., :3] = np.clip(r + (r * r * (3 - 2 * r) - r) * .8, 0, 1)       # deeper sockets
    save(path, q); return q
def wall(px, repeat):
    w = D.images.load(A + '/textures/wall_a_c.jpg', check_existing=True); n = w.size[0]; q = np.array(w.pixels, np.float32).reshape(w.size[1], n, 4); k = max(1, int(n * repeat) // px); m = px * k
    q = q[:m, :m, :3].reshape(px, k, px, k, 3).mean((1, 3)); y, x = np.mgrid[-1:1:px * 1j, -1:1:px * 1j]
    return np.clip(q * (1.22 - .42 * np.clip(np.hypot(x, y), 0, 1.3))[..., None] * np.array([1.04, 1, .86]), 0, 1)     # a pool of light; corners stay yellow
def save(path, a):
    n = a.shape[0]; q = np.ones((n, n, 4), np.float32); q[..., :a.shape[2]] = a; o = D.images.new('b', n, n, alpha=True); o.pixels = q.ravel(); o.filepath_raw = path; o.file_format = 'PNG'; o.save()

e = lambda k, d: float(os.environ.get(k, d))
shoot(OUT + '/icon_front.png', 432, e('FF', .92), e('FM', 1.70)); save(OUT + '/icon_back.png', wall(432, .42))
f = shoot(OUT + '/store_front.png', 512, e('SF', .60), e('SM', 1.71)); b = wall(512, .42); al = f[..., 3:]
save(OUT + '/store_icon.png', f[..., :3] * al + b * (1 - al))
