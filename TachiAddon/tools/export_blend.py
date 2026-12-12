"""把 EF 动画导出成可以直接双击打开的 .blend（逐帧 Shape Key + 时间轴播放）。

为什么用 Shape Key 而不是骨骼：EF 的动画是「烘焙过的蒙皮结果」，用逐帧顶点做
Shape Key 能 1:1 还原游戏里的姿态，也不会因为骨骼 roll/约束在 Blender 里跑偏。
16 帧 × 260 顶点对 Blender 毫无压力。

用法：blender_rt_headless(script_file=..., args="battojutsu_dash:24")
      产物：preview/blend/<动画名>.blend
"""

import os
import sys

import bpy
import numpy as np
from mathutils import Vector

sys.path.insert(0, r"D:\我的世界\做mod\TachiAddon\tools")
from efanim_lib import EFAnimation, find  # noqa: E402
from render_efanim import JOINT_COLORS, add_lighting, add_stage, parse_args, setup_camera  # noqa: E402

OUT_DIR = r"D:\我的世界\做mod\TachiAddon\preview\blend"


def iter_fcurves(action):
    """Blender 5.x 用 slotted/layered action，`Action.fcurves` 已经不存在；
    旧 API 还在的话直接用，否则从 layers/strips/channelbag 里捞。"""
    if hasattr(action, "fcurves"):
        return list(action.fcurves)
    out = []
    for layer in getattr(action, "layers", []):
        for strip in getattr(layer, "strips", []):
            for slot in getattr(action, "slots", []):
                bag = strip.channelbag(slot) if hasattr(strip, "channelbag") else None
                if bag:
                    out.extend(bag.fcurves)
    return out


def build_shapekey_actor(anim, nframes):
    """每个采样帧一个 Shape Key，时间轴上用 CONSTANT 插值切开，播放即逐帧动画。"""
    dominant = [int(js[int(np.argmax(ws))]) for js, ws in anim.influences]

    mesh = bpy.data.meshes.new("ef_biped")
    mesh.from_pydata(anim.positions.tolist(), [], [tuple(f) for f in anim.faces.tolist()])
    mesh.update()

    mat_index = {}
    for name in anim.joints:
        mat = bpy.data.materials.new(f"j_{name}")
        r, g, b = JOINT_COLORS.get(name, (0.7, 0.7, 0.7))
        mat.use_nodes = True
        bsdf = mat.node_tree.nodes.get("Principled BSDF")
        if bsdf:
            bsdf.inputs["Base Color"].default_value = (r, g, b, 1.0)
            bsdf.inputs["Roughness"].default_value = 0.75
        mesh.materials.append(mat)
        mat_index[name] = len(mesh.materials) - 1

    for poly in mesh.polygons:
        votes = {}
        for vi in poly.vertices:
            jn = anim.joints[dominant[vi]]
            votes[jn] = votes.get(jn, 0) + 1
        poly.material_index = mat_index[max(votes, key=votes.get)]

    obj = bpy.data.objects.new("ef_biped", mesh)
    bpy.context.collection.objects.link(obj)
    obj.shape_key_add(name="Basis", from_mix=False)

    times = [anim.duration * i / max(1, nframes - 1) for i in range(nframes)]
    keys = []
    for i, t in enumerate(times):
        kb = obj.shape_key_add(name=f"f{i:02d}_t{t:.2f}", from_mix=False)
        verts = anim.skin(t)
        for vi in range(len(verts)):
            kb.data[vi].co = Vector((float(verts[vi][0]), float(verts[vi][1]), float(verts[vi][2])))
        keys.append(kb)

    for i, kb in enumerate(keys):
        for j in range(nframes):
            kb.value = 1.0 if i == j else 0.0
            kb.keyframe_insert("value", frame=j + 1)

    action = obj.data.shape_keys.animation_data.action
    for fc in iter_fcurves(action):
        for kp in fc.keyframe_points:
            kp.interpolation = "CONSTANT"  # 逐帧切换，别做线性混合（否则会「糊成一团」）

    scene = bpy.context.scene
    scene.frame_start = 1
    scene.frame_end = nframes
    return obj, times


def main():
    specs, _ = parse_args()
    os.makedirs(OUT_DIR, exist_ok=True)
    made = []
    for name, nframes in specs:
        anim = EFAnimation(find(name))
        bpy.ops.wm.read_factory_settings(use_empty=True)
        obj, times = build_shapekey_actor(anim, nframes)

        ys = [anim.root_world(t)[1] for t in times]
        setup_camera((max(ys) + min(ys)) / 2, max(6.0, max(ys) - min(ys) + 3.2))
        add_stage(anim, nframes)
        add_lighting()

        safe = name.replace("/", "_").replace("\\", "_")
        path = os.path.join(OUT_DIR, f"{safe}.blend")
        bpy.ops.wm.save_as_mainfile(filepath=path)
        made.append({"name": name, "blend": path, "frames": nframes, "duration": anim.duration,
                     "travel": round(float(ys[-1] - ys[0]), 3)})
        print(f"BLEND {name} -> {path}")

    import json

    print("HEADLESS " + json.dumps({"ok": True, "blends": made}, ensure_ascii=False))


if __name__ == "__main__":
    main()
