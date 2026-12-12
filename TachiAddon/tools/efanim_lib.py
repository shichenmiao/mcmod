"""Epic Fight 动画 JSON 解析 + CPU 蒙皮，用来在 Blender 里预览「动画效果」。

为什么需要这个：EF 没有可导入 Blender 的 FBX/GLB，动画数据藏在
`assets/<ns>/animmodels/animations/**/*.json`（关键帧）与
`animmodels/entity/biped.json`（骨架 + 网格 + 蒙皮权重）里。

坐标系与矩阵约定
----------------
* json 里的 positions / armature rest 都是 **Blender 坐标（Z-up）**：
  `SkinnedMesh#toJsonObject` 导出顶点时做过 MINECRAFT_TO_BLENDER_COORD，导入侧再转回去。
* transform 是 16 个 float 的 **列主序** 矩阵（JOML/OpenMatrix4f），
  `reshape(4,4, order='F')` 后平移落在第 4 列。

蒙皮（照抄 SkinnedMesh#drawPosed:198-220）
-----------------------------------------
    poseWorld_j = poseWorld_parent @ restLocal_j @ animLocal_j
    skin_j      = poseWorld_j @ inverse(restWorld_j)
    v'          = Σ weight_j * skin_j @ v

合成顺序来自 AnimationTransformEntry.BINDING_PRIORITY：
parent → joint_local_transform → animation_transform。

⚠ 坑：EF 原版动画 json（如 epicfight:biped/skill/battojutsu_dash.json）**只有 animation 数组**，
没有 armature / vertices；骨架与网格必须从 entity/biped.json 借。cdmoveset 的动画自带
完整结构，但游戏里同样跑在 BIPED 骨架上，所以这里统一用 biped.json 才能还原真实效果。
"""

import json
import math
from pathlib import Path

import numpy as np

# EF 的共享骨架 + 网格（Armatures.BIPED → assets/epicfight/animmodels/entity/biped.json）
EF_BIPED_MESH = Path(
    r"D:\我的世界\做mod\_efsrc\epicfight\assets\epicfight\animmodels\entity\biped.json"
)


def _mat(flat_16):
    """json 里的 16 个数是 **行主序** 存的（M[i][j] = arr[i*4+j]，平移在 arr[3]/[7]/[11]），
    reshape 后第 4 列即平移，配合列向量 v' = M @ v 使用。

    ⚠ 坑：一开始按列主序 reshape(order='F') 解析，平移会跑到最后一行，
    表现为「所有关节世界位置恒为原点、人物变成一坨」。
    """
    return np.array(flat_16, dtype=np.float64).reshape(4, 4)


def _quat_from_mat(r):
    """3x3 旋转矩阵 → (w, x, y, z)；数值退化时回退单位四元数。"""
    m = r
    tr = m[0, 0] + m[1, 1] + m[2, 2]
    if tr > 0.0:
        s = math.sqrt(tr + 1.0) * 2.0
        w, x, y, z = 0.25 * s, (m[2, 1] - m[1, 2]) / s, (m[0, 2] - m[2, 0]) / s, (m[1, 0] - m[0, 1]) / s
    elif m[0, 0] > m[1, 1] and m[0, 0] > m[2, 2]:
        s = math.sqrt(1.0 + m[0, 0] - m[1, 1] - m[2, 2]) * 2.0
        w, x, y, z = (m[2, 1] - m[1, 2]) / s, 0.25 * s, (m[0, 1] + m[1, 0]) / s, (m[0, 2] + m[2, 0]) / s
    elif m[1, 1] > m[2, 2]:
        s = math.sqrt(1.0 + m[1, 1] - m[0, 0] - m[2, 2]) * 2.0
        w, x, y, z = (m[0, 2] - m[2, 0]) / s, (m[0, 1] + m[1, 0]) / s, 0.25 * s, (m[1, 2] + m[2, 1]) / s
    else:
        s = math.sqrt(1.0 + m[2, 2] - m[0, 0] - m[1, 1]) * 2.0
        w, x, y, z = (m[1, 0] - m[0, 1]) / s, (m[0, 2] + m[2, 0]) / s, (m[1, 2] + m[2, 1]) / s, 0.25 * s
    q = np.array([w, x, y, z], dtype=np.float64)
    n = np.linalg.norm(q)
    return q / n if n > 1e-9 else np.array([1.0, 0.0, 0.0, 0.0])


