"""
生成「魔法师」职业图标 + 两个技能图标（32x32 RGBA PNG）。

画法沿用 tools/gen_class_icons.py 的那套约定（硬边、先深色底再压 1px 亮色当受光面、
最后按 alpha 膨胀 1px 补统一描边），这样新图标放进卡片里不会像另一个画师画的。

三张图各自的辨识点
------------------
- class_magician         尖顶法师帽 + 金色帽带 + 一颗星 —— 只靠轮廓就能认出来是法师；
- skill_magician_glyph_inscription  符文环（魔法阵）+ 环内三颗星 —— 「铭刻魔符」这件事本身；
- skill_magician_glyph_locate       定位针（水滴 + 针尖）+ 地面线 —— 与「位置/坐标」直接对应。

配色故意避开已有职业：狂战士红、刺客银+毒绿、游侠绿、牧师金白、剑士蓝灰，
魔法师用紫罗兰 + 金色，缩到 32px 也不会混。

用法：python tools/gen_magician_icons.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

SIZE = 32

OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
OUT_ITEM_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/item"
PREVIEW = Path(__file__).resolve().parent / "icon-preview-magician.png"

OUTLINE = (0x14, 0x10, 0x10, 0xFF)

VIOLET_DARK = (0x38, 0x1E, 0x66, 0xFF)
VIOLET = (0x7A, 0x4E, 0xC8, 0xFF)
VIOLET_LIGHT = (0xC2, 0xA4, 0xF2, 0xFF)
GOLD_DARK = (0x8A, 0x62, 0x14, 0xFF)
GOLD = (0xF0, 0xC8, 0x58, 0xFF)
GOLD_LIGHT = (0xFF, 0xEC, 0x9A, 0xFF)
STONE_DARK = (0x3A, 0x34, 0x48, 0xFF)
STONE = (0x6A, 0x62, 0x88, 0xFF)

# 魔符物品（16x16）沿用新生魔艺原生魔符的「青绿框 + 羊皮纸 + 深色符号」三色，
# 这样它混在 ars_nouveau 的一堆 glyph_* 物品里不会显得像别的模组的东西。
TEAL_DARK = (0x11, 0x72, 0x7A, 0xFF)
TEAL = (0x1C, 0x91, 0x9A, 0xFF)
TEAL_LIGHT = (0x1A, 0xAA, 0xA7, 0xFF)
PAPER = (0xE4, 0xD2, 0xA9, 0xFF)
PAPER_SHADE = (0xCA, 0xB5, 0x83, 0xFF)
INK = (0x2D, 0x2D, 0x2D, 0xFF)


def canvas():
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """给不透明像素外圈补 1px 描边（与原职业图标同一个做法）。"""
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def sparkle(d, cx, cy, arm, color):
    """四角星：一横一竖 + 中心点。32px 下比多边形星更清楚。"""
    d.line([(cx - arm, cy), (cx + arm, cy)], fill=color, width=1)
    d.line([(cx, cy - arm), (cx, cy + arm)], fill=color, width=1)
    d.point((cx, cy), fill=color)


# ---------------------------------------------------------------------------
# 职业图标：法师帽
# ---------------------------------------------------------------------------
def magician():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 帽檐：中间一段深紫，上沿压一道亮色
    d.ellipse([3, 18, 28, 24], fill=VIOLET_DARK)
    d.ellipse([5, 19, 26, 23], fill=VIOLET)
    d.line([(7, 20), (24, 20)], fill=VIOLET_LIGHT, width=1)

    # 帽身：细长三角，左侧受光
    d.polygon([(16, 3), (24, 21), (8, 21)], fill=VIOLET_DARK)
    d.polygon([(16, 5), (22, 20), (10, 20)], fill=VIOLET)
    d.polygon([(16, 7), (19, 18), (12, 18)], fill=VIOLET_LIGHT)
    # 帽身中缝：让三角不至于是一块死色
    d.line([(16, 4), (16, 20)], fill=VIOLET_DARK, width=1)

    # 帽带（金）
    d.rectangle([11, 17, 21, 19], fill=GOLD_DARK)
    d.rectangle([12, 17, 20, 18], fill=GOLD)

    # 帽尖的星
    sparkle(d, 16, 4, 2, GOLD_LIGHT)

    return outline(img)


# ---------------------------------------------------------------------------
# 技能图标：魔符铭刻（符文环 + 环内三星）
# ---------------------------------------------------------------------------
def glyph_inscription():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 外环：先画粗的深紫环，再在内侧压亮紫，最后掏空中心
    d.ellipse([4, 4, 27, 27], fill=VIOLET_DARK)
    d.ellipse([6, 6, 25, 25], fill=VIOLET)
    d.ellipse([9, 9, 22, 22], fill=(0, 0, 0, 0))
    # 环上受光：左上 1/4 弧
    d.arc([6, 6, 25, 25], start=185, end=275, fill=VIOLET_LIGHT, width=2)

    # 环内三颗星（上、左下、右下），构成一个三角——「铭刻」的痕迹
    sparkle(d, 16, 11, 2, GOLD_LIGHT)
    sparkle(d, 12, 19, 2, GOLD)
    sparkle(d, 20, 19, 2, GOLD)

    return outline(img)


# ---------------------------------------------------------------------------
# 技能图标：定位魔符（定位针 + 地面线）
# ---------------------------------------------------------------------------
def glyph_locate():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 地面：一段被针尖压住的横线
    d.rectangle([5, 27, 26, 28], fill=STONE_DARK)
    d.line([(7, 27), (24, 27)], fill=STONE, width=1)

    # 针体：圆头 + 向下收成针尖（水滴）
    d.ellipse([9, 4, 23, 18], fill=VIOLET_DARK)
    d.polygon([(10, 14), (22, 14), (16, 27)], fill=VIOLET_DARK)
    d.ellipse([11, 6, 21, 16], fill=VIOLET)
    d.polygon([(12, 13), (20, 13), (16, 25)], fill=VIOLET)
    # 受光面：左上一条弧
    d.arc([11, 6, 21, 16], start=180, end=270, fill=VIOLET_LIGHT, width=2)

    # 针孔（黑心）：定位针的辨识点
    d.ellipse([14, 9, 18, 13], fill=(0, 0, 0, 0))
    d.arc([13, 8, 19, 14], start=180, end=360, fill=VIOLET_LIGHT, width=1)

    # 针尖下的一点金，表示「钉在这个坐标上」
    sparkle(d, 16, 24, 1, GOLD_LIGHT)

    return outline(img)


def glyph_item_icon():
    """魔符物品贴图（16x16）：青绿框 + 羊皮纸 + 深色定位针。

    尺寸与配色都照 ars_nouveau 的 glyph_*.png 取样（16x16，青绿 (28,145,154) 系 +
    羊皮纸 (228,210,169) 系 + 墨色 (45,45,45)），这样它躺在玩家的魔符堆里不会被一眼挑出来。
    """
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 框：外深青 1px、内亮青 1px、四角镂空做圆角
    d.rectangle([0, 0, 15, 15], fill=TEAL_DARK)
    d.rectangle([1, 1, 14, 14], fill=TEAL)
    d.rectangle([1, 1, 14, 2], fill=TEAL_LIGHT)
    for corner in ((0, 0), (15, 0), (0, 15), (15, 15)):
        d.point(corner, fill=(0, 0, 0, 0))

    # 纸面 + 右下角阴影（原生贴图也是这个走向）
    d.rectangle([2, 2, 13, 13], fill=PAPER)
    d.rectangle([12, 12, 13, 13], fill=PAPER_SHADE)
    d.point((13, 11), fill=PAPER_SHADE)

    # 定位针：圆头 + 针尖 + 中心孔
    d.ellipse([5, 3, 10, 8], fill=INK)
    d.polygon([(6, 6), (9, 6), (7, 12)], fill=INK)
    d.rectangle([7, 4, 8, 5], fill=PAPER)

    return img


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    images = [
        ("class_magician.png", magician()),
        ("skill_magician_glyph_inscription.png", glyph_inscription()),
        ("skill_magician_glyph_locate.png", glyph_locate()),
    ]
    for name, img in images:
        path = OUT_DIR / name
        img.save(path)
        print(f"{name}: {img.size[0]}x{img.size[1]} -> {path}")

    # 魔符物品贴图（16x16，物品模型 item/generated 直接吃这张）
    OUT_ITEM_DIR.mkdir(parents=True, exist_ok=True)
    item = glyph_item_icon()
    item_path = OUT_ITEM_DIR / "glyph_locate.png"
    item.save(item_path)
    print(f"glyph_locate.png: {item.size[0]}x{item.size[1]} -> {item_path}")

    # 预览：三张并排放大 6 倍贴在深色底上（只是给人看，不参与打包）
    scale = 6
    sheet = Image.new("RGBA", (SIZE * len(images) * scale, SIZE * scale), (0x20, 0x1A, 0x2C, 0xFF))
    for index, (_, img) in enumerate(images):
        big = img.resize((SIZE * scale, SIZE * scale), Image.NEAREST)
        sheet.alpha_composite(big, (index * SIZE * scale, 0))
    sheet.save(PREVIEW)
    print(f"preview -> {PREVIEW}")


if __name__ == "__main__":
    main()
