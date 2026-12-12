"""锻造师副职业的全部贴图（一次性生成，产物直接进 assets）。

产物：
  textures/gui/profession_forgesmith.png        32x32 副职业卡片图标
  textures/gui/talent_forge_*.png               32x32 五个天赋节点
  textures/item/forge_steel_ingot.png           16x16 异界精钢锭
  textures/block/molten_forge_steel_still.png   16x16 熔融精钢（静止）
  textures/block/molten_forge_steel_flow.png    16x16 熔融精钢（流动）

风格对齐 gen_class_icons.py：透明底、单像素描边、2~3 级明暗。
⚠ 描边必须按「实心轮廓外扩」做，不能按 alpha 膨胀差（会把中空部分填满，见炼药锅那次踩坑）。
"""

from PIL import Image, ImageDraw
import os
import random

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..",
                    "src", "main", "resources", "assets", "isekai_life", "textures")

OUTLINE = (24, 20, 26, 255)
IRON_DARK = (74, 78, 90, 255)
IRON_MID = (120, 126, 140, 255)
IRON_LIGHT = (176, 182, 196, 255)
WOOD_DARK = (86, 54, 30, 255)
WOOD_MID = (132, 88, 48, 255)
EMBER = (240, 150, 52, 255)
EMBER_DARK = (176, 84, 30, 255)
STEEL_BLUE = (128, 156, 188, 255)
STEEL_DARK = (62, 82, 104, 255)


def blank(size):
    return Image.new("RGBA", (size, size), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """按不透明区域的 4 邻域外扩一圈描边（不会填中空）。"""
    src = img.load()
    w, h = img.size
    out = img.copy()
    dst = out.load()
    for y in range(h):
        for x in range(w):
            if src[x, y][3] != 0:
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < w and 0 <= ny < h and src[nx, ny][3] != 0:
                    dst[x, y] = color
                    break
    return out


def save(img, *parts):
    path = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    print("wrote", os.path.relpath(path, ROOT), img.size)


# ----------------------------------------------------------------------
# 副职业图标：铁砧 + 锤子 + 火星
# ----------------------------------------------------------------------
def profession_icon():
    img = blank(32)
    d = ImageDraw.Draw(img)

    # 铁砧：上宽下窄的梯形 + 底座
    d.polygon([(6, 14), (26, 14), (24, 19), (8, 19)], fill=IRON_MID)
    d.polygon([(6, 14), (26, 14), (26, 16), (6, 16)], fill=IRON_LIGHT)
    d.rectangle([12, 19, 20, 23], fill=IRON_DARK)
    d.rectangle([9, 23, 23, 26], fill=IRON_MID)
    d.rectangle([9, 25, 23, 26], fill=IRON_DARK)

    # 锤子（斜放在铁砧上）
    d.line([(18, 8), (24, 14)], fill=WOOD_MID, width=2)
    d.rectangle([16, 4, 22, 9], fill=IRON_LIGHT)
    d.rectangle([16, 7, 22, 9], fill=IRON_MID)

    # 火星
    d.point([(9, 10), (11, 8), (13, 11)], fill=EMBER)
    d.point([(8, 12)], fill=EMBER_DARK)

    save(outline(img), "gui", "profession_forgesmith.png")


# ----------------------------------------------------------------------
# 五个天赋图标
# ----------------------------------------------------------------------
def talent_apprentice():
    img = blank(32)
    d = ImageDraw.Draw(img)
    # 小铁锤
    d.line([(10, 24), (20, 12)], fill=WOOD_MID, width=3)
    d.rectangle([16, 6, 26, 13], fill=IRON_LIGHT)
    d.rectangle([16, 10, 26, 13], fill=IRON_MID)
    save(outline(img), "gui", "talent_forge_apprentice.png")


def talent_fuel():
    img = blank(32)
    d = ImageDraw.Draw(img)
    # 煤块
    d.polygon([(8, 18), (18, 12), (27, 17), (24, 26), (11, 26)], fill=(52, 50, 58, 255))
    d.polygon([(12, 18), (18, 14), (23, 17), (21, 22), (14, 22)], fill=(78, 76, 86, 255))
    # 火苗
    d.polygon([(16, 4), (21, 11), (17, 14), (13, 10)], fill=EMBER)
    d.polygon([(16, 7), (18, 11), (15, 12)], fill=(255, 214, 120, 255))
    save(outline(img), "gui", "talent_forge_fuel.png")


def talent_heart():
    img = blank(32)
    d = ImageDraw.Draw(img)
    # 炉膛：外框 + 内焰
    d.rectangle([6, 10, 26, 26], fill=IRON_DARK)
    d.rectangle([9, 13, 23, 24], fill=(40, 22, 18, 255))
    d.polygon([(16, 14), (21, 22), (16, 24), (11, 22)], fill=EMBER)
    d.polygon([(16, 17), (18, 22), (14, 22)], fill=(255, 226, 140, 255))
    d.rectangle([6, 10, 26, 12], fill=IRON_MID)
    save(outline(img), "gui", "talent_forge_heart.png")


def talent_pattern():
    img = blank(32)
    d = ImageDraw.Draw(img)
    # 砂模：一块方框，中间凹槽
    d.rectangle([6, 8, 26, 24], fill=(196, 160, 108, 255))
    d.rectangle([6, 8, 26, 11], fill=(220, 186, 132, 255))
    d.rectangle([11, 13, 21, 20], fill=(120, 92, 56, 255))
    d.rectangle([13, 15, 19, 18], fill=(86, 62, 36, 255))
    save(outline(img), "gui", "talent_forge_pattern.png")


def talent_multi():
    img = blank(32)
    d = ImageDraw.Draw(img)
    # 两件叠放的铸件
    d.rectangle([6, 16, 18, 26], fill=IRON_MID)
    d.rectangle([6, 16, 18, 18], fill=IRON_LIGHT)
    d.rectangle([14, 8, 26, 18], fill=STEEL_BLUE)
    d.rectangle([14, 8, 26, 10], fill=(178, 204, 228, 255))
    d.point([(22, 20)], fill=EMBER)
    save(outline(img), "gui", "talent_forge_multi.png")


# ----------------------------------------------------------------------
# 异界精钢锭（16x16，物品贴图）
# ----------------------------------------------------------------------
def ingot_item():
    img = blank(16)
    d = ImageDraw.Draw(img)
    d.polygon([(3, 11), (5, 5), (13, 5), (13, 11)], fill=STEEL_BLUE)
    d.polygon([(3, 11), (5, 5), (13, 5), (13, 7), (3, 12)], fill=(178, 204, 228, 255))
    d.rectangle([3, 11, 13, 12], fill=STEEL_DARK)
    d.point([(7, 8)], fill=(240, 246, 252, 255))
    save(outline(img), "item", "forge_steel_ingot.png")


# ----------------------------------------------------------------------
# 熔融精钢：灰阶（匠魂按材料颜色染色，所以这里必须是灰阶）
# ----------------------------------------------------------------------
def molten_textures():
    for name, seed in (("molten_forge_steel_still", 7), ("molten_forge_steel_flow", 13)):
        rnd = random.Random(seed)
        img = blank(16)
        d = ImageDraw.Draw(img)
        for y in range(16):
            for x in range(16):
                v = 150 + rnd.randint(-26, 40)
                v = max(96, min(216, v))
                d.point((x, y), fill=(v, v, v, 255))
        save(img, "block", name + ".png")


if __name__ == "__main__":
    profession_icon()
    talent_apprentice()
    talent_fuel()
    talent_heart()
    talent_pattern()
    talent_multi()
    ingot_item()
    molten_textures()
