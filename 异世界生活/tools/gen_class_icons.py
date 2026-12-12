"""
生成「异世界生活」职业选择界面的五个职业图标（32x32 RGBA PNG）。

为什么是脚本而不是手搓 PNG
--------------------------
1. 贴图要能被改：改一个坐标就能重画，不需要开画图软件；
2. 五个图标必须共用同一套描边/明暗规则，手画会走形；
3. 工程是纯 Java 构建，脚本不参与编译，跑一次就够了。

画法约定（与 MC 的像素画观感对齐）
-------------------------------
- 画布 32x32，硬边不抗锯齿（抗锯齿的图标在 GUI 里会糊）；
- 每个图形先在「主色」上画一遍，再叠 1px「亮色」当受光面；
- 最后统一按 alpha 膨胀 1px 生成深色描边，保证在任意背景上都读得清；
- 输出不含背景，背景由 Screen 里的卡片画。

用法：python tools/gen_class_icons.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

SIZE = 32

OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
PREVIEW = Path(__file__).resolve().parent / "icon-preview.png"

# 描边色：所有图标统一用近黑的暖灰，避免五个图标各描各的边
OUTLINE = (0x14, 0x10, 0x10, 0xFF)


def canvas():
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """给不透明像素外圈补 1px 描边。"""
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def metal(draw, points, dark, light, width):
    """一条金属笔画：先画深色底，再在偏左上 1px 处压一道亮色当受光面。"""
    draw.line(points, fill=dark, width=width, joint="curve")
    shadow_light = [(x - 1, y - 1) for (x, y) in points]
    draw.line(shadow_light, fill=light, width=max(1, width - 2), joint="curve")


# ---------------------------------------------------------------------------
# 狂战士：交叉双斧
# ---------------------------------------------------------------------------
def berserker():
    img = canvas()
    d = ImageDraw.Draw(img)
    wood_dark = (0x3C, 0x22, 0x14, 0xFF)
    wood_light = (0x8A, 0x58, 0x2C, 0xFF)
    steel = (0xB8, 0xB8, 0xC4, 0xFF)
    red_dark = (0x7A, 0x14, 0x18, 0xFF)
    red = (0xC8, 0x24, 0x26, 0xFF)
    red_light = (0xF2, 0x66, 0x4C, 0xFF)

    # 两根斧柄：左下→右上、右下→左上
    metal(d, [(9, 28), (23, 7)], wood_dark, wood_light, 3)
    metal(d, [(23, 28), (9, 7)], wood_dark, wood_light, 3)

    # 斧刃：圆角块状刃贴住柄顶，刃口朝外。
    # ⚠ 坑：多边形顶点数太少的尖角会画成「红星/火焰」，斧刃要的是圆角 + 厚刃背。
    d.polygon([(23, 3), (28, 3), (31, 6), (30, 11), (26, 13), (23, 10)], fill=red_dark)
    d.polygon([(24, 4), (27, 5), (29, 7), (28, 10), (25, 11), (24, 9)], fill=red)
    d.polygon([(25, 5), (27, 6), (28, 8), (26, 9), (25, 8)], fill=red_light)

    d.polygon([(9, 3), (4, 3), (1, 6), (2, 11), (6, 13), (9, 10)], fill=red_dark)
    d.polygon([(8, 4), (5, 5), (3, 7), (4, 10), (7, 11), (8, 9)], fill=red)
    d.polygon([(7, 5), (5, 6), (4, 8), (6, 9), (7, 8)], fill=red_light)

    # 交叉处的金属扣环（芯是暗红，不是白点——白点会被读成十字医疗包）
    d.ellipse([13, 14, 19, 20], fill=steel)
    d.ellipse([14, 15, 18, 19], fill=red_dark)
    d.ellipse([15, 16, 17, 18], fill=red_light)
    # 柄尾金属包头（3x2，贴着柄尾，不能画成方块脚）
    d.rectangle([7, 27, 10, 29], fill=steel)
    d.rectangle([22, 27, 25, 29], fill=steel)
    return outline(img)


# ---------------------------------------------------------------------------
# 剑士：竖直长剑 + 护手 + 剑气
# ---------------------------------------------------------------------------
def swordsman():
    img = canvas()
    d = ImageDraw.Draw(img)
    steel_dark = (0x6E, 0x7C, 0x96, 0xFF)
    steel = (0xC8, 0xD4, 0xE6, 0xFF)
    steel_light = (0xF6, 0xFA, 0xFF, 0xFF)
    gold_dark = (0x8A, 0x62, 0x18, 0xFF)
    gold = (0xE6, 0xB6, 0x3A, 0xFF)
    grip = (0x3A, 0x24, 0x1A, 0xFF)
    aura = (0x74, 0xB6, 0xF0, 0xAA)

    # 剑气：贴着剑身的两道短光，不画成散点（散点会被读成活字乱码）
    d.rectangle([9, 7, 10, 12], fill=aura)
    d.rectangle([9, 15, 10, 18], fill=aura)
    d.rectangle([22, 7, 23, 12], fill=aura)
    d.rectangle([22, 15, 23, 18], fill=aura)

    # 剑身：宽 7 的菱形，中间一道剑脊
    d.polygon([(16, 2), (20, 8), (20, 21), (12, 21), (12, 8)], fill=steel_dark)
    d.polygon([(16, 4), (18, 8), (18, 20), (14, 20), (14, 8)], fill=steel)
    d.line([(14, 7), (14, 19)], fill=steel_light, width=1)
    d.line([(16, 3), (16, 20)], fill=steel_dark, width=1)

    # 护手
    d.rectangle([8, 21, 24, 24], fill=gold_dark)
    d.rectangle([9, 21, 23, 22], fill=gold)

    # 握把与柄头
    d.rectangle([14, 24, 18, 28], fill=grip)
    d.line([(15, 24), (15, 28)], fill=(0x6A, 0x44, 0x30, 0xFF), width=1)
    d.rectangle([12, 28, 20, 30], fill=gold_dark)
    d.rectangle([13, 28, 19, 29], fill=gold)
    return outline(img)


# ---------------------------------------------------------------------------
# 刺客：交叉双匕首 + 毒滴
# ---------------------------------------------------------------------------
def assassin():
    img = canvas()
    d = ImageDraw.Draw(img)
    blade_dark = (0x4C, 0x5A, 0x74, 0xFF)
    blade = (0xB6, 0xC6, 0xD8, 0xFF)
    blade_light = (0xF2, 0xF8, 0xFF, 0xFF)
    grip = (0x24, 0x18, 0x24, 0xFF)
    poison_dark = (0x3E, 0x8A, 0x38, 0xFF)
    poison = (0x7C, 0xE0, 0x5A, 0xFF)

    # 匕首 1：柄在左下，刃指向右上（刃宽 4，比第一版收窄——太宽的刃像羽毛）
    d.line([(9, 27), (17, 20)], fill=grip, width=3)
    d.polygon([(16, 20), (24, 6), (26, 9), (19, 22)], fill=blade_dark)
    d.polygon([(17, 20), (24, 8), (25, 9), (19, 21)], fill=blade)
    d.line([(19, 18), (24, 9)], fill=blade_light, width=1)

    # 匕首 2：柄在右下，刃指向左上
    d.line([(23, 27), (15, 20)], fill=grip, width=3)
    d.polygon([(16, 20), (8, 6), (6, 9), (13, 22)], fill=blade_dark)
    d.polygon([(15, 20), (8, 8), (7, 9), (13, 21)], fill=blade)
    d.line([(13, 18), (8, 9)], fill=blade_light, width=1)

    # 交叉处护手 + 毒滴（刺客的辨识色）
    d.rectangle([13, 17, 19, 21], fill=grip)
    d.rectangle([14, 18, 18, 20], fill=poison_dark)
    d.ellipse([23, 23, 26, 26], fill=poison_dark)
    d.ellipse([24, 24, 25, 25], fill=poison)
    d.line([(24, 22), (24, 23)], fill=poison, width=1)
    return outline(img)


# ---------------------------------------------------------------------------
# 牧师：圣徽十字 + 光晕
# ---------------------------------------------------------------------------
def priest():
    img = canvas()
    d = ImageDraw.Draw(img)
    glow = (0xFF, 0xE0, 0x8C, 0x50)
    gold_dark = (0x8A, 0x60, 0x14, 0xFF)
    gold = (0xE8, 0xB4, 0x38, 0xFF)
    gold_light = (0xFF, 0xEE, 0xA8, 0xFF)

    # 光晕：两层半透明圆，读起来像「圣光」而不是实心圆盘
    d.ellipse([2, 2, 29, 29], fill=(0xFF, 0xE0, 0x8C, 0x28))
    d.ellipse([5, 5, 26, 26], fill=glow)

    # 十字架：竖柱 + 横臂，用矩形拼，边缘留深色
    d.rectangle([13, 5, 19, 27], fill=gold_dark)
    d.rectangle([7, 12, 25, 18], fill=gold_dark)
    d.rectangle([14, 6, 18, 26], fill=gold)
    d.rectangle([8, 13, 24, 17], fill=gold)
    # 受光面：竖柱左列 + 横臂上沿
    d.rectangle([12, 6, 13, 26], fill=gold_light)
    d.rectangle([8, 12, 24, 13], fill=gold_light)
    # 中心宝石
    d.rectangle([15, 14, 17, 16], fill=(0xFF, 0xFF, 0xFF, 0xFF))
    return outline(img)


# ---------------------------------------------------------------------------
# 游侠：弓 + 箭
# ---------------------------------------------------------------------------
def ranger():
    img = canvas()
    d = ImageDraw.Draw(img)
    wood_dark = (0x3E, 0x2A, 0x12, 0xFF)
    wood = (0x8A, 0x5E, 0x2C, 0xFF)
    wood_light = (0xC0, 0x8E, 0x4E, 0xFF)
    string = (0xDC, 0xDC, 0xD0, 0xFF)
    shaft = (0xE8, 0xE4, 0xD8, 0xFF)
    feather_dark = (0x2E, 0x6A, 0x34, 0xFF)
    feather = (0x66, 0xC0, 0x50, 0xFF)

    # 弓臂：弓背朝左的 C 形弧。第一版弧度太小，整幅图读成「一根斜线」，必须把弓拉满。
    bow = [(13, 3), (8, 6), (5, 11), (4, 16), (5, 21), (8, 26), (13, 29)]
    metal(d, bow, wood_dark, wood_light, 3)
    # 弓弦：竖直，绷在两端之间
    d.line([(13, 4), (13, 28)], fill=string, width=1)

    # 箭：水平穿弦，杆 + 箭头 + 尾羽
    d.line([(12, 16), (27, 16)], fill=(0x60, 0x54, 0x3E, 0xFF), width=3)
    d.line([(12, 16), (27, 16)], fill=shaft, width=1)
    d.polygon([(26, 12), (31, 16), (26, 20)], fill=(0x8A, 0x8A, 0x8A, 0xFF))
    d.polygon([(26, 14), (29, 16), (26, 18)], fill=(0xE0, 0xE0, 0xE8, 0xFF))
    # 尾羽
    d.polygon([(9, 12), (13, 14), (13, 16), (9, 15)], fill=feather_dark)
    d.polygon([(9, 20), (13, 18), (13, 16), (9, 17)], fill=feather_dark)
    d.polygon([(10, 13), (12, 14), (12, 15), (10, 15)], fill=feather)
    d.polygon([(10, 19), (12, 18), (12, 17), (10, 17)], fill=feather)
    return outline(img)


# ---------------------------------------------------------------------------
# 技能树图标（狂战士 5 个节点）
# 与职业图标共用同一条流水线：硬边、主色 + 受光面、最后统一 1px 描边。
# 五个图标的「主色 + 形状」刻意拉开：银蓝胸甲 / 铁砧血滴 / 蓝灰盾牌 / 红心尖刺 / 青绿旋风
# ---------------------------------------------------------------------------
def skill_unbreakable():
    """无惧痛苦（根）：银蓝胸甲 + 红心——「盔甲变成血」。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    plate_dark = (0x4A, 0x5A, 0x72, 0xFF)
    plate = (0x8C, 0x9E, 0xB8, 0xFF)
    plate_light = (0xC8, 0xD6, 0xE8, 0xFF)
    heart_dark = (0x8A, 0x14, 0x1A, 0xFF)
    heart = (0xD8, 0x30, 0x34, 0xFF)
    heart_light = (0xFF, 0x7A, 0x6A, 0xFF)

    d.polygon([(9, 6), (23, 6), (27, 12), (24, 27), (16, 30), (8, 27), (5, 12)], fill=plate_dark)
    d.polygon([(10, 8), (22, 8), (25, 13), (22, 26), (16, 28), (10, 26), (7, 13)], fill=plate)
    d.polygon([(11, 9), (14, 9), (11, 24), (9, 13)], fill=plate_light)
    d.polygon([(13, 6), (19, 6), (16, 11)], fill=(0x2A, 0x22, 0x22, 0xFF))

    d.ellipse([10, 15, 16, 21], fill=heart_dark)
    d.ellipse([16, 15, 22, 21], fill=heart_dark)
    d.polygon([(10, 19), (22, 19), (16, 27)], fill=heart_dark)
    d.ellipse([11, 16, 15, 20], fill=heart)
    d.ellipse([17, 16, 21, 20], fill=heart)
    d.polygon([(11, 19), (21, 19), (16, 25)], fill=heart)
    d.ellipse([12, 17, 14, 19], fill=heart_light)
    return outline(img)


