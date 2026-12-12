"""
生成「猩红残影」的技能图标（32x32 RGBA PNG）。

图案语义
--------
一面盾（= 血盾），盾内一颗小血滴（= 由吸血溢出凝成）。
与「鲜血代偿」的纯血滴区分开：那个是药滴形，这个是盾形 + 小滴。

画法约定照抄 tools/gen_class_icons.py：32x32 硬边、1px 深色描边、左上受光。

用法：python tools/gen_crimson_afterimage_icon.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

SIZE = 32
OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
OUT_NAME = "skill_crimson_afterimage.png"

OUTLINE = (0x14, 0x10, 0x10, 0xFF)
SHIELD_DARK = (0x5E, 0x12, 0x1A, 0xFF)
SHIELD_MID = (0x8E, 0x1F, 0x28, 0xFF)
SHIELD_EDGE = (0xC0, 0x3A, 0x36, 0xFF)
DROP = (0xE2, 0x4E, 0x46, 0xFF)
DROP_LIGHT = (0xFF, 0xB0, 0xA8, 0xFF)


def canvas():
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def shield():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 盾形：上沿平、两侧内收、底尖。32px 下必须用折线，圆角一多就变成「壶」。
    d.polygon(
        [(7, 5), (25, 5), (25, 17), (16, 28), (7, 17)],
        fill=SHIELD_DARK,
    )
    # 内圈提亮：往里收 2px，做厚度
    d.polygon(
        [(9, 7), (23, 7), (23, 16), (16, 25), (9, 16)],
        fill=SHIELD_MID,
    )
    # 左上受光边
    d.line([(9, 7), (23, 7)], fill=SHIELD_EDGE, width=1)
    d.line([(9, 7), (9, 16)], fill=SHIELD_EDGE, width=1)

    # 盾心一滴血：尖朝上、圆底。刻意画小（±2px）：32px 下塞满盾内的血滴会让整张图糊成一团红。
    d.polygon(
        [(16, 11), (18, 14), (18, 17), (16, 19), (14, 17), (14, 14)],
        fill=DROP,
    )
    # 血滴的高光：左上一点
    d.point((15, 13), fill=DROP_LIGHT)
    d.point((15, 14), fill=DROP_LIGHT)

    return outline(img)


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / OUT_NAME
    shield().save(path)
    with Image.open(path) as chk:
        print(f"wrote {path} ({chk.width}x{chk.height}, {path.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
