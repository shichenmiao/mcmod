# -*- coding: utf-8 -*-
"""生成血之狂宴的 18x18 buff 图标（MC 药水效果图标规格）。

为什么用脚本画而不是直接放生成图：
- MC 的 HUD 效果图标固定读 textures/mob_effect/<id>.png，18x18 最稳；
- 需要透明背景 + 小尺寸下仍能读出「血滴落在血池里」的轮廓，程序化绘制可控。
输出：PNG（RGBA，18x18），先 12 倍超采样再 LANCZOS 缩，边缘不毛。
用法：python gen_blood_feast_icon.py <输出路径>
"""
import sys
from PIL import Image, ImageDraw

S = 12          # 超采样倍数
W = 18          # 最终 18x18（MC 默认效果图标尺寸）
C = W * S / 2   # 画布中心坐标


def build() -> Image.Image:
    img = Image.new("RGBA", (W * S, W * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def disc(r, color):
        d.ellipse([C - r, C - r, C + r, C + r], fill=color)

    # 1) 外圈暗红晕（让图标在 HUD 的深色底上也有边界）
    disc(8.4 * S, (120, 8, 14, 70))
    # 2) 亮红外环
    disc(7.6 * S, (222, 22, 34, 255))
    # 3) 环内暗盘 + 径向渐变（外暗内亮，像一池血）
    disc(6.6 * S, (70, 8, 13, 255))
    steps = 14
    for i in range(steps, 0, -1):
        rr = 6.4 * S * i / steps
        t = i / steps
        disc(rr, (int(168 - 92 * t), int(26 - 16 * t), int(34 - 20 * t), 255))

    # 4) 中心血滴：底部圆 + 上尖三角，拼成水滴
    dy = C + 1.1 * S           # 滴底圆心
    dr = 2.25 * S
    d.ellipse([C - dr, dy - dr, C + dr, dy + dr], fill=(255, 64, 64, 255))
    d.polygon([(C - 1.75 * S, dy - 0.5 * S),
               (C, C - 4.4 * S),
               (C + 1.75 * S, dy - 0.5 * S)], fill=(255, 64, 64, 255))
    # 5) 血滴高光：左上一点白，右下一点暗红，制造立体
    d.ellipse([C - 1.15 * S, C - 0.8 * S, C - 0.15 * S, C + 0.2 * S],
              fill=(255, 225, 225, 235))
    d.ellipse([C + 0.2 * S, dy + 0.3 * S, C + 1.5 * S, dy + 1.6 * S],
              fill=(172, 12, 20, 170))
    # 6) 两滴溅出的血（打破对称，读起来像"正在吸"）
    d.ellipse([C + 3.9 * S, C + 3.0 * S, C + 5.3 * S, C + 4.4 * S],
              fill=(236, 30, 40, 235))
    d.ellipse([C - 5.2 * S, C + 2.4 * S, C - 4.1 * S, C + 3.5 * S],
              fill=(236, 30, 40, 200))
    return img


def main() -> None:
    out = sys.argv[1] if len(sys.argv) > 1 else "blood_feast.png"
    img = build().resize((W, W), Image.LANCZOS)
    img.save(out)
    print("saved", out, img.size, img.mode)


if __name__ == "__main__":
    main()
