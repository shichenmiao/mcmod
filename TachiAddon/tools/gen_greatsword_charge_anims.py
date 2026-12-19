#!/usr/bin/env python3
"""生成「大剑蓄力斩」三套同源动画资源与 Epic Fight data 配置。

用法（在工程根目录或任意目录执行均可）：
    python tools/gen_greatsword_charge_anims.py

输入：libs/epic-fight-20.14.17-mc1.20.1-forge.jar 内的
      assets/epicfight/animmodels/animations/biped/combat/greatsword_auto1.json
输出（全部在 src/main/resources/assets/tachiaddon/animmodels/animations/biped/ 下）：
    greatsword_charge_hold.json         循环蓄力保持（0.0 -> 0.6 -> 1.2s）
    greatsword_charge_pulse.json        阶段切换顿挫（0.30s = 6 tick）
    greatsword_charge_slash.json        蓄力斩重劈（原 greatsword_auto1，1.25s）
    data/greatsword_charge_hold.json    COMPOSITE_LAYER / HIGH / root_upper_joints
    data/greatsword_charge_pulse.json   同上
    data/greatsword_charge_slash.json   trail_effects（0.1 ~ 0.45s，Tool_R）

约定
----
* 动画矩阵是 16 个 float 的行主序 4x4（平移在索引 3/7/11），与本工程 tools/efanim_lib.py 一致。
* 每关节的基准姿态取 greatsword_auto1.json 的 t=0.0833s 帧；若该关节没有 0.0833 关键帧，
  则退而取它的 t=0.0s 帧（即"第 1 帧（0.0833s 或 0.0s）"）。
* hold/pulse 的首尾帧都直接复制同一份基准矩阵，数值逐位相等，保证循环无缝、衔接不跳。
* 偏移旋转在父空间（左乘 3x3 旋转、平移列原样保留）绕 X 轴（Blender Z-up 下的左右轴）进行：
  正角度为后仰，负角度为前倾下沉。角度见 BREATH_DEGREES / PULSE_DEGREES。
"""

from __future__ import annotations

import copy
import json
import math
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAR = ROOT / "libs" / "epic-fight-20.14.17-mc1.20.1-forge.jar"
SRC_ENTRY = "assets/epicfight/animmodels/animations/biped/combat/greatsword_auto1.json"
ANIM_DIR = ROOT / "src/main/resources/assets/tachiaddon/animmodels/animations/biped"
DATA_DIR = ANIM_DIR / "data"

# 原动画的 20 个关节（顺序与 greatsword_auto1.json 一致）
EXPECTED_JOINTS = [
    "Root",
    "Thigh_R",
    "Leg_R",
    "Knee_R",
    "Thigh_L",
    "Leg_L",
    "Knee_L",
    "Torso",
    "Chest",
    "Head",
    "Shoulder_R",
    "Arm_R",
    "Hand_R",
    "Tool_R",
    "Elbow_R",
    "Shoulder_L",
    "Arm_L",
    "Hand_L",
    "Tool_L",
    "Elbow_L",
]

BASE_FRAME_T = 0.0833
HOLD_TIMES = [0.0, 0.6, 1.2]
PULSE_TIMES = [0.0, 0.1, 0.18, 0.30]

# 呼吸起伏：仅这四个关节，中间帧（t=0.6）施加 1.5~2.5° 的小幅旋转
BREATH_DEGREES = {
    "Torso": 2.0,
    "Chest": 1.5,
    "Shoulder_R": -2.5,
    "Shoulder_L": 2.5,
}

# 阶段顿挫：t=0.10 与 t=0.18 施加 15~22° 的明显蓄势下沉/后拉旋转（负角度 = 前倾下沉）
PULSE_DEGREES = {
    "Torso": -18.0,
    "Chest": -18.0,
    "Shoulder_R": -20.0,
    "Shoulder_L": -20.0,
    "Arm_R": -16.0,
    "Arm_L": -16.0,
}

HOLD_DATA = {
    "layer": "COMPOSITE_LAYER",
    "priority": "HIGH",
    "masks": [
        {"livingmotion": "ALL", "type": "root_upper_joints"},
    ],
}

PULSE_DATA = copy.deepcopy(HOLD_DATA)

