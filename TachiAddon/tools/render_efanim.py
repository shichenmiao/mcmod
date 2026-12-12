"""在 Blender 里把 Epic Fight 的动画 json 渲染成预览帧。

用法（headless）：
    blender_rt_headless(script_file=r"...\render_efanim.py", args="battojutsu_dash:16")

参数格式：`<动画短名>:<帧数>`，可给多个；`outdir=<路径>` 或裸路径指定输出目录。
产物：<outdir>/<动画短名>/f00.png ... 以及 meta.json（每帧 Root 位置，供拼图脚本标注）。

渲染器优先 Workbench，找不到就 EEVEE（Blender 5.x 的枚举里没有 BLENDER_WORKBENCH，
所以实际走 EEVEE；EEVEE 必须自己给灯，否则全黑）。
"""

import json
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Vector

sys.path.insert(0, r"D:\我的世界\做mod\TachiAddon\tools")
from efanim_lib import EFAnimation, find  # noqa: E402

DEFAULT_OUT = r"D:\我的世界\做mod\TachiAddon\preview"

# 关节 → 颜色（按部位分组，方便一眼分辨四肢）
JOINT_COLORS = {
    "Root": (0.35, 0.35, 0.38),
    "Torso": (0.28, 0.42, 0.72),
    "Chest": (0.32, 0.48, 0.82),
    "Head": (0.86, 0.72, 0.55),
    "Shoulder_R": (0.85, 0.42, 0.28),
    "Arm_R": (0.92, 0.52, 0.32),
    "Hand_R": (0.96, 0.66, 0.42),
    "Elbow_R": (0.88, 0.48, 0.30),
    "Tool_R": (0.85, 0.85, 0.88),
    "Shoulder_L": (0.72, 0.62, 0.22),
    "Arm_L": (0.82, 0.72, 0.28),
    "Hand_L": (0.88, 0.80, 0.36),
    "Elbow_L": (0.78, 0.68, 0.24),
    "Tool_L": (0.80, 0.80, 0.84),
    "Thigh_R": (0.30, 0.62, 0.42),
    "Leg_R": (0.24, 0.54, 0.36),
    "Knee_R": (0.20, 0.46, 0.30),
    "Thigh_L": (0.42, 0.72, 0.52),
    "Leg_L": (0.34, 0.62, 0.44),
    "Knee_L": (0.28, 0.54, 0.38),
}


def parse_args():
    """解析 `name:n` 规格。headless 工具还会把 outdir 追加进 sys.argv，
    所以要能识别「纯路径」参数并把它当 outdir，而不是当成 `name:n`。"""
    argv = sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else []
    specs, outdir = [], DEFAULT_OUT
    for a in argv:
        if a.startswith("outdir="):
            outdir = a.split("=", 1)[1]
            continue
        # ⚠ 顺序要紧：先认 `name:帧数`，再认路径。否则 `biped/living/idle:2`
        #   会被 "含 /" 规则误判成 outdir。
        if ":" in a and a.rsplit(":", 1)[1].isdigit():
            name, n = a.rsplit(":", 1)
            specs.append((name, int(n)))
        elif "\\" in a or "/" in a:
            outdir = a
        else:
            specs.append((a, 12))
    return specs or [("battojutsu_dash", 12)], outdir


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)


def pick_engine(scene):
    engines = {e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items}
    for want in ("BLENDER_WORKBENCH", "BLENDER_EEVEE_NEXT", "BLENDER_EEVEE", "CYCLES"):
        if want in engines:
            scene.render.engine = want
            return want
    return scene.render.engine


def build_actor(anim):
    """按「顶点主导关节」给面上色，建出可分块辨认的人偶。"""
    dominant = []
    for js, ws in anim.influences:
        dominant.append(int(js[int(np.argmax(ws))]))  # 权重最大的骨骼

    mesh = bpy.data.meshes.new("ef_biped")
    mesh.from_pydata(anim.positions.tolist(), [], [tuple(f) for f in anim.faces.tolist()])
    mesh.update()

    mat_index = {}
    for i, name in enumerate(anim.joints):
        mat = bpy.data.materials.new(f"j_{name}")
        r, g, b = JOINT_COLORS.get(name, (0.7, 0.7, 0.7))
        mat.diffuse_color = (r, g, b, 1.0)
        mat.use_nodes = True
        bsdf = mat.node_tree.nodes.get("Principled BSDF")
        if bsdf:
            bsdf.inputs["Base Color"].default_value = (r, g, b, 1.0)
            bsdf.inputs["Roughness"].default_value = 0.75
        mesh.materials.append(mat)
        mat_index[name] = i

    for poly in mesh.polygons:
        votes = {}
        for vi in poly.vertices:
            jn = anim.joints[dominant[vi]]
            votes[jn] = votes.get(jn, 0) + 1
        best = max(votes, key=votes.get)
        poly.material_index = mat_index[best]

    obj = bpy.data.objects.new("ef_biped", mesh)
    bpy.context.collection.objects.link(obj)
    return obj