def skill_blood_tempering():
    """血之淬炼：铁砧 + 血滴——把血淬进铁里。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    iron_dark = (0x3A, 0x3A, 0x42, 0xFF)
    iron = (0x7A, 0x7E, 0x8C, 0xFF)
    iron_light = (0xB6, 0xBA, 0xC8, 0xFF)
    blood_dark = (0x7A, 0x0E, 0x14, 0xFF)
    blood = (0xC8, 0x22, 0x28, 0xFF)

    d.polygon([(6, 12), (26, 12), (23, 18), (19, 18), (19, 23), (26, 27), (6, 27), (13, 23), (13, 18), (9, 18)],
              fill=iron_dark)
    d.polygon([(8, 13), (24, 13), (22, 16), (18, 16), (18, 22), (24, 25), (8, 25), (14, 22), (14, 16), (10, 16)],
              fill=iron)
    d.line([(9, 13), (23, 13)], fill=iron_light, width=1)

    d.ellipse([13, 4, 19, 10], fill=blood_dark)
    d.polygon([(16, 1), (19, 6), (13, 6)], fill=blood_dark)
    d.ellipse([14, 5, 17, 9], fill=blood)
    d.ellipse([14, 5, 15, 6], fill=(0xFF, 0x8A, 0x7A, 0xFF))
    return outline(img)


def skill_ironhide():
    """铁皮：蓝灰盾牌 + 金十字——单纯加厚。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    rim = (0x5A, 0x46, 0x2A, 0xFF)
    steel_dark = (0x46, 0x52, 0x66, 0xFF)
    steel = (0x8E, 0xA0, 0xB8, 0xFF)
    steel_light = (0xD0, 0xDC, 0xEC, 0xFF)
    rivet = (0xE8, 0xD8, 0xA8, 0xFF)

    d.polygon([(16, 2), (28, 7), (26, 20), (16, 30), (6, 20), (4, 7)], fill=rim)
    d.polygon([(16, 4), (26, 8), (24, 19), (16, 28), (8, 19), (6, 8)], fill=steel_dark)
    d.polygon([(16, 6), (24, 9), (22, 18), (16, 26), (10, 18), (8, 9)], fill=steel)
    d.polygon([(11, 8), (14, 8), (10, 18), (9, 12)], fill=steel_light)

    d.rectangle([14, 10, 18, 24], fill=(0xC8, 0xA0, 0x40, 0xFF))
    d.rectangle([9, 14, 23, 18], fill=(0xC8, 0xA0, 0x40, 0xFF))
    d.line([(15, 11), (15, 23)], fill=(0xF0, 0xDC, 0x9A, 0xFF), width=1)
    for rx, ry in [(10, 8), (22, 8), (10, 21), (22, 21)]:
        d.rectangle([rx, ry, rx + 1, ry + 1], fill=rivet)
    return outline(img)


