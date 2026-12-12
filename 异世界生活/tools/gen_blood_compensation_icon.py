"""
生成「鲜血代偿」的技能图标（32x32 RGBA PNG）。

为什么手搓像素而不是画图软件
--------------------------
1. 图标必须与另外 13 张技能图标共用同一套「深色 1px 描边 + 左上受光」规则，
   手画会走形；脚本化之后改一个坐标就能重画。
2. 工程是纯 Java 构建，脚本不参与编译，跑一次就够了。

图案语义
--------
一滴血（= 血魔流派），内部一个加号（= 代偿/回血）。
血滴越往下越窄，加号偏上，保证 32px 缩到 HUD 里也读得出来。

画法约定（照抄 tools/gen_class_icons.py）
--------------------------------------
- 32x32 硬边、不抗锯齿（抗锯齿在 GUI 里会糊）；
- 先铺暗红，再在偏左上压亮红当受光面；
- 最后按 alpha 膨胀 1px 生成统一描边色。

用法：python tools/gen_blood_compensation_icon.py
"""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

SIZE = 32
OUT_DIR = Path(__file__).resolve().parent.parent / "src/main/resources/assets/isekai_life/textures/gui"
OUT_NAME = "skill_blood_compensation.png"

OUTLINE = (0x14, 0x10, 0x10, 0xFF)   # 与其它 13 张技能图标同一个描边色
BLOOD_DARK = (0x7A, 0x14, 0x18, 0xFF)
BLOOD_MID = (0xA8, 0x22, 0x26, 0xFF)
BLOOD_LIGHT = (0xD8, 0x46, 0x42, 0xFF)
GLYPH = (0xFF, 0xD0, 0xCC, 0xFF)


def canvas():
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    """给不透明像素外圈补 1px 描边（与 gen_class_icons.py 同一实现）。"""
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def blood_drop():
    img = canvas()
    d = ImageDraw.Draw(img)

    # 滴形：上方尖、中段最宽、底部收成圆角。坐标是手调的，别用椭圆——
    # 椭圆画出来的「血滴」在 32px 下会被认成气球。
    d.polygon(
        [(16, 2), (18, 6), (21, 10), (23, 14), (24, 19), (23, 23), (20, 26),
         (16, 28), (12, 26), (9, 23), (8, 19), (9, 14), (11, 10), (14, 6)],
        fill=BLOOD_DARK,
    )
    # 中段提亮：偏左上，模拟受光；只铺左半边，右半边留暗红做体积
    d.polygon(
        [(15, 6), (18, 11), (20, 16), (20, 21), (17, 25), (14, 23), (12, 17), (12, 11)],
        fill=BLOOD_MID,
    )
    d.line([(13, 9), (11, 14), (11, 18)], fill=BLOOD_LIGHT, width=1)

    # 加号：横 3px 高、竖 3px 宽，居中偏下一点。
    # ⚠ 别放大到 7x7：那样会把血滴轮廓吃掉，远看变成「红十字」。
    d.rectangle([13, 16, 18, 18], fill=GLYPH)
    d.rectangle([15, 14, 16, 21], fill=GLYPH)

    return outline(img)


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / OUT_NAME
    blood_drop().save(path)
    with Image.open(path) as chk:
        print(f"wrote {path} ({chk.width}x{chk.height}, {path.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