SLASH_DATA = {
    "trail_effects": [
        {
            "start_time": 0.1,
            "end_time": 0.45,
            "joint": "Tool_R",
            "item_skin_hand": "main_hand",
        },
    ],
}


def pick_base_matrix(track: dict) -> list:
    """取该关节的基准矩阵：优先 t=0.0833 帧，否则 t=0.0 帧。"""
    times = track["time"]
    transforms = track["transform"]
    if len(times) != len(transforms):
        raise ValueError(f"joint {track['name']}: time/transform 长度不一致")
    for wanted in (BASE_FRAME_T, 0.0):
        for t, matrix in zip(times, transforms):
            if abs(t - wanted) < 1.0e-6:
                return copy.deepcopy(matrix)
    raise ValueError(f"joint {track['name']}: 找不到 t={BASE_FRAME_T} 或 t=0.0 的关键帧")


def rotation_x(degrees: float) -> list[list[float]]:
    rad = math.radians(degrees)
    c, s = math.cos(rad), math.sin(rad)
    return [
        [1.0, 0.0, 0.0],
        [0.0, c, -s],
        [0.0, s, c],
    ]


def rotate_in_parent_space(flat: list, degrees: float) -> list[float]:
    """对 4x4 行主序矩阵的 3x3 部分左乘绕 X 轴旋转（父空间旋转），平移列/末行保持不变。"""
    if len(flat) != 16:
        raise ValueError(f"matrix 需要 16 个数，实际 {len(flat)}")
    rows = [[float(flat[r * 4 + c]) for c in range(4)] for r in range(4)]
    rot = rotation_x(degrees)
    out = [[0.0] * 4 for _ in range(4)]

    for i in range(3):
        for j in range(3):
            out[i][j] = sum(rot[i][k] * rows[k][j] for k in range(3))
        out[i][3] = rows[i][3]

    out[3] = [0.0, 0.0, 0.0, 1.0]

    result: list[float] = []
    for r in range(4):
        for c in range(4):
            value = round(out[r][c], 6)
            if value == 0.0:
                value = 0.0  # 避免 -0.0 出现在 JSON 里
            result.append(value)
    return result


def build_hold(base_matrices: dict[str, list]) -> dict:
    tracks = []
    for name in EXPECTED_JOINTS:
        base = copy.deepcopy(base_matrices[name])
        middle = rotate_in_parent_space(base, BREATH_DEGREES[name]) if name in BREATH_DEGREES else copy.deepcopy(base)
        tracks.append({
            "name": name,
            "time": list(HOLD_TIMES),
            "transform": [copy.deepcopy(base), middle, copy.deepcopy(base)],
        })
    return {"animation": tracks}


def build_pulse(base_matrices: dict[str, list], hold: dict) -> dict:
    hold_first = {t["name"]: t["transform"][0] for t in hold["animation"]}
    tracks = []
    for name in EXPECTED_JOINTS:
        base = copy.deepcopy(base_matrices[name])
        if PULSE_DEGREES:
            mid = rotate_in_parent_space(base, PULSE_DEGREES[name]) if name in PULSE_DEGREES else copy.deepcopy(base)
        else:
            mid = copy.deepcopy(base)
        tracks.append({
            "name": name,
            "time": list(PULSE_TIMES),
            "transform": [copy.deepcopy(base), copy.deepcopy(mid), copy.deepcopy(mid), copy.deepcopy(base)],
        })
        if tracks[-1]["transform"][0] != hold_first[name]:
            raise AssertionError(f"pulse {name} 首帧与 hold 首帧不一致")
    return {"animation": tracks}


def build_slash(source_animation: list) -> dict:
    return {"animation": copy.deepcopy(source_animation)}