def skill_pain_feast():
    """痛觉盛宴：红心 + 八根尖刺——「疼得越狠吃得越香」。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    spike = (0x7A, 0x2A, 0x14, 0xFF)
    spike_light = (0xD0, 0x6A, 0x2A, 0xFF)
    heart_dark = (0x8A, 0x14, 0x1A, 0xFF)
    heart = (0xE0, 0x34, 0x34, 0xFF)
    heart_light = (0xFF, 0x8A, 0x6A, 0xFF)

    for dx, dy in [(-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (1, -1), (-1, 1), (1, 1)]:
        d.line([(16 + dx * 6, 16 + dy * 6), (16 + dx * 13, 16 + dy * 13)], fill=spike, width=3)
        d.line([(16 + dx * 6, 16 + dy * 6), (16 + dx * 13, 16 + dy * 13)], fill=spike_light, width=1)

    d.ellipse([8, 9, 16, 17], fill=heart_dark)
    d.ellipse([16, 9, 24, 17], fill=heart_dark)
    d.polygon([(8, 14), (24, 14), (16, 25)], fill=heart_dark)
    d.ellipse([9, 10, 15, 16], fill=heart)
    d.ellipse([17, 10, 23, 16], fill=heart)
    d.polygon([(9, 14), (23, 14), (16, 23)], fill=heart)
    d.ellipse([10, 11, 12, 13], fill=heart_light)
    return outline(img)


def skill_second_wind():
    """二次呼吸：青绿旋风 + 向上箭头——一口气又续上来。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    wind_dark = (0x1E, 0x5A, 0x52, 0xFF)
    wind = (0x3E, 0xA8, 0x92, 0xFF)
    wind_light = (0x9A, 0xEA, 0xD4, 0xFF)

    arcs = [
        [(4, 25), (10, 28), (16, 28), (22, 25)],
        [(6, 20), (11, 22), (16, 22), (21, 20), (25, 17)],
        [(8, 16), (12, 17), (16, 17), (20, 15), (23, 12)],
    ]
    for pts in arcs:
        metal(d, pts, wind_dark, wind_light, 3)

    d.polygon([(16, 2), (23, 10), (18, 10), (18, 15), (14, 15), (14, 10), (9, 10)], fill=wind_dark)
    d.polygon([(16, 4), (21, 9), (17, 9), (17, 14), (15, 14), (15, 9), (11, 9)], fill=wind)
    d.line([(16, 5), (16, 13)], fill=(0xF0, 0xFF, 0xFA, 0xFF), width=1)
    return outline(img)