def _mat_from_quat(q):
    w, x, y, z = q
    return np.array(
        [
            [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
            [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
            [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)],
        ],
        dtype=np.float64,
    )


def _slerp(q0, q1, a):
    d = float(np.dot(q0, q1))
    if d < 0.0:  # 走短弧，否则关节会「绕远路」反转
        q1, d = -q1, -d
    if d > 0.9995:
        q = q0 + a * (q1 - q0)
        return q / np.linalg.norm(q)
    th0 = math.acos(max(-1.0, min(1.0, d)))
    th = th0 * a
    return q0 * (math.sin(th0 - th) / math.sin(th0)) + q1 * (math.sin(th) / math.sin(th0))


def _decompose(m):
    t = m[:3, 3].copy()
    r = m[:3, :3].copy()
    s = np.linalg.norm(r, axis=0)
    s[s < 1e-12] = 1.0
    return t, _quat_from_mat(r / s), s


def _compose(t, q, s):
    m = np.eye(4)
    m[:3, :3] = _mat_from_quat(q) @ np.diag(s)  # T·R·S，与 JointTransform#toMatrix 一致
    m[:3, 3] = t
    return m


def _parse_faces(vertices_json):
    """把两种网格格式统一成 (N,3) 的 position 索引三角形。

    - EF 新格式：vertices.parts[part] = {stride:3, array:[pos,uv,normal, ...]}，已三角化
    - cdmoveset 旧格式：vertices.indices 同样是三元组，但按四边形（每 4 顶点一个面）
    """
    tris = []
    if "parts" in vertices_json:
        for part in vertices_json["parts"].values():
            arr = part["array"]
            stride = int(part.get("stride", 3))
            idx = [arr[i] for i in range(0, len(arr), stride)]
            for i in range(0, len(idx) - 2, 3):
                tris.append((idx[i], idx[i + 1], idx[i + 2]))
    elif "indices" in vertices_json:
        arr = vertices_json["indices"]["array"]
        stride = int(vertices_json["indices"].get("stride", 3))
        idx = [arr[i] for i in range(0, len(arr), stride)]
        if len(idx) >= 4 and len(idx) % 4 == 0:
            for i in range(0, len(idx), 4):
                a, b, c, d = idx[i : i + 4]
                tris.append((a, b, c))
                tris.append((a, c, d))
        else:
            for i in range(0, len(idx) - 2, 3):
                tris.append((idx[i], idx[i + 1], idx[i + 2]))
    return np.array(tris, dtype=np.int64).reshape(-1, 3)


class EFAnimation:
    def __init__(self, path, mesh=None):
        """path = 动画 json（可只含 animation）；mesh = 骨架/网格 json，默认 EF 的 biped。"""
        self.path = str(path)
        with open(path, "r", encoding="utf-8") as f:
            anim_json = json.load(f)

        mesh_path = Path(mesh) if mesh else EF_BIPED_MESH
        with open(mesh_path, "r", encoding="utf-8") as f:
            base = json.load(f)
        self.mesh_path = str(mesh_path)

        # ---------- 骨架 ----------
        arm = base["armature"]
        self.joints = list(arm["joints"])
        self.joint_index = {n: i for i, n in enumerate(self.joints)}
        self.parent = {}
        self.rest_local = {}

        def walk(node, parent_name):
            name = node["name"]
            self.parent[name] = parent_name
            self.rest_local[name] = _mat(node["transform"])
            for child in node.get("children") or []:
                walk(child, name)

        for root in arm["hierarchy"]:
            walk(root, None)

        # ---------- 关键帧 ----------
        self.tracks = {}
        for a in anim_json.get("animation") or []:
            times = np.array(a["time"], dtype=np.float64)
            mats = np.array([_mat(t) for t in a["transform"]])
            self.tracks[a["name"]] = (times, mats)
        self.duration = max((float(tr[0][-1]) for tr in self.tracks.values()), default=0.0)

        # ---------- 网格 + 蒙皮权重 ----------
        v = base["vertices"]
        self.positions = np.array(v["positions"]["array"], dtype=np.float64).reshape(-1, 3)
        self.faces = _parse_faces(v)
        self.vcounts = np.array(v["vcounts"]["array"], dtype=np.int64)
        self.weight_values = np.array(v["weights"]["array"], dtype=np.float64)
        vind = np.array(v["vindices"]["array"], dtype=np.int64)

        self.influences = []
        k = 0
        for c in self.vcounts:
            js, ws = [], []
            for _ in range(int(c)):
                js.append(int(vind[k * 2]))
                ws.append(float(self.weight_values[int(vind[k * 2 + 1])]))
                k += 1
            total = sum(ws) or 1.0
            self.influences.append((np.array(js, dtype=np.int64), np.array(ws) / total))

        self._rest_world = None

    # ------------------------------------------------------------------ 采样
    def _sample(self, joint, t):
        """关节在 t 时刻的动画局部矩阵；无轨道 → 单位矩阵。"""
        track = self.tracks.get(joint)
        if track is None:
            return np.eye(4)
        times, mats = track
        if t <= times[0]:
            return mats[0]
        if t >= times[-1]:
            return mats[-1]
        i1 = int(np.searchsorted(times, t))
        i0 = i1 - 1
        span = times[i1] - times[i0]
        a = 0.0 if span <= 0 else (t - times[i0]) / span
        t0, q0, s0 = _decompose(mats[i0])
        t1, q1, s1 = _decompose(mats[i1])
        return _compose(t0 + (t1 - t0) * a, _slerp(q0, q1, a), s0 + (s1 - s0) * a)

    def rest_world(self):
        if self._rest_world is None:
            out = {}

            def rec(name):
                if name in out:
                    return out[name]
                p = self.parent[name]
                out[name] = (np.eye(4) if p is None else rec(p)) @ self.rest_local[name]
                return out[name]

            for n in self.joints:
                rec(n)
            self._rest_world = out
        return self._rest_world

    def pose_world(self, t):
        """t 时刻关节世界矩阵。

        ⚠ 关键：EF 动画 json 里的关键帧矩阵是 **完整的局部变换**（已烘焙进 rest），
        所以要「替换」rest 而不是「叠加」。叠加（parent @ restLocal @ anim）会让旋转算两遍，
        实测后果：身高从 2.0 压成 1.36、整个人沿 -y 翻转（见 tools/_probe_modes.py 的对照）。
        没有动画轨道的关节才回退到 restLocal。
        """
        out = {}

        def rec(name):
            if name in out:
                return out[name]
            p = self.parent[name]
            base = np.eye(4) if p is None else rec(p)
            local = self._sample(name, t) if name in self.tracks else self.rest_local[name]
            out[name] = base @ local
            return out[name]

        for n in self.joints:
            rec(n)
        return out

    # ------------------------------------------------------------------ 蒙皮
    def skin(self, t):
        """(N,3) 顶点，Blender 坐标系。"""
        pose = self.pose_world(t)
        rest = self.rest_world()
        skin_mats = {j: pose[j] @ np.linalg.inv(rest[j]) for j in self.joints}
        out = np.empty_like(self.positions)
        for i, (js, ws) in enumerate(self.influences):
            v = np.append(self.positions[i], 1.0)
            acc = np.zeros(3)
            for j, w in zip(js, ws):
                acc += w * (skin_mats[self.joints[int(j)]] @ v)[:3]
            out[i] = acc
        return out

    def bounds(self, t):
        p = self.skin(t)
        return p.min(axis=0), p.max(axis=0)

    def root_world(self, t):
        """Root 关节世界平移（判断前冲距离用）。"""
        return self.pose_world(t)["Root"][:3, 3].copy()


def find(name_or_path):
    """按短名在 _efsrc 里找动画 json；传路径则原样返回。"""
    p = Path(name_or_path)
    if p.exists():
        return p
    roots = [
        Path(r"D:\我的世界\做mod\_efsrc\epicfight\assets\epicfight\animmodels\animations"),
        Path(r"D:\我的世界\做mod\_efsrc\cdmoveset\assets\cdmoveset\animmodels\animations"),
        Path(r"D:\我的世界\做mod\TachiAddon\src\main\resources\assets\tachiaddon\animmodels\animations"),
    ]
    for root in roots:
        for hit in root.rglob(f"{name_or_path}.json"):
            if hit.parent.name != "data":
                return hit
    raise FileNotFoundError(name_or_path)


if __name__ == "__main__":
    import sys

    for arg in sys.argv[1:] or ["battojutsu_dash"]:
        anim = EFAnimation(find(arg))
        lo, hi = anim.bounds(0.0)
        print(
            f"[{arg}] joints={len(anim.joints)} verts={len(anim.positions)} tris={len(anim.faces)} "
            f"duration={anim.duration:.4f} tracks={len(anim.tracks)}"
        )
        print(
            f"  t=0    bbox x[{lo[0]:+.2f},{hi[0]:+.2f}] y[{lo[1]:+.2f},{hi[1]:+.2f}] z[{lo[2]:+.2f},{hi[2]:+.2f}]"
        )
        for t in (0.0, anim.duration * 0.5, anim.duration):
            r = anim.root_world(t)
            print(f"  t={t:5.2f} root=({r[0]:+.3f},{r[1]:+.3f},{r[2]:+.3f})")
