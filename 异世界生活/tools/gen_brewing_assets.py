"""
生成「炼药系统」的物品与界面贴图。

覆盖范围（方块贴图已全部改为继承原版 minecraft:block/cauldron，
所以这里不再生成任何 block 贴图）：
  item/brewing_cauldron        炼药锅的物品图标（原版炼药锅图标风格 + 绿色药液）
  item/potion_ladle            魔药勺
  item/brewed_potion           玻璃瓶（layer1）
  item/brewed_potion_overlay   液体层（layer0，客户端染色）
  gui/profession_alchemist     炼药师图标（32×32）
  gui/talent_*                 炼药师天赋图标（32×32，5 个）

画法约定（与 tools/gen_class_icons.py 一致）
------------------------------------------
- 硬边不抗锯齿；主色 + 受光面；物品/图标最后统一补 1px 深色描边；
- 中空精灵（药水瓶）必须按「实心轮廓遮罩」描边，不能用图像 alpha 膨胀差，否则内部会被填满；
- 颜色取自原版 item/cauldron 的调色板，保证和原版炼药锅放在一起像同一套。

用法：python tools/gen_brewing_assets.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/isekai_life"
OUT_ITEM = ASSETS / "textures/item"
OUT_GUI = ASSETS / "textures/gui"
PREVIEW = Path(__file__).resolve().parent / "icon-preview-brewing.png"

OUTLINE = (0x14, 0x10, 0x10, 0xFF)

IRON_DARKEST = (0x1B, 0x1B, 0x21, 0xFF)
IRON_DARK = (0x2D, 0x2D, 0x32, 0xFF)
IRON = (0x49, 0x48, 0x48, 0xFF)
IRON_LIGHT = (0x67, 0x66, 0x66, 0xFF)
IRON_LIGHTEST = (0x89, 0x88, 0x88, 0xFF)

BREW_DARK = (0x2C, 0x6E, 0x46, 0xFF)
BREW = (0x52, 0xB0, 0x72, 0xFF)
BREW_LIGHT = (0xA8, 0xE8, 0xB8, 0xFF)


def canvas(w=16, h=16):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """给不透明像素外圈补 1px 描边（实心精灵用）。"""
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def outline_silhouette(img, mask, color=OUTLINE):
    """按「实心轮廓遮罩」在外面补描边（中空精灵用，内部不会被描边侵入）。"""
    alpha = mask.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def metal(draw, points, dark, light, width):
    draw.line(points, fill=dark, width=width, joint="curve")
    shifted = [(x - 1, y - 1) for (x, y) in points]
    draw.line(shifted, fill=light, width=max(1, width - 2), joint="curve")


# ---------------------------------------------------------------------------
# 物品：炼药锅（16×16，原版图标构图：锅沿 + 锅身 + 两条腿 + 内壁药液）
# ---------------------------------------------------------------------------
def cauldron_item():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 锅沿：顶面最亮，正面一档，下一档就直接进锅口
    d.rectangle([2, 3, 13, 3], fill=IRON_LIGHTEST)
    d.rectangle([2, 4, 13, 4], fill=IRON_LIGHT)

    # 锅口 + 药液：两行深色内壁，中间铺绿；比只有一行时更像「锅里有东西」
    d.rectangle([3, 5, 12, 6], fill=IRON_DARKEST)
    d.rectangle([4, 5, 11, 6], fill=BREW_DARK)
    d.rectangle([5, 5, 10, 6], fill=BREW)
    d.point((6, 5), fill=BREW_LIGHT)
    d.point((9, 6), fill=BREW_LIGHT)

    # 锅身：左亮右暗
    d.rectangle([3, 7, 12, 11], fill=IRON)
    d.rectangle([3, 7, 4, 11], fill=IRON_LIGHT)
    d.rectangle([11, 7, 12, 11], fill=IRON_DARK)
    d.rectangle([3, 11, 12, 12], fill=IRON_DARKEST)

    # 两条腿
    d.rectangle([3, 12, 4, 13], fill=IRON)
    d.rectangle([11, 12, 12, 13], fill=IRON_DARK)
    d.point((3, 13), fill=IRON_LIGHT)

    return outline(img)


# ---------------------------------------------------------------------------
# 物品：药水两层
# ---------------------------------------------------------------------------
def _bottle_mask():
    mask = canvas()
    d = ImageDraw.Draw(mask)
    for box in [(7, 3, 8, 5), (6, 6, 9, 7), (5, 8, 10, 13), (6, 14, 9, 14)]:
        d.rectangle(box, fill=(0xFF, 0xFF, 0xFF, 0xFF))
    return mask


def potion_bottle():
    glass_dark = (0x4C, 0x64, 0x78, 0xFF)
    glass = (0x9C, 0xB6, 0xC8, 0xFF)
    glass_light = (0xDC, 0xEA, 0xF4, 0xFF)
    cork_dark = (0x50, 0x34, 0x1E, 0xFF)
    cork = (0x8A, 0x60, 0x38, 0xFF)

    mask = _bottle_mask()
    # ⚠ 必须只在 alpha 通道上腐蚀：对 RGBA 做 MinFilter 会把内部也算成不透明
    alpha = mask.getchannel("A")
    inner = alpha.filter(ImageFilter.MinFilter(3))
    border = ImageChops.subtract(alpha, inner)

    img = canvas()
    img.paste(glass_dark, (0, 0), border)
    d = ImageDraw.Draw(img)
    d.rectangle([7, 1, 8, 2], fill=cork_dark)
    d.rectangle([7, 1, 7, 1], fill=cork)
    d.point((6, 8), fill=glass_light)
    d.point((6, 9), fill=glass_light)
    d.point((6, 10), fill=glass)
    d.point((7, 6), fill=glass)
    d.line([(7, 14), (8, 14)], fill=(0x2E, 0x3E, 0x4C, 0xFF))
    return outline_silhouette(img, mask)


def potion_overlay():
    img = canvas()
    d = ImageDraw.Draw(img)
    bright = (0xFF, 0xFF, 0xFF, 0xFF)
    shade = (0xE2, 0xE2, 0xE2, 0xFF)
    deep = (0xC4, 0xC4, 0xC4, 0xFF)
    d.rectangle([7, 4, 8, 5], fill=bright)
    d.rectangle([7, 6, 8, 7], fill=bright)
    d.rectangle([6, 8, 9, 12], fill=bright)
    d.rectangle([7, 13, 8, 13], fill=deep)
    d.line([(6, 8), (6, 12)], fill=shade)
    d.line([(9, 10), (9, 12)], fill=shade)
    return img


def potion_ladle():
    img = canvas()
    d = ImageDraw.Draw(img)
    wood_dark = (0x4A, 0x2E, 0x18, 0xFF)
    wood = (0x7A, 0x4E, 0x2A, 0xFF)
    wood_light = (0xA8, 0x72, 0x42, 0xFF)
    copper_dark = (0x6E, 0x40, 0x1A, 0xFF)
    copper = (0xC0, 0x7A, 0x32, 0xFF)
    copper_light = (0xE8, 0xAE, 0x62, 0xFF)

    metal(d, [(2, 13), (9, 6)], wood_dark, wood_light, 3)
    d.point((3, 12), fill=wood)
    d.ellipse([9, 2, 14, 7], fill=copper_dark)
    d.ellipse([10, 3, 13, 6], fill=copper)
    d.ellipse([10, 3, 12, 4], fill=copper_light)
    d.rectangle([10, 5, 13, 6], fill=BREW_DARK)
    d.rectangle([10, 5, 12, 5], fill=BREW)
    d.point((9, 7), fill=copper_dark)
    return outline(img)


# ---------------------------------------------------------------------------
# 图标（32×32）
# ---------------------------------------------------------------------------
def profession_alchemist():
    """炼药师：铜绿药锅 + 三颗气泡 + 斜插的搅拌勺。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    iron_dark = (0x2E, 0x35, 0x3C, 0xFF)
    iron = (0x55, 0x60, 0x6A, 0xFF)
    iron_light = (0x84, 0x91, 0x9E, 0xFF)
    copper_dark = (0x6E, 0x40, 0x1A, 0xFF)
    copper = (0xC8, 0x82, 0x36, 0xFF)

    d.polygon([(6, 12), (26, 12), (23, 27), (9, 27)], fill=iron_dark)
    d.polygon([(7, 13), (25, 13), (22, 26), (10, 26)], fill=iron)
    d.polygon([(7, 13), (11, 13), (10, 26), (9, 25)], fill=iron_light)
    d.rectangle([4, 10, 28, 13], fill=iron_dark)
    d.rectangle([5, 10, 27, 12], fill=iron_light)
    d.rectangle([6, 12, 26, 13], fill=iron_dark)

    d.ellipse([7, 11, 25, 17], fill=BREW_DARK)
    d.ellipse([8, 12, 24, 16], fill=BREW)
    d.ellipse([11, 12, 18, 14], fill=BREW_LIGHT)

    for x in (9, 15, 21):
        d.rectangle([x, 27, x + 2, 29], fill=iron_dark)
        d.rectangle([x, 27, x, 28], fill=iron)
    d.rectangle([7, 29, 24, 30], fill=iron_dark)

    for cx, cy, r in [(12, 7, 2), (17, 4, 2), (21, 8, 1)]:
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=BREW_DARK)
        d.ellipse([cx - r + 1, cy - r + 1, cx + r - 1, cy + r - 1], fill=BREW)
        d.point((cx - 1, cy - 1), fill=BREW_LIGHT)

    d.line([(17, 20), (26, 7)], fill=copper_dark, width=4)
    d.line([(17, 20), (26, 7)], fill=copper, width=2)
    d.ellipse([23, 3, 28, 8], fill=copper_dark)
    d.ellipse([24, 4, 27, 7], fill=copper)
    return outline(img)