def verify(hold: dict, pulse: dict, slash: dict, source_animation: list) -> None:
    for label, doc in (("hold", hold), ("pulse", pulse), ("slash", slash)):
        tracks = doc["animation"]
        names = [t["name"] for t in tracks]
        if len(tracks) != 20 or names != EXPECTED_JOINTS:
            raise AssertionError(f"{label}: 关节集合/顺序与预期不一致: {names}")

    hold_first = {}
    for track in hold["animation"]:
        name = track["name"]
        times, transforms = track["time"], track["transform"]
        if times != HOLD_TIMES:
            raise AssertionError(f"hold {name}: time={times}")
        if len(transforms) != 3:
            raise AssertionError(f"hold {name}: transform 数={len(transforms)}")
        if transforms[0] != transforms[2]:
            raise AssertionError(f"hold {name}: 首尾帧矩阵不一致")
        hold_first[name] = transforms[0]
        if name in BREATH_DEGREES:
            if transforms[1] == transforms[0]:
                raise AssertionError(f"hold {name}: 呼吸中间帧没有变化")
        elif transforms[1] != transforms[0]:
            raise AssertionError(f"hold {name}: 非呼吸关节中间帧不应变化")

    for track in pulse["animation"]:
        name = track["name"]
        times, transforms = track["time"], track["transform"]
        if times != PULSE_TIMES:
            raise AssertionError(f"pulse {name}: time={times}")
        if len(transforms) != 4:
            raise AssertionError(f"pulse {name}: transform 数={len(transforms)}")
        if not (transforms[0] == transforms[3] == hold_first[name]):
            raise AssertionError(f"pulse {name}: 首尾帧未与 hold 首帧完全一致")
        if name in PULSE_DEGREES:
            if not (transforms[1] == transforms[2] and transforms[1] != transforms[0]):
                raise AssertionError(f"pulse {name}: 顿挫中间帧缺失或上下不一致")
        elif not (transforms[1] == transforms[2] == transforms[0]):
            raise AssertionError(f"pulse {name}: 非顿挫关节不应变化")

    if slash["animation"] != source_animation:
        raise AssertionError("slash: animation 数组与原 greatsword_auto1 不一致")
    duration = max(max(track["time"]) for track in slash["animation"])
    if abs(duration - 1.25) > 1.0e-6:
        raise AssertionError(f"slash: 时长应为 1.25s，实际 {duration}")

    for degrees in BREATH_DEGREES.values():
        if not (0.5 <= abs(degrees) <= 3.0):
            raise AssertionError(f"呼吸角度 {degrees} 超出小幅范围")
    for degrees in PULSE_DEGREES.values():
        if not (15.0 <= abs(degrees) <= 22.0):
            raise AssertionError(f"顿挫角度 {degrees} 超出 15~22° 范围")


def write_json(path: Path, doc: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def main() -> None:
    if not JAR.exists():
        raise FileNotFoundError(f"找不到 Epic Fight jar: {JAR}")
    with zipfile.ZipFile(JAR) as jar:
        source = json.loads(jar.read(SRC_ENTRY).decode("utf-8"))
    source_animation = source["animation"]
    if len(source_animation) != 20:
        raise AssertionError(f"greatsword_auto1 应有 20 个关节，实际 {len(source_animation)}")
    if [track["name"] for track in source_animation] != EXPECTED_JOINTS:
        raise AssertionError("greatsword_auto1 的关节集合/顺序与预期不一致")

    base_matrices = {track["name"]: pick_base_matrix(track) for track in source_animation}
    if len(base_matrices) != 20:
        raise AssertionError(f"提取到 {len(base_matrices)} 个关节，预期 20 个")

    hold = build_hold(base_matrices)
    pulse = build_pulse(base_matrices, hold)
    slash = build_slash(source_animation)
    verify(hold, pulse, slash, source_animation)

    write_json(ANIM_DIR / "greatsword_charge_hold.json", hold)
    write_json(ANIM_DIR / "greatsword_charge_pulse.json", pulse)
    write_json(ANIM_DIR / "greatsword_charge_slash.json", slash)

    write_json(DATA_DIR / "greatsword_charge_hold.json", HOLD_DATA)
    write_json(DATA_DIR / "greatsword_charge_pulse.json", PULSE_DATA)
    write_json(DATA_DIR / "greatsword_charge_slash.json", SLASH_DATA)

    print(
        "GREATSWORD_ANIM_GEN_OK joints=20 "
        f"hold={len(hold['animation'])}x3frames@{HOLD_TIMES} "
        f"pulse={len(pulse['animation'])}x4frames@{PULSE_TIMES} "
        f"slash_duration={max(max(t['time']) for t in slash['animation'])}s"
    )
    print(f"output_dir={ANIM_DIR}")


if __name__ == "__main__":
    main()
