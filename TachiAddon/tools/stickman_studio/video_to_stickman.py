"""Extract a 3D stickman keyframe sequence from a short reference video (Plan C).

Usage:
    python tools/stickman_studio/video_to_stickman.py <video.mp4> <output.stickman.json> [--start 0.0] [--duration 2.0] [--sample-fps 10]

Requires optional packages:
    pip install opencv-python mediapipe
"""
import argparse
import json
import math
import sys
from pathlib import Path


def vsub(a, b):
    return [a[0] - b[0], a[1] - b[1], a[2] - b[2]]


def vadd(a, b):
    return [a[0] + b[0], a[1] + b[1], a[2] + b[2]]


def vscale(a, s):
    return [a[0] * s, a[1] * s, a[2] * s]


def vnorm(a):
    length = math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
    if length < 1e-6:
        return [0.0, 1.0, 0.0]
    return [a[0] / length, a[1] / length, a[2] / length]


def main():
    parser = argparse.ArgumentParser(description="Extract 3D stickman keyframes from reference video via MediaPipe Pose")
    parser.add_argument("video", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--start", type=float, default=0.0, help="Start time in seconds")
    parser.add_argument("--duration", type=float, default=2.0, help="Clip duration in seconds")
    parser.add_argument("--sample-fps", type=float, default=10.0, help="Output keyframe sample rate (default: 10)")
    parser.add_argument("--weapon-length", type=float, default=1.62, help="Weapon length in MC blocks")
    args = parser.parse_args()

    try:
        import cv2
        import mediapipe as mp
    except ImportError as exc:
        print(f"[video_to_stickman] 缺少可选依赖: {exc.name}")
        print("如需自动从视频提取 3D 火柴人骨架，请先运行：")
        print("    pip install opencv-python mediapipe")
        print("提示：不安装任何包也可以直接打开 tools/stickman_studio/index.html，")
        print("      使用右侧「参考视频叠底」功能把本地视频垫在 3D 火柴人后面直接描关键帧！")
        sys.exit(2)

    if not args.video.exists():
        print(f"[video_to_stickman] 找不到视频文件: {args.video}")
        sys.exit(1)

    cap = cv2.VideoCapture(str(args.video))
    src_fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    step_frames = max(1, int(round(src_fps / max(1.0, args.sample_fps))))
    start_frame = int(round(args.start * src_fps))
    end_frame = int(round((args.start + args.duration) * src_fps))

    pose = mp.solutions.pose.Pose(static_image_mode=False, model_complexity=2, min_detection_confidence=0.5)
    L = mp.solutions.pose.PoseLandmark

    keyframes = []
    cap.set(cv2.CAP_PROP_POS_FRAMES, start_frame)
    frame_idx = start_frame
    scale = None

    while frame_idx <= end_frame:
        ok, frame = cap.read()
        if not ok:
            break
        if (frame_idx - start_frame) % step_frames == 0:
            rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            res = pose.process(rgb)
            if res.pose_world_landmarks:
                lm = res.pose_world_landmarks.landmark

                def pt(idx):
                    # MediaPipe world: +X right (viewer), +Y down, +Z away -> EF: +X right, +Y forward, +Z up
                    p = lm[idx]
                    return [p.x, -p.z, -p.y]

                hip_l, hip_r = pt(L.LEFT_HIP), pt(L.RIGHT_HIP)
                sh_l, sh_r = pt(L.LEFT_SHOULDER), pt(L.RIGHT_SHOULDER)
                el_r = pt(L.RIGHT_ELBOW)
                wr_l, wr_r = pt(L.LEFT_WRIST), pt(L.RIGHT_WRIST)
                an_l, an_r = pt(L.LEFT_ANKLE), pt(L.RIGHT_ANKLE)

                pelvis = vscale(vadd(hip_l, hip_r), 0.5)
                chest = vscale(vadd(sh_l, sh_r), 0.5)
                min_z = min(an_l[2], an_r[2])

                if scale is None:
                    h = max(0.4, chest[2] - min_z)
                    scale = 1.25 / h

                def norm_pt(p):
                    return [
                        round((p[0] - pelvis[0]) * scale, 4),
                        round((p[1] - pelvis[1]) * scale, 4),
                        round((p[2] - min_z) * scale, 4),
                    ]

                hand_r = norm_pt(wr_r)
                elbow_r = norm_pt(el_r)
                sword_dir = vnorm(vsub(hand_r, elbow_r))
                sword_tip = [round(hand_r[i] + sword_dir[i] * args.weapon_length, 4) for i in range(3)]
                sh_vec = vsub(sh_r, sh_l)
                chest_yaw = round(math.degrees(math.atan2(-sh_vec[1], sh_vec[0])), 1)

                t = round((frame_idx - start_frame) / src_fps, 4)
                keyframes.append({
                    "time": t,
                    "label": f"V{len(keyframes):02d}",
                    "easing": "smooth",
                    "pelvis": norm_pt(pelvis),
                    "chest": norm_pt(chest),
                    "handR": hand_r,
                    "handL": norm_pt(wr_l),
                    "swordTip": sword_tip,
                    "footL": norm_pt(an_l),
                    "footR": norm_pt(an_r),
                    "chestYawDeg": chest_yaw,
                    "trail": False,
                    "fracture": False,
                })
        frame_idx += 1

    cap.release()
    pose.close()

    out = {
        "schema": "tachiaddon.stickman.v1",
        "name": args.video.stem,
        "fps": 60,
        "weapon": "greatsword",
        "weaponLength": args.weapon_length,
        "keyframes": keyframes,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(out, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"VIDEO_TO_STICKMAN_OK: {len(keyframes)} keyframes -> {args.output}")


if __name__ == "__main__":
    main()
