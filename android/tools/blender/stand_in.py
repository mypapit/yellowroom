"""Gives the web version's character Idle/Walk/Run clips so it can stand in until the new office worker replaces it."""
import bpy, sys, os, math
a = sys.argv[sys.argv.index('--') + 1:]; bpy.ops.wm.read_factory_settings(use_empty=True); bpy.ops.import_scene.gltf(filepath=os.path.abspath(a[0]))
P = {n: bpy.data.objects[n] for n in ('ArmLPivot', 'ArmRPivot', 'LegLPivot', 'LegRPivot')}; bpy.context.scene.render.fps = 30
ad = {}
for name, n, amp in (('Idle', 60, 1), ('Walk', 30, 26), ('Run', 20, 40)):
    for k, o in P.items():
        o.rotation_mode = 'XYZ'; o.animation_data_create(); act = bpy.data.actions.new(f'{name}_{k}'); o.animation_data.action = act
        s = 1 if k in ('ArmLPivot', 'LegRPivot') else -1
        for f in range(0, n + 1, max(1, n // 10)): o.rotation_euler.x = math.radians(amp * s * math.sin(2 * math.pi * f / n)); o.keyframe_insert('rotation_euler', frame=f)
        t = o.animation_data.nla_tracks.new(); t.name = name; t.strips.new(name, 0, act); o.animation_data.action = None
bpy.ops.export_scene.gltf(filepath=os.path.abspath(a[1]), export_format='GLB', export_animation_mode='NLA_TRACKS')