def add_stage(anim, frames):
    """地面 + 每格刻度条；Y=0 是起跑线（+Y 为前进方向）。"""
    bpy.ops.mesh.primitive_plane_add(size=60, location=(0, 4, -0.01))
    floor = bpy.context.active_object
    floor.name = "floor"
    mat = bpy.data.materials.new("floor")
    mat.diffuse_color = (0.16, 0.17, 0.19, 1.0)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (0.16, 0.17, 0.19, 1.0)
    floor.data.materials.append(mat)

    mat_bar = bpy.data.materials.new("bar")
    mat_bar.diffuse_color = (0.55, 0.58, 0.62, 1.0)
    mat_bar.use_nodes = True
    b = mat_bar.node_tree.nodes.get("Principled BSDF")
    if b:
        b.inputs["Base Color"].default_value = (0.55, 0.58, 0.62, 1.0)

    for i in range(0, 13):
        bpy.ops.mesh.primitive_cube_add(size=1, location=(0, i, 0.006))
        bar = bpy.context.active_object
        bar.scale = (0.75, 0.018, 0.007)
        if i == 0:
            m = bpy.data.materials.new("start_line")
            m.diffuse_color = (0.95, 0.72, 0.25, 1.0)
            m.use_nodes = True
            nb = m.node_tree.nodes.get("Principled BSDF")
            if nb:
                nb.inputs["Base Color"].default_value = (0.95, 0.72, 0.25, 1.0)
                nb.inputs["Emission Color"].default_value = (0.95, 0.72, 0.25, 1.0)
                nb.inputs["Emission Strength"].default_value = 1.5
            bar.data.materials.append(m)
        else:
            bar.data.materials.append(mat_bar)


def add_lighting():
    """EEVEE 没有光源就是全黑（Blender 5.x 的 engine 枚举里没有 Workbench），
    所以显式给一盏太阳光 + 世界环境光。"""
    scene = bpy.context.scene
    world = bpy.data.worlds.new("preview_world")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes.get("Background")
    if bg:
        bg.inputs[0].default_value = (0.13, 0.15, 0.18, 1.0)
        bg.inputs[1].default_value = 1.2

    bpy.ops.object.light_add(type="SUN", location=(5, -4, 12))
    key = bpy.context.active_object
    key.data.energy = 4.0
    key.data.angle = math.radians(8)
    key.rotation_euler = (math.radians(48), math.radians(6), math.radians(28))

    bpy.ops.object.light_add(type="AREA", location=(-7, 6, 7))
    fill = bpy.context.active_object
    fill.data.energy = 900
    fill.data.size = 10
    fill.rotation_euler = (math.radians(55), 0, math.radians(-140))


def setup_camera(center_y, span):
    bpy.ops.object.camera_add(location=(9.0, center_y + 2.0, 3.6))
    cam = bpy.context.active_object
    cam.data.type = "ORTHO"
    cam.data.ortho_scale = span
    direction = Vector((0, center_y, 1.0)) - cam.location
    cam.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    bpy.context.scene.camera = cam
    return cam


def render_frame(anim, obj, t, path, res=(1280, 720)):
    verts = anim.skin(t)
    for i, v in enumerate(verts):
        obj.data.vertices[i].co = Vector((float(v[0]), float(v[1]), float(v[2])))
    obj.data.update()

    scene = bpy.context.scene
    scene.render.resolution_x, scene.render.resolution_y = res
    scene.render.resolution_percentage = 100
    scene.render.filepath = path
    scene.render.image_settings.file_format = "PNG"
    bpy.ops.render.render(write_still=True)


def main():
    specs, outdir = parse_args()
    os.makedirs(outdir, exist_ok=True)
    meta_path = os.path.join(outdir, "meta.json")
    # 合并已有 meta：增量渲染（比如只补一个 idle 做参考）不会把之前的结果冲掉
    meta = {}
    if os.path.exists(meta_path):
        try:
            with open(meta_path, "r", encoding="utf-8") as f:
                meta = json.load(f)
        except Exception:
            meta = {}

    for name, nframes in specs:
        anim = EFAnimation(find(name))
        reset_scene()
        scene = bpy.context.scene
        engine = pick_engine(scene)
        if engine == "BLENDER_WORKBENCH":
            scene.display.shading.light = "STUDIO"
            scene.display.shading.color_type = "MATERIAL"
            scene.display.shading.show_shadows = True
            scene.display.shading.show_cavity = True
            scene.display.render_aa = "8"
            scene.display.shading.background_type = "VIEWPORT"
            scene.display.shading.background_color = (0.09, 0.10, 0.12)
        elif engine == "CYCLES":
            scene.cycles.samples = 32

        # 用位移范围决定相机跨度：原地动画取近景，长距离冲刺取全景
        ys = [anim.root_world(t)[1] for t in np.linspace(0, anim.duration, 24)]
        span_y = max(ys) - min(ys)
        center_y = (max(ys) + min(ys)) / 2
        cam_span = max(6.0, span_y + 3.2)

        obj = build_actor(anim)
        add_stage(anim, nframes)
        add_lighting()
        setup_camera(center_y, cam_span)

        out = os.path.join(outdir, name.replace("/", "_").replace("\\", "_"))
        os.makedirs(out, exist_ok=True)
        frames = []
        for i in range(nframes):
            t = anim.duration * i / max(1, nframes - 1)
            root = anim.root_world(t)
            png = os.path.join(out, f"f{i:02d}.png")
            render_frame(anim, obj, t, png)
            frames.append({"i": i, "t": round(t, 4), "png": png, "root_y": round(float(root[1]), 3)})
        meta[name] = {
            "engine": engine,
            "duration": anim.duration,
            "travel": round(float(ys[-1] - ys[0]), 3),
            "frames": frames,
        }
        print(f"RENDERED {name} engine={engine} frames={len(frames)} travel={meta[name]['travel']}")

    with open(meta_path, "w", encoding="utf-8") as f:
        json.dump(meta, f, ensure_ascii=False, indent=2)
    print("HEADLESS " + json.dumps({"ok": True, "rendered": [s[0] for s in specs]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
