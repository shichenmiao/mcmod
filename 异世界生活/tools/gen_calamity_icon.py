"""生成「灾兆群袭」技能图标（32x32 RGBA PNG）。

为什么单独一个脚本而不是塞进 gen_class_icons.py
------------------------------------------------
gen_class_icons.py 只覆盖最早那 7 张图标（后加的 4 张不在里面）。为了不「顺手重写」
别人的资源，这里只产出新图标，风格沿用同一套约定：硬边、主色 + 亮色受光面、最后统一 1px 描边。

图案：三把飞刀呈扇形放射 + 中心一点血光（与「死兆」的单体标记图标区分开）。
用法：python tools/gen_calamity_icon.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

SIZE = 32
OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
OUT_NAME = "skill_calamity_swarm"

OUTLINE = (0x14, 0x10, 0x10, 0xFF)

# 刀身钢色 / 受光面 / 护手 / 柄 / 血光
STEEL = (0x9A, 0xA6, 0xB4, 0xFF)
STEEL_LIGHT = (0xE4, 0xEC, 0xF6, 0xFF)
GUARD = (0x7A, 0x5A, 0x2E, 0xFF)
HILT = (0x3C, 0x22, 0x14, 0xFF)
BLOOD = (0x8E, 0x1B, 0x1B, 0xFF)
BLOOD_LIGHT = (0xD1, 0x3A, 0x3A, 0xFF)


def canvas():
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """给不透明像素外圈补 1px 描边（与 gen_class_icons.py 同一套做法）。"""
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def one_dagger():
    """一把朝上的匕首：刀尖 (16,3) → 柄尾 (16,24)。放在 32x32 画布中央，方便旋转。"""
    img = canvas()
    d = ImageDraw.Draw(img)
    # 刀身（3px 宽）+ 左上 1px 受光面
    d.line([(16, 3), (16, 17)], fill=STEEL, width=3)
    d.line([(15, 5), (15, 15)], fill=STEEL_LIGHT, width=1)
    # 护手
    d.line([(12, 18), (20, 18)], fill=GUARD, width=2)
    # 刀柄
    d.line([(16, 20), (16, 25)], fill=HILT, width=2)
    return img


def calamity():
    img = canvas()
    # 三把刀：正上、左上、右上，围成扇形（角度取整避免旋转出半透明像素）
    for angle in (0, -38, 38):
        blade = one_dagger()
        if angle:
            blade = blade.rotate(angle, resample=Image.NEAREST, center=(16, 16))
        img = Image.alpha_composite(img, blade)

    # 中心一团血光：让图标一眼看出「群袭」而不是「一把刀」。
    # 半径压到 2.5 格，避免盖住三把刀的护手与柄——32px 下刀形比血球更重要。
    d = ImageDraw.Draw(img)
    d.ellipse([(14, 14), (18, 18)], fill=BLOOD)
    d.ellipse([(15, 15), (16, 16)], fill=BLOOD_LIGHT)
    return outline(img)


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    img = calamity()
    path = OUT_DIR / f"{OUT_NAME}.png"
    img.save(path)
    print(f"wrote {path} ({img.size[0]}x{img.size[1]})")


if __name__ == "__main__":
    main()
