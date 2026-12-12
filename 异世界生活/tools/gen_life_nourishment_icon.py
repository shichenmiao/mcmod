# -*- coding: utf-8 -*-
"""生成「生命养料」的技能图标（32x32 RGBA PNG，技能树用）。

图案语义
--------
一滴暗红的血，中心长出一颗亮红的心 —— 血滋养生命，对应「血液沸腾期间击杀回血」。
32px 下只保留「血滴轮廓 + 心形」两层，细节再多会糊。

用法：python tools/gen_life_nourishment_icon.py
输出：src/main/resources/assets/isekai_life/textures/gui/skill_life_nourishment.png
      + tools/icon-preview-life-nourishment.png（放大预览）
"""
from pathlib import Path

from PIL import Image, ImageDraw

S = 8           # 超采样倍数（先画 256 再缩到 32，边缘不毛）
W = 32
C = W * S / 2   # 画布中心

OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
OUT_NAME = "skill_life_nourishment.png"

DEEP = (0x6E, 0x0A, 0x12, 0xFF)     # 血滴内部：暗红
EDGE = (0xE0, 0x1E, 0x28, 0xFF)     # 血滴描边：亮红
HEART = (0xFF, 0x46, 0x46, 0xFF)    # 心：鲜红
HIGHLIGHT = (0xFF, 0xD8, 0xD8, 0xFF)


def build() -> Image.Image:
    img = Image.new("RGBA", (W * S, W * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 1) 血滴：底部圆 + 上尖三角
    drop_cx = C
    drop_cy = C + 2.0 * S
    drop_r = 9.6 * S
    d.ellipse([drop_cx - drop_r, drop_cy - drop_r, drop_cx + drop_r, drop_cy + drop_r], fill=EDGE)
    d.polygon([(drop_cx - 6.8 * S, drop_cy - 5.5 * S),
               (drop_cx, C - 13.5 * S),
               (drop_cx + 6.8 * S, drop_cy - 5.5 * S)], fill=EDGE)
    # 内层暗红（比描边小一圈，形成 1px 边框）
    inner_r = drop_r - 1.2 * S
    d.ellipse([drop_cx - inner_r, drop_cy - inner_r, drop_cx + inner_r, drop_cy + inner_r], fill=DEEP)
    d.polygon([(drop_cx - 5.8 * S, drop_cy - 5.5 * S),
               (drop_cx, C - 12.2 * S),
               (drop_cx + 5.8 * S, drop_cy - 5.5 * S)], fill=DEEP)

    # 2) 心形：两个圆 + 一个下尖三角
    heart_cy = C + 1.4 * S
    hr = 3.4 * S
    d.ellipse([drop_cx - 2 * hr, heart_cy - hr, drop_cx, heart_cy + hr], fill=HEART)
    d.ellipse([drop_cx, heart_cy - hr, drop_cx + 2 * hr, heart_cy + hr], fill=HEART)
    d.polygon([(drop_cx - 2 * hr, heart_cy + 0.4 * S),
               (drop_cx + 2 * hr, heart_cy + 0.4 * S),
               (drop_cx, heart_cy + 5.0 * S)], fill=HEART)

    # 3) 高光：左上一小点白，制造「湿润」感
    d.ellipse([drop_cx - 5.6 * S, C - 7.0 * S, drop_cx - 3.0 * S, C - 4.4 * S],
              fill=HIGHLIGHT)
    # 4) 右下两颗小血珠
    d.ellipse([C + 10.5 * S, C + 10.0 * S, C + 12.5 * S, C + 12.0 * S], fill=EDGE)
    d.ellipse([C - 12.8 * S, C + 9.0 * S, C - 11.4 * S, C + 10.4 * S], fill=EDGE)
    return img


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    img = build().resize((W, W), Image.LANCZOS)
    path = OUT_DIR / OUT_NAME
    img.save(path)
    print(f"wrote {path} ({img.width}x{img.height}, {path.stat().st_size} bytes)")

    bg = Image.new("RGBA", (W, W), (32, 20, 20, 255))
    bg.alpha_composite(img)
    preview = Path(__file__).resolve().parent / "icon-preview-life-nourishment.png"
    bg.resize((W * 12, W * 12), Image.NEAREST).save(preview)
    print(f"preview {preview}")


if __name__ == "__main__":
    main()
