"""
生成「异世界行囊系统」的全部 20 张 16×16 硬边像素物品贴图与 20 个物品模型 JSON。

覆盖清单：
  1. 行囊本体（10 款）：
     coarse_backpack / mageweave_backpack / astral_backpack / dimensional_backpack /
     miner_backpack / alchemist_backpack / forgesmith_backpack /
     chef_backpack / runesmith_backpack / weaver_backpack
  2. 通用功能插件（5 款）：
     plugin_magnet / plugin_filter / plugin_refill / plugin_stack / plugin_void
  3. 行囊专属挂件（5 款）：
     charm_wind_bell / charm_miner_lantern / charm_lucky_cat_bell /
     charm_senior_badge / charm_feather_clasp

画法遵循 tools/gen_brewing_assets.py 约定：
  - 16×16 硬边不抗锯齿，主色 + 左上高光 + 右下暗面 + 统一 1px 深色外描边；
  - 校验全部 20 张 PNG 尺寸严格 16×16 且字节指纹互不相同。

用法：python3 tools/gen_backpack_assets.py
"""

import hashlib
import json
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/isekai_life"
OUT_ITEM = ASSETS / "textures/item"
OUT_MODEL = ASSETS / "models/item"

OUTLINE = (0x14, 0x10, 0x14, 0xFF)


def canvas(w=16, h=16):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def outline(img, color=OUTLINE):
    alpha = img.getchannel("A")
    grown = alpha.filter(ImageFilter.MaxFilter(3))
    ring = ImageChops.subtract(grown, alpha)
    layer = Image.new("RGBA", img.size, color)
    layer.putalpha(ring)
    return Image.alpha_composite(layer, img)


def draw_base_pack(body, light, dark, flap, strap, buckle, side_pocket=True, wide=False):
    img = canvas()
    d = ImageDraw.Draw(img)
    x0, x1 = (3, 12) if wide else (4, 11)
    # 顶部提手
    d.rectangle([6, 2, 9, 2], fill=strap)
    # 侧袋
    if side_pocket:
        d.rectangle([x0 - 1, 8, x0 - 1, 12], fill=dark)
        d.rectangle([x1 + 1, 8, x1 + 1, 12], fill=dark)
    # 主包体
    d.rectangle([x0, 4, x1, 13], fill=body)
    d.rectangle([x0, 4, x0 + 1, 12], fill=light)
    d.rectangle([x1 - 1, 5, x1, 13], fill=dark)
    d.rectangle([x0, 13, x1, 13], fill=dark)
    # 翻盖
    d.rectangle([x0, 3, x1, 6], fill=flap)
    d.rectangle([x0, 3, x1 - 1, 4], fill=light)
    # 双背带/竖扣带
    d.rectangle([5, 5, 5, 12], fill=strap)
    d.rectangle([10, 5, 10, 12], fill=strap)
    # 中央卡扣
    d.rectangle([7, 6, 8, 7], fill=buckle)
    return img, d


# ======================== 10 款行囊 ========================

def coarse_backpack():
    img, d = draw_base_pack(
        body=(0x8F, 0x62, 0x3D, 0xFF),
        light=(0xB5, 0x83, 0x56, 0xFF),
        dark=(0x63, 0x41, 0x26, 0xFF),
        flap=(0x7A, 0x51, 0x31, 0xFF),
        strap=(0x4D, 0x33, 0x1F, 0xFF),
        buckle=(0xC8, 0xC8, 0xCE, 0xFF),
        side_pocket=False,
        wide=False,
    )
    d.point((6, 10), fill=(0xD8, 0xB8, 0x88, 0xFF))
    d.point((9, 10), fill=(0xD8, 0xB8, 0x88, 0xFF))
    return outline(img)


def mageweave_backpack():
    img, d = draw_base_pack(
        body=(0x5E, 0x3A, 0x8C, 0xFF),
        light=(0x85, 0x5B, 0xBA, 0xFF),
        dark=(0x3C, 0x22, 0x5E, 0xFF),
        flap=(0x6E, 0x45, 0xA3, 0xFF),
        strap=(0xB0, 0x82, 0x38, 0xFF),
        buckle=(0xF6, 0xD2, 0x65, 0xFF),
        side_pocket=True,
        wide=False,
    )
    d.rectangle([6, 9, 9, 10], fill=(0xC2, 0x8D, 0xFF, 0xFF))
    return outline(img)


