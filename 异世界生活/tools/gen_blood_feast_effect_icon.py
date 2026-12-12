"""
生成「血之狂宴」的 buff 图标（Minecraft 药水效果图标，18x18 RGBA PNG）。

为什么是 18x18
--------------
1.20.1 的 `textures/mob_effect/<id>.png` 由 HUD 按 18x18 绘制（不是 32x32 的技能图标那套）。
缺这张图时游戏会画紫黑格子的「missing texture」，也就是用户看到的「默认错误贴图」。

图案语义
--------
一圈法阵环 + 中心血点 —— 与技能图标（缩小的完整法阵）呼应，但在 18px 下只保留最外层两环，
细节再画就会糊成红块。

用法：python tools/gen_blood_feast_effect_icon.py
"""

import os
from pathlib import Path

from PIL import Image, ImageDraw

SIZE = 18
OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/mob_effect"
OUT_NAME = "blood_feast.png"

DEEP = (0x58, 0x0A, 0x10, 0xFF)     # 底色：暗红
RING_OUT = (0xC8, 0x24, 0x2C, 0xFF)  # 外环
RING_IN = (0xE4, 0x54, 0x4C, 0xFF)   # 内环
CORE = (0xFF, 0xD8, 0xD4, 0xFF)      # 中心血点


def main():
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 圆底（贴满 18x18，边缘留 0px：原版效果图标都是满幅圆形）
    d.ellipse([0, 0, SIZE - 1, SIZE - 1], fill=DEEP)
    # 两层法阵环
    d.ellipse([1, 1, SIZE - 2, SIZE - 2], outline=RING_OUT, width=1)
    d.ellipse([4, 4, SIZE - 5, SIZE - 5], outline=RING_IN, width=1)
    # 中心血点（3x3）
    d.rectangle([8, 8, 9, 9], fill=CORE)

    os.makedirs(OUT_DIR, exist_ok=True)
    path = OUT_DIR / OUT_NAME
    img.save(path)
    with Image.open(path) as chk:
        print(f"wrote {path} ({chk.width}x{chk.height}, {path.stat().st_size} bytes)")

    # 预览：叠在 MC 的深色 HUD 底上放大 12 倍
    bg = Image.new("RGBA", (SIZE, SIZE), (24, 16, 16, 255))
    bg.alpha_composite(img)
    preview = Path(__file__).resolve().parent / "icon-preview-blood-feast-effect.png"
    bg.resize((SIZE * 12, SIZE * 12), Image.NEAREST).save(preview)
    print(f"preview {preview}")


if __name__ == "__main__":
    main()