def skill_blood_demon_wrath():
    """血魔之怒：三道血色爪痕 + 一滴血——与「无惧痛苦」并列的另一条路。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    claw_dark = (0x5A, 0x0A, 0x14, 0xFF)
    claw = (0xC0, 0x1E, 0x2A, 0xFF)
    claw_light = (0xF2, 0x6A, 0x5A, 0xFF)
    blood_dark = (0x7A, 0x0E, 0x14, 0xFF)
    blood = (0xD8, 0x2A, 0x30, 0xFF)

    # 三道平行的弧形爪痕：暗底宽 4 → 主色宽 2 → 受光面 1
    for offset in (3, 10, 17):
        pts = [(offset, 2), (offset + 4, 8), (offset + 7, 15), (offset + 9, 21)]
        d.line(pts, fill=claw_dark, width=4, joint="curve")
        d.line([(x - 1, y) for (x, y) in pts], fill=claw, width=2, joint="curve")
        d.line([(x - 1, y - 1) for (x, y) in pts], fill=claw_light, width=1, joint="curve")

    # 底部一滴血（爪痕末端滴下来的那一下，也是「血」的辨识点）
    d.ellipse([5, 24, 11, 30], fill=blood_dark)
    d.ellipse([6, 25, 10, 29], fill=blood)
    d.ellipse([7, 26, 8, 27], fill=(0xFF, 0x9A, 0x8A, 0xFF))
    d.polygon([(8, 21), (11, 26), (5, 26)], fill=blood_dark)
    return outline(img)


def skill_assassination_expert():
    """暗杀专家：暗影里的单把匕首 + 一滴血（与「刺客」职业图标的交叉双匕首区分）。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    shadow = (0x24, 0x1A, 0x32, 0xFF)
    blade_dark = (0x46, 0x54, 0x6E, 0xFF)
    blade = (0xC8, 0xD4, 0xE6, 0xFF)
    blade_light = (0xF4, 0xF9, 0xFF, 0xFF)
    grip = (0x2A, 0x1A, 0x22, 0xFF)
    guard = (0x8A, 0x6A, 0x30, 0xFF)
    blood = (0xC8, 0x22, 0x28, 0xFF)

    # 背后的暗影轮廓：让「暗杀」和普通匕首区分开
    d.ellipse([5, 4, 27, 26], fill=shadow)

    # 匕首：刃从右上斜向左下
    d.polygon([(22, 3), (26, 7), (14, 21), (9, 16)], fill=blade_dark)
    d.polygon([(21, 5), (24, 8), (13, 19), (10, 16)], fill=blade)
    d.line([(20, 6), (13, 17)], fill=blade_light, width=1)

    # 护手与柄
    d.line([(7, 13), (14, 20)], fill=guard, width=2)
    d.line([(10, 19), (4, 26)], fill=grip, width=3)

    # 血滴（刃尖下方）
    d.polygon([(24, 17), (27, 22), (21, 22)], fill=blood)
    d.ellipse([21, 21, 27, 27], fill=blood)
    d.ellipse([23, 23, 24, 24], fill=(0xFF, 0x9A, 0x8A, 0xFF))
    return outline(img)


