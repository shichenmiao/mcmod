"""Convert an Epic Fight 20-joint animation JSON into tachiaddon.stickman.v1 JSON.

Usage:
    python tools/stickman_studio/ef_to_stickman.py <input_ef_anim.json> <output.stickman.json> [--step 6] [--name anim_name]
"""
import argparse
import json
import math
from pathlib import Path

PARENTS = {
    "Root": None,
    "Thigh_R": "Root", "Leg_R": "Thigh_R", "Knee_R": "Thigh_R",
    "Thigh_L": "Root", "Leg_L": "Thigh_L", "Knee_L": "Thigh_L",
    "Torso": "Root", "Chest": "Torso", "Head": "Chest",
    "Shoulder_R": "Chest", "Arm_R": "Shoulder_R", "Hand_R": "Arm_R", "Tool_R": "Hand_R", "Elbow_R": "Arm_R",
    "Shoulder_L": "Chest", "Arm_L": "Shoulder_L", "Hand_L": "Arm_L", "Tool_L": "Hand_L", "Elbow_L": "Arm_L",
}

# Official Epic Fight greatsword tip in Tool_R local space (from iron_greatsword.json)
OFFICIAL_TIP_LOCAL = (0.0, -0.24, -1.8)
SHIN_LENGTH = 0.375


def mat_mul(a, b):
    out = [0.0] * 16
    for r in range(4):
        for c in range(4):
            out[r * 4 + c] = sum(a[r * 4 + k] * b[k * 4 + c] for k in range(4))
    return out


def mat_point(m, p):
    x, y, z = p
    return [
        round(m[0] * x + m[1] * y + m[2] * z + m[3], 4),
        round(m[4] * x + m[5] * y + m[6] * z + m[7], 4),
        round(m[8] * x + m[9] * y + m[10] * z + m[11], 4),
    ]


def sample_track(track, t):
    times = track["time"]
    mats = track["transform"]
    if t <= times[0]:
        return mats[0]
    if t >= times[-1]:
        return mats[-1]
    for i in range(len(times) - 1):
        if times[i] <= t <= times[i + 1]:
            dt = times[i + 1] - times[i]
            u = 0.0 if dt <= 1e-8 else (t - times[i]) / dt
            m0, m1 = mats[i], mats[i + 1]
            return [m0[k] * (1.0 - u) + m1[k] * u for k in range(16)]
    return mats[-1]


def convert(input_path: Path, output_path: Path, step: int, name: str):
    data = json.loads(input_path.read_text(encoding="utf-8"))
    tracks = {j["name"]: j for j in data["animation"]}
    root_times = tracks["Root"]["time"]
    total = len(root_times)
    indices = list(range(0, total, max(1, step)))
    if indices[-1] != total - 1:
        indices.append(total - 1)

    keyframes = []
    for idx in indices:
        t = root_times[idx]
        local = {k: sample_track(v, t) for k, v in tracks.items()}
        world = {}

        def get_world(jname):
            if jname in world:
                return world[jname]
            p = PARENTS.get(jname)
            m = local[jname] if p is None or p not in local else mat_mul(get_world(p), local[jname])
            world[jname] = m
            return m

        root_w = get_world("Root")
        chest_w = get_world("Chest")
        head_w = get_world("Head")
        hand_r_w = get_world("Hand_R")
        hand_l_w = get_world("Hand_L")
        elbow_r_w = get_world("Elbow_R")
        elbow_l_w = get_world("Elbow_L")
        tool_r_w = get_world("Tool_R")
        leg_l_w = get_world("Leg_L")
        leg_r_w = get_world("Leg_R")

        # Forward direction of Chest in world XY -> yaw degrees relative to +Y
        # In EF Biped rest pose, Chest local +X is actor right (+X).
        cx_x, cx_y = chest_w[0], chest_w[4]
        chest_yaw_deg = round(math.degrees(math.atan2(-cx_y, cx_x)), 1)
        hx_x, hx_y = head_w[0], head_w[4]
        head_total_yaw = math.degrees(math.atan2(-hx_y, hx_x))
        head_yaw_deg = round(max(-85.0, min(85.0, head_total_yaw - chest_yaw_deg)), 1)
        # Head local +Y is up, local -Z is forward
        head_fwd_z = max(-0.95, min(0.95, -head_w[10]))
        head_pitch_deg = round(max(-60.0, min(60.0, math.degrees(math.asin(head_fwd_z)))), 1)

        keyframes.append({
            "time": round(float(t), 4),
            "label": f"F{idx:02d}",
            "easing": "smooth",
            "pelvis": mat_point(root_w, (0.0, 0.0, 0.0)),
            "chest": mat_point(chest_w, (0.0, 0.0, 0.25)),
            "handR": mat_point(hand_r_w, (0.0, 0.0, 0.0)),
            "handL": mat_point(hand_l_w, (0.0, 0.0, 0.0)),
            "swordTip": mat_point(tool_r_w, OFFICIAL_TIP_LOCAL),
            "footL": mat_point(leg_l_w, (0.0, SHIN_LENGTH, 0.0)),
            "footR": mat_point(leg_r_w, (0.0, SHIN_LENGTH, 0.0)),
            "elbowL": mat_point(elbow_l_w, (0.0, 0.0, 0.0)),
            "elbowR": mat_point(elbow_r_w, (0.0, 0.0, 0.0)),
            "kneeL": mat_point(leg_l_w, (0.0, 0.0, 0.0)),
            "kneeR": mat_point(leg_r_w, (0.0, 0.0, 0.0)),
            "chestYawDeg": chest_yaw_deg,
            "headYawDeg": head_yaw_deg,
            "headPitchDeg": head_pitch_deg,
            "weaponRollDeg": 0.0,
            "trail": False,
            "fracture": False,
        })

    out = {
        "schema": "tachiaddon.stickman.v2",
        "name": name or input_path.stem,
        "fps": 60,
        "weapon": "greatsword",
        "weaponLength": 1.62,
        "keyframes": keyframes,
    }
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(out, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"EF_TO_STICKMAN_OK: {len(keyframes)} keyframes -> {output_path}")


def main():
    parser = argparse.ArgumentParser(description="Convert Epic Fight animation JSON to Stickman Studio JSON")
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--step", type=int, default=6, help="Sample every N frames from Root track (default: 6)")
    parser.add_argument("--name", type=str, default="", help="Override animation name")
    args = parser.parse_args()
    convert(args.input, args.output, args.step, args.name)


if __name__ == "__main__":
    main()
