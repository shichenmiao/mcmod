"""把 Blender 渲染出来的帧拼成对比图 / GIF。

输入：preview/meta.json（render_efanim.py 产出）+ preview/<动画>/fNN.png
输出：
    preview/sheet_<动画>.png   8×2 帧序列
    preview/compare.png        五个动画的关键帧横向对比（一行一个）
    preview/<动画>.gif         循环动图（80ms/帧）
"""

import json
import os

from PIL import Image, ImageDraw, ImageFont

PREVIEW = r"D:\我的世界\做mod\TachiAddon\preview"

LABELS = {
    "battojutsu": ("EF vanilla BATTOJUTSU (in place, 1.5s)", "0.26 blocks"),
    "katana_sheath_auto": ("cdmoveset katana_sheath_auto = CURRENT addon anim (0.58s)", "0.60 blocks"),
    "katana_sheath_dash": ("cdmoveset KATANA_SHEATHING_DASH (0.58s)", "4.00 blocks"),
    "battojutsu_dash": ("EF vanilla BATTOJUTSU_DASH (1.5s, has afterimage)", "7.82 blocks"),
    "fatal_draw_dash": ("cdmoveset FATAL_DRAW_DASH (1.4s)", "8.00 blocks"),
}
ORDER = ["battojutsu", "katana_sheath_auto", "katana_sheath_dash", "battojutsu_dash", "fatal_draw_dash"]


def font(size):
    try:
        return ImageFont.truetype("seguisb.ttf", size)
    except Exception:
        try:
            return ImageFont.truetype("arial.ttf", size)
        except Exception:
            return ImageFont.load_default(size)


def make_sheet(meta, name, out_path, cols=8):
    frames = meta[name]["frames"]
    rows = (len(frames) + cols - 1) // cols
    thumb_w, thumb_h = 320, 180
    pad, head = 6, 52
    W = cols * (thumb_w + pad) + pad
    H = head + rows * (thumb_h + pad + 20) + pad
    img = Image.new("RGB", (W, H), (14, 15, 18))
    d = ImageDraw.Draw(img)
    title, travel = LABELS.get(name, (name, ""))
    d.text((pad + 4, 8), f"{title}   travel={travel}", font=font(22), fill=(240, 240, 245))
    d.text((pad + 4, 32), f"{len(frames)} frames  ·  +Y = forward  ·  bars = 1 block",
           font=font(14), fill=(150, 155, 165))
    for i, fr in enumerate(frames):
        r, c = divmod(i, cols)
        x = pad + c * (thumb_w + pad)
        y = head + r * (thumb_h + pad + 20)
        im = Image.open(fr["png"]).convert("RGB").resize((thumb_w, thumb_h), Image.LANCZOS)
        img.paste(im, (x, y))
        d.text((x + 2, y + thumb_h + 2),
               f"t={fr['t']:.2f}s  y={fr['root_y']:.2f}", font=font(13), fill=(170, 175, 185))
    img.save(out_path)
    return out_path


def make_gif(meta, name, out_path, ms=80):
    frames = meta[name]["frames"]
    ims = [Image.open(f["png"]).convert("RGB").resize((640, 360), Image.LANCZOS) for f in frames]
    ims[0].save(out_path, save_all=True, append_images=ims[1:], duration=ms, loop=0, optimize=True)
    return out_path


def make_compare(meta, out_path):
    """每个动画取 25/50/75/95% 四个时间点并排，看「过程」有没有中间帧。"""
    picks = [0.25, 0.5, 0.75, 0.95]
    tw, th = 400, 225
    pad, head = 8, 190  # 左侧 190px 专门放标签，避免被裁
    rows = len(ORDER)
    W = head + 4 * (tw + pad) + pad
    H = pad + rows * (th + pad)
    img = Image.new("RGB", (W, H), (14, 15, 18))
    d = ImageDraw.Draw(img)
    short = {
        "battojutsu": ("EF vanilla", "BATTOJUTSU", "in place"),
        "katana_sheath_auto": ("cdmoveset", "katana_sheath_auto", "= CURRENT"),
        "katana_sheath_dash": ("cdmoveset", "KATANA_SHEATH_DASH", "sheathing dash"),
        "battojutsu_dash": ("EF vanilla", "BATTOJUTSU_DASH", "afterimage"),
        "fatal_draw_dash": ("cdmoveset", "FATAL_DRAW_DASH", ""),
    }
    for r, name in enumerate(ORDER):
        frames = meta[name]["frames"]
        y = pad + r * (th + pad)
        line1, line2, note = short.get(name, (name, "", ""))
        travel = LABELS.get(name, ("", ""))[1]
        dur = meta[name]["duration"]
        d.text((8, y + th // 2 - 46), line1, font=font(15), fill=(150, 155, 165))
        d.text((8, y + th // 2 - 26), line2, font=font(19), fill=(235, 235, 242))
        d.text((8, y + th // 2 + 4), f"{dur:.2f}s → {travel}", font=font(17), fill=(150, 205, 150))
        if note:
            d.text((8, y + th // 2 + 28), note, font=font(14), fill=(200, 170, 120))
        for c, frac in enumerate(picks):
            idx = min(len(frames) - 1, int(frac * (len(frames) - 1)))
            fr = frames[idx]
            im = Image.open(fr["png"]).convert("RGB").resize((tw, th), Image.LANCZOS)
            x = head + c * (tw + pad)
            img.paste(im, (x, y))
            d.text((x + 4, y + 4), f"{int(frac * 100)}%  t={fr['t']:.2f}s  y={fr['root_y']:.2f}",
                   font=font(14), fill=(255, 230, 140))
    img.save(out_path)
    return out_path


def main():
    with open(os.path.join(PREVIEW, "meta.json"), encoding="utf-8") as f:
        meta = json.load(f)
    done = []
    for name in ORDER:
        if name not in meta:
            continue
        done.append(make_sheet(meta, name, os.path.join(PREVIEW, f"sheet_{name}.png")))
        done.append(make_gif(meta, name, os.path.join(PREVIEW, f"{name}.gif")))
    done.append(make_compare(meta, os.path.join(PREVIEW, "compare.png")))
    print("WROTE\n" + "\n".join(done))


if __name__ == "__main__":
    main()