def astral_backpack():
    img, d = draw_base_pack(
        body=(0x24, 0x4C, 0x8A, 0xFF),
        light=(0x48, 0x7A, 0xC4, 0xFF),
        dark=(0x16, 0x2E, 0x59, 0xFF),
        flap=(0x2E, 0x5F, 0xA8, 0xFF),
        strap=(0xD9, 0xB4, 0x5B, 0xFF),
        buckle=(0x7C, 0xF5, 0xFF, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 星芒点缀
    d.point((7, 10), fill=(0xFF, 0xFF, 0xFF, 0xFF))
    d.point((8, 9), fill=(0x9E, 0xF8, 0xFF, 0xFF))
    d.point((8, 11), fill=(0x9E, 0xF8, 0xFF, 0xFF))
    d.point((6, 10), fill=(0x9E, 0xF8, 0xFF, 0xFF))
    d.point((9, 10), fill=(0x9E, 0xF8, 0xFF, 0xFF))
    return outline(img)


def dimensional_backpack():
    img, d = draw_base_pack(
        body=(0x1F, 0x19, 0x38, 0xFF),
        light=(0x3E, 0x2F, 0x6B, 0xFF),
        dark=(0x11, 0x0C, 0x22, 0xFF),
        flap=(0x2D, 0x22, 0x52, 0xFF),
        strap=(0x28, 0xB8, 0xA0, 0xFF),
        buckle=(0x58, 0xFF, 0xE0, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 次元漩涡核心
    d.rectangle([6, 8, 9, 11], fill=(0x12, 0x5E, 0x6E, 0xFF))
    d.rectangle([7, 9, 8, 10], fill=(0x7E, 0xFF, 0xEA, 0xFF))
    d.point((6, 8), fill=(0xC7, 0x7D, 0xFF, 0xFF))
    d.point((9, 11), fill=(0xC7, 0x7D, 0xFF, 0xFF))
    return outline(img)


def miner_backpack():
    img, d = draw_base_pack(
        body=(0x4E, 0x54, 0x5C, 0xFF),
        light=(0x73, 0x7B, 0x86, 0xFF),
        dark=(0x32, 0x36, 0x3D, 0xFF),
        flap=(0x8F, 0x64, 0x2E, 0xFF),
        strap=(0xC9, 0x92, 0x38, 0xFF),
        buckle=(0x38, 0xF2, 0xFF, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 矿晶徽记
    d.rectangle([7, 9, 8, 11], fill=(0x34, 0xE5, 0xFF, 0xFF))
    d.point((7, 8), fill=(0xA8, 0xFA, 0xFF, 0xFF))
    return outline(img)


def alchemist_backpack():
    img, d = draw_base_pack(
        body=(0x25, 0x5E, 0x4B, 0xFF),
        light=(0x3F, 0x8A, 0x70, 0xFF),
        dark=(0x17, 0x3D, 0x30, 0xFF),
        flap=(0x5E, 0x3E, 0x2B, 0xFF),
        strap=(0x9E, 0x72, 0x44, 0xFF),
        buckle=(0x7E, 0xF5, 0x9B, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 炼金药瓶徽记
    d.rectangle([7, 9, 8, 11], fill=(0x57, 0xE8, 0x7E, 0xFF))
    d.point((7, 8), fill=(0xD6, 0xF7, 0xFF, 0xFF))
    d.point((8, 8), fill=(0xD6, 0xF7, 0xFF, 0xFF))
    return outline(img)


def forgesmith_backpack():
    img, d = draw_base_pack(
        body=(0x59, 0x2B, 0x24, 0xFF),
        light=(0x85, 0x43, 0x38, 0xFF),
        dark=(0x38, 0x18, 0x14, 0xFF),
        flap=(0x4A, 0x4D, 0x54, 0xFF),
        strap=(0x78, 0x7C, 0x85, 0xFF),
        buckle=(0xFF, 0x8C, 0x32, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 熔炉铁砧火纹
    d.rectangle([6, 9, 9, 10], fill=(0xFF, 0x6E, 0x24, 0xFF))
    d.rectangle([7, 10, 8, 11], fill=(0xFF, 0xD2, 0x57, 0xFF))
    return outline(img)


def chef_backpack():
    img, d = draw_base_pack(
        body=(0xA8, 0x5A, 0x2A, 0xFF),
        light=(0xCF, 0x7E, 0x46, 0xFF),
        dark=(0x73, 0x38, 0x16, 0xFF),
        flap=(0xE6, 0xD5, 0xB8, 0xFF),
        strap=(0x8C, 0x2D, 0x23, 0xFF),
        buckle=(0xFF, 0xCC, 0x4D, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 暖汤碗徽记
    d.rectangle([6, 10, 9, 11], fill=(0xF5, 0xEB, 0xD6, 0xFF))
    d.rectangle([7, 9, 8, 9], fill=(0xFF, 0x99, 0x33, 0xFF))
    return outline(img)


def runesmith_backpack():
    img, d = draw_base_pack(
        body=(0x31, 0x2A, 0x6E, 0xFF),
        light=(0x51, 0x47, 0xA3, 0xFF),
        dark=(0x1D, 0x18, 0x47, 0xFF),
        flap=(0x46, 0x30, 0x7A, 0xFF),
        strap=(0xD4, 0xAF, 0x37, 0xFF),
        buckle=(0xE0, 0x66, 0xFF, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 符文刻印
    d.rectangle([7, 8, 8, 11], fill=(0xDF, 0x80, 0xFF, 0xFF))
    d.point((6, 9), fill=(0x99, 0xE6, 0xFF, 0xFF))
    d.point((9, 10), fill=(0x99, 0xE6, 0xFF, 0xFF))
    return outline(img)


def weaver_backpack():
    img, d = draw_base_pack(
        body=(0x73, 0x34, 0x6A, 0xFF),
        light=(0xA3, 0x55, 0x97, 0xFF),
        dark=(0x4A, 0x1E, 0x44, 0xFF),
        flap=(0x3B, 0x6E, 0x9C, 0xFF),
        strap=(0xE8, 0xC8, 0x72, 0xFF),
        buckle=(0xB8, 0xFF, 0xF2, 0xFF),
        side_pocket=True,
        wide=True,
    )
    # 星纬交织金线
    d.line([(6, 9), (9, 11)], fill=(0xFF, 0xE4, 0x8F, 0xFF), width=1)
    d.line([(6, 11), (9, 9)], fill=(0x8F, 0xF7, 0xFF, 0xFF), width=1)
    return outline(img)


# ======================== 5 款通用功能插件 ========================

def plugin_plate(accent_dark, accent_light):
    img = canvas()
    d = ImageDraw.Draw(img)
    # 黄铜魔纹底板
    d.rectangle([3, 3, 12, 12], fill=(0x36, 0x42, 0x58, 0xFF))
    d.rectangle([3, 3, 12, 3], fill=(0xD6, 0xAC, 0x5C, 0xFF))
    d.rectangle([3, 12, 12, 12], fill=(0x8C, 0x69, 0x30, 0xFF))
    d.rectangle([3, 4, 3, 11], fill=(0xBD, 0x93, 0x48, 0xFF))
    d.rectangle([12, 4, 12, 11], fill=(0x75, 0x56, 0x26, 0xFF))
    d.point((4, 4), fill=accent_light)
    d.point((11, 11), fill=accent_dark)
    return img, d


def plugin_magnet():
    img, d = plugin_plate((0x3B, 0x78, 0xC2, 0xFF), (0xDB, 0x44, 0x44, 0xFF))
    # U 形磁铁
    d.rectangle([5, 5, 6, 10], fill=(0xE0, 0x43, 0x43, 0xFF))
    d.rectangle([9, 5, 10, 10], fill=(0x3D, 0x89, 0xE8, 0xFF))
    d.rectangle([6, 9, 9, 10], fill=(0x9EA4B0 >> 16 & 255, 0xA4, 0xB0, 0xFF))
    d.rectangle([5, 5, 6, 6], fill=(0xFF, 0xDF, 0xDF, 0xFF))
    d.rectangle([9, 5, 10, 6], fill=(0xD9, 0xEC, 0xFF, 0xFF))
    return outline(img)


def plugin_filter():
    img, d = plugin_plate((0x3E, 0x9C, 0x76, 0xFF), (0x7E, 0xF2, 0xC4, 0xFF))
    # 漏斗筛网
    d.rectangle([5, 5, 10, 6], fill=(0x7E, 0xF2, 0xC4, 0xFF))
    d.rectangle([6, 7, 9, 8], fill=(0x4B, 0xBD, 0x91, 0xFF))
    d.rectangle([7, 9, 8, 10], fill=(0x34, 0x8C, 0x6A, 0xFF))
    return outline(img)


def plugin_refill():
    img, d = plugin_plate((0xC9, 0x7A, 0x28, 0xFF), (0xFF, 0xD1, 0x66, 0xFF))
    # 向上补给箭头
    d.point((7, 5), fill=(0xFF, 0xE0, 0x7D, 0xFF))
    d.point((8, 5), fill=(0xFF, 0xE0, 0x7D, 0xFF))
    d.rectangle([6, 6, 9, 7], fill=(0xFF, 0xBA, 0x42, 0xFF))
    d.rectangle([7, 8, 8, 10], fill=(0xE0, 0x8E, 0x2B, 0xFF))
    return outline(img)


def plugin_stack():
    img, d = plugin_plate((0x6F, 0x42, 0xB5, 0xFF), (0xC9, 0x9C, 0xFF, 0xFF))
    # 双层叠箱
    d.rectangle([5, 8, 8, 10], fill=(0x9D, 0x6B, 0xEB, 0xFF))
    d.rectangle([7, 5, 10, 7], fill=(0xD4, 0xB0, 0xFF, 0xFF))
    return outline(img)


def plugin_void():
    img, d = plugin_plate((0x1C, 0x10, 0x2E, 0xFF), (0x9D, 0x4E, 0xDD, 0xFF))
    # 虚空黑洞环
    d.rectangle([5, 5, 10, 10], fill=(0x5A, 0x18, 0x9A, 0xFF))
    d.rectangle([6, 6, 9, 9], fill=(0x10, 0x00, 0x2B, 0xFF))
    d.point((6, 5), fill=(0xE0, 0xAA, 0xFF, 0xFF))
    d.point((9, 10), fill=(0xE0, 0xAA, 0xFF, 0xFF))
    return outline(img)


# ======================== 5 款行囊专属挂件 ========================

def charm_wind_bell():
    img = canvas()
    d = ImageDraw.Draw(img)
    # 挂绳
    d.rectangle([7, 2, 8, 3], fill=(0xD9, 0x4E, 0x4E, 0xFF))
    # 青玉风铃罩
    d.rectangle([5, 4, 10, 8], fill=(0x57, 0xD1, 0xC9, 0xFF))
    d.rectangle([5, 4, 6, 7], fill=(0x9E, 0xF5, 0xEE, 0xFF))
    d.rectangle([9, 5, 10, 8], fill=(0x2E, 0x8F, 0x89, 0xFF))
    # 风短册纸签
    d.rectangle([7, 9, 8, 13], fill=(0xF7, 0xF3, 0xE3, 0xFF))
    d.point((7, 11), fill=(0x3A, 0xB8, 0xB0, 0xFF))
    return outline(img)


def charm_miner_lantern():
    img = canvas()
    d = ImageDraw.Draw(img)
    # 提环与顶盖
    d.rectangle([7, 2, 8, 3], fill=(0xA8, 0x84, 0x44, 0xFF))
    d.rectangle([5, 4, 10, 5], fill=(0x4A, 0x4E, 0x57, 0xFF))
    # 灯芯辉光
    d.rectangle([6, 6, 9, 10], fill=(0xFF, 0xC8, 0x45, 0xFF))
    d.rectangle([7, 7, 8, 9], fill=(0xFF, 0xF6, 0xB3, 0xFF))
    # 底座
    d.rectangle([5, 11, 10, 12], fill=(0x36, 0x39, 0x40, 0xFF))
    return outline(img)


def charm_lucky_cat_bell():
    img = canvas()
    d = ImageDraw.Draw(img)
    # 红绳系带
    d.rectangle([6, 3, 9, 4], fill=(0xD6, 0x33, 0x33, 0xFF))
    # 黑猫耳金铃铛
    d.point((5, 5), fill=(0x2B, 0x26, 0x2E, 0xFF))
    d.point((10, 5), fill=(0x2B, 0x26, 0x2E, 0xFF))
    d.rectangle([5, 6, 10, 11], fill=(0xF5, 0xC2, 0x42, 0xFF))
    d.rectangle([5, 6, 7, 9], fill=(0xFF, 0xE2, 0x85, 0xFF))
    d.rectangle([6, 10, 9, 10], fill=(0x8F, 0x61, 0x14, 0xFF))
    d.point((7, 11), fill=(0x3D, 0x28, 0x0A, 0xFF))
    d.point((8, 11), fill=(0x3D, 0x28, 0x0A, 0xFF))
    return outline(img)


def charm_senior_badge():
    img = canvas()
    d = ImageDraw.Draw(img)
    # 绶带
    d.rectangle([6, 2, 9, 5], fill=(0x2C, 0x5E, 0xA8, 0xFF))
    d.rectangle([7, 2, 8, 5], fill=(0xE8, 0xEDF5 >> 8 & 255, 0xF5, 0xFF))
    # 金质盾徽
    d.rectangle([5, 6, 10, 11], fill=(0xE6, 0xB4, 0x3C, 0xFF))
    d.rectangle([6, 7, 9, 10], fill=(0xFF, 0xDF, 0x7A, 0xFF))
    d.rectangle([6, 12, 9, 12], fill=(0xBA, 0x8A, 0x22, 0xFF))
    d.point((7, 8), fill=(0x2C, 0x5E, 0xA8, 0xFF))
    d.point((8, 9), fill=(0x2C, 0x5E, 0xA8, 0xFF))
    return outline(img)


def charm_feather_clasp():
    img = canvas()
    d = ImageDraw.Draw(img)
    # 银扣环
    d.rectangle([7, 2, 9, 3], fill=(0xCF, 0xDC, 0xE6, 0xFF))
    # 洁白羽翼
    d.line([(8, 4), (5, 12)], fill=(0xD8, 0xF3, 0xFF, 0xFF), width=2)
    d.line([(9, 5), (7, 11)], fill=(0xFF, 0xFF, 0xFF, 0xFF), width=2)
    d.point((9, 8), fill=(0x89, 0xD2, 0xF5, 0xFF))
    d.point((8, 10), fill=(0x89, 0xD2, 0xF5, 0xFF))
    return outline(img)


ITEMS = {
    "coarse_backpack": coarse_backpack,
    "mageweave_backpack": mageweave_backpack,
    "astral_backpack": astral_backpack,
    "dimensional_backpack": dimensional_backpack,
    "miner_backpack": miner_backpack,
    "alchemist_backpack": alchemist_backpack,
    "forgesmith_backpack": forgesmith_backpack,
    "chef_backpack": chef_backpack,
    "runesmith_backpack": runesmith_backpack,
    "weaver_backpack": weaver_backpack,
    "plugin_magnet": plugin_magnet,
    "plugin_filter": plugin_filter,
    "plugin_refill": plugin_refill,
    "plugin_stack": plugin_stack,
    "plugin_void": plugin_void,
    "charm_wind_bell": charm_wind_bell,
    "charm_miner_lantern": charm_miner_lantern,
    "charm_lucky_cat_bell": charm_lucky_cat_bell,
    "charm_senior_badge": charm_senior_badge,
    "charm_feather_clasp": charm_feather_clasp,
}


def main():
    OUT_ITEM.mkdir(parents=True, exist_ok=True)
    OUT_MODEL.mkdir(parents=True, exist_ok=True)
    seen_hashes = {}
    for item_id, fn in ITEMS.items():
        img = fn()
        assert img.size == (16, 16), f"{item_id} size mismatch: {img.size}"
        png_path = OUT_ITEM / f"{item_id}.png"
        img.save(png_path)
        digest = hashlib.sha256(png_path.read_bytes()).hexdigest()
        assert digest not in seen_hashes, f"Duplicate sprite bytes: {item_id} == {seen_hashes[digest]}"
        seen_hashes[digest] = item_id

        model_path = OUT_MODEL / f"{item_id}.json"
        model_json = {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"isekai_life:item/{item_id}"},
        }
        model_path.write_text(json.dumps(model_json, separators=(",", ":")) + "\n", encoding="utf-8")

    print(f"Generated {len(ITEMS)} unique 16x16 item textures and item models.")


if __name__ == "__main__":
    main()