def talent_root():
    """本草初识：一片向光的叶子 + 一滴药。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    leaf_dark = (0x1E, 0x5A, 0x36, 0xFF)
    leaf = (0x3E, 0xA8, 0x62, 0xFF)
    leaf_light = (0x9A, 0xEA, 0xB2, 0xFF)

    d.polygon([(16, 4), (24, 8), (26, 16), (18, 20), (10, 16), (8, 10)], fill=leaf_dark)
    d.polygon([(16, 6), (22, 9), (24, 15), (17, 18), (11, 15), (10, 10)], fill=leaf)
    d.line([(16, 6), (16, 18)], fill=leaf_dark, width=1)
    d.line([(16, 10), (12, 9)], fill=leaf_light, width=1)
    d.line([(16, 13), (20, 12)], fill=leaf_light, width=1)

    d.polygon([(16, 20), (20, 26), (16, 30), (12, 26)], fill=leaf_dark)
    d.ellipse([13, 24, 19, 30], fill=leaf)
    d.ellipse([14, 25, 16, 27], fill=leaf_light)
    return outline(img)


def talent_slow_simmer():
    """文火慢熬：小锅 + 三簇小火。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    flame_dark = (0x8A, 0x3A, 0x14, 0xFF)
    flame = (0xE0, 0x7A, 0x28, 0xFF)
    flame_light = (0xFF, 0xD8, 0x8A, 0xFF)

    d.polygon([(7, 12), (25, 12), (22, 24), (10, 24)], fill=IRON_DARK)
    d.polygon([(8, 13), (24, 13), (21, 23), (11, 23)], fill=IRON)
    d.polygon([(8, 13), (12, 13), (11, 23), (10, 22)], fill=IRON_LIGHT)
    d.rectangle([5, 10, 27, 13], fill=IRON_DARK)
    d.rectangle([6, 10, 26, 12], fill=IRON_LIGHT)
    d.ellipse([9, 11, 23, 15], fill=BREW_DARK)
    d.ellipse([10, 11, 22, 14], fill=BREW)

    for cx in (11, 16, 21):
        d.polygon([(cx, 25), (cx + 3, 29), (cx, 31), (cx - 3, 29)], fill=flame_dark)
        d.polygon([(cx, 26), (cx + 2, 29), (cx, 30), (cx - 2, 29)], fill=flame)
        d.point((cx, 29), fill=flame_light)
    return outline(img)