ICONS = {
    # 职业图标（职业选择界面）
    "class_berserker": berserker,
    "class_swordsman": swordsman,
    "class_assassin": assassin,
    "class_priest": priest,
    "class_ranger": ranger,
    # 技能图标（狂战士技能树）
    "skill_unbreakable": skill_unbreakable,
    "skill_blood_tempering": skill_blood_tempering,
    "skill_ironhide": skill_ironhide,
    "skill_pain_feast": skill_pain_feast,
    "skill_second_wind": skill_second_wind,
    "skill_blood_demon_wrath": skill_blood_demon_wrath,
    "skill_assassination_expert": skill_assassination_expert,
}


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    images = []
    for name, fn in ICONS.items():
        img = fn()
        img.save(OUT_DIR / f"{name}.png")
        images.append(img)
        print(f"wrote {OUT_DIR / (name + '.png')}")

    # 预览图：放大 6 倍，每行 5 张（职业一行、技能一行），深灰底模拟 GUI 卡片
    scale = 6
    gap = 8
    per_row = 5
    rows = (len(images) + per_row - 1) // per_row
    cell = SIZE * scale
    sheet = Image.new("RGBA", (per_row * (cell + gap) + gap, rows * (cell + gap) + gap),
                      (0x22, 0x18, 0x18, 0xFF))
    for i, img in enumerate(images):
        big = img.resize((cell, cell), Image.NEAREST)
        col = i % per_row
        row = i // per_row
        sheet.alpha_composite(big, (gap + col * (cell + gap), gap + row * (cell + gap)))
    sheet.save(PREVIEW)
    print(f"wrote preview {PREVIEW} ({len(images)} icons, {per_row} per row)")


if __name__ == "__main__":
    main()