def talent_mastery():
    """炉火纯青：锅 + 白心大火。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    flame_dark = (0xB0, 0x4A, 0x14, 0xFF)
    flame = (0xF0, 0x9A, 0x2E, 0xFF)
    flame_light = (0xFF, 0xF0, 0xC0, 0xFF)

    d.polygon([(6, 3), (12, 12), (8, 14), (4, 9)], fill=flame_dark)
    d.polygon([(26, 3), (28, 9), (24, 14), (20, 12)], fill=flame_dark)
    d.polygon([(16, 1), (22, 11), (16, 16), (10, 11)], fill=flame)
    d.polygon([(16, 5), (19, 11), (16, 14), (13, 11)], fill=flame_light)

    d.polygon([(7, 17), (25, 17), (22, 28), (10, 28)], fill=IRON_DARK)
    d.polygon([(8, 18), (24, 18), (21, 27), (11, 27)], fill=IRON)
    d.rectangle([5, 15, 27, 18], fill=IRON_DARK)
    d.rectangle([6, 15, 26, 17], fill=IRON_LIGHT)
    d.ellipse([9, 16, 23, 20], fill=BREW_DARK)
    d.ellipse([10, 16, 22, 19], fill=BREW)
    return outline(img)


def talent_precision():
    """精准配比：刻度量瓶。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    glass_dark = (0x3E, 0x5A, 0x78, 0xFF)
    glass = (0x8C, 0xB4, 0xD8, 0xFF)
    glass_light = (0xE0, 0xF2, 0xFF, 0xFF)
    tick = (0x24, 0x3E, 0x58, 0xFF)

    d.rectangle([13, 3, 18, 8], fill=glass_dark)
    d.rectangle([14, 4, 17, 7], fill=glass)
    d.ellipse([9, 8, 22, 26], fill=glass_dark)
    d.ellipse([11, 10, 20, 24], fill=glass)
    d.ellipse([12, 15, 19, 23], fill=BREW_DARK)
    d.ellipse([13, 16, 18, 22], fill=BREW)
    d.ellipse([13, 17, 15, 19], fill=glass_light)
    for y in (11, 14, 17):
        d.line([(15, y), (18, y)], fill=tick)
    return outline(img)


def talent_double_batch():
    """一锅双成：两个并排小瓶 + 加号。"""
    img = canvas(32, 32)
    d = ImageDraw.Draw(img)
    glass_dark = (0x3E, 0x5A, 0x78, 0xFF)
    glass = (0x8C, 0xB4, 0xD8, 0xFF)
    glass_light = (0xE0, 0xF2, 0xFF, 0xFF)

    for x in (3, 18):
        d.rectangle([x + 4, 4, x + 5, 7], fill=glass_dark)
        d.rectangle([x + 2, 7, x + 7, 9], fill=glass_dark)
        d.rectangle([x + 1, 9, x + 8, 22], fill=glass_dark)
        d.rectangle([x + 2, 8, x + 4, 20], fill=glass)
        d.rectangle([x + 2, 12, x + 7, 21], fill=BREW_DARK)
        d.rectangle([x + 2, 12, x + 6, 20], fill=BREW)
        d.rectangle([x + 2, 8, x + 3, 10], fill=glass_light)
        d.rectangle([x + 2, 13, x + 3, 18], fill=BREW_LIGHT)

    d.rectangle([14, 14, 17, 18], fill=(0xF0, 0xE0, 0xA0, 0xFF))
    d.rectangle([12, 15, 19, 17], fill=(0xF0, 0xE0, 0xA0, 0xFF))
    return outline(img)


# ---------------------------------------------------------------------------
def main():
    for directory in (OUT_ITEM, OUT_GUI):
        directory.mkdir(parents=True, exist_ok=True)

    items = {
        "brewing_cauldron": cauldron_item,
        "potion_ladle": potion_ladle,
        "brewed_potion": potion_bottle,
        "brewed_potion_overlay": potion_overlay,
    }
    icons = {
        "profession_alchemist": profession_alchemist,
        "talent_root": talent_root,
        "talent_slow_simmer": talent_slow_simmer,
        "talent_mastery": talent_mastery,
        "talent_precision": talent_precision,
        "talent_double_batch": talent_double_batch,
    }

    images = []
    for name, fn in items.items():
        img = fn()
        img.save(OUT_ITEM / f"{name}.png")
        images.append(img)
        print(f"wrote {OUT_ITEM / (name + '.png')}")
    for name, fn in icons.items():
        img = fn()
        img.save(OUT_GUI / f"{name}.png")
        images.append(img)
        print(f"wrote {OUT_GUI / (name + '.png')}")

    scale = 6
    gap = 8
    per_row = 5
    rows = (len(images) + per_row - 1) // per_row
    cell = 32 * scale
    sheet = Image.new("RGBA", (per_row * (cell + gap) + gap, rows * (cell + gap) + gap),
                      (0x22, 0x18, 0x18, 0xFF))
    for i, img in enumerate(images):
        factor = max(1, cell // img.width)
        big = img.resize((img.width * factor, img.height * factor), Image.NEAREST)
        col = i % per_row
        row = i // per_row
        sheet.alpha_composite(big, (gap + col * (cell + gap), gap + row * (cell + gap)))
    sheet.save(PREVIEW)
    print(f"wrote preview {PREVIEW} ({len(images)} images)")


if __name__ == "__main__":
    main()
