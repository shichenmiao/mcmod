import argparse
import colorsys
import os
from collections import Counter, deque
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter


def is_bg(r, g, b, mode="white"):
    if mode == "magenta":
        return r >= 185 and b >= 185 and g <= 105 and (r - g) >= 85 and (b - g) >= 85
    if mode == "gray":
        mx, mn = max(r, g, b), min(r, g, b)
        return 100 <= mx <= 165 and (mx - mn) <= 22
    mx, mn = max(r, g, b), min(r, g, b)
    return mx >= 220 and (mx - mn) <= 38


def remove_bg_floodfill(img_rgba: Image.Image, mode="white") -> Image.Image:
    w, h = img_rgba.size
    px = img_rgba.load()
    visited = [[False] * h for _ in range(w)]
    q = deque()

    def try_seed(x, y):
        if not visited[x][y]:
            r, g, b, a = px[x, y]
            if a == 0 or is_bg(r, g, b, mode):
                visited[x][y] = True
                q.append((x, y))

    for x in range(w):
        try_seed(x, 0)
        try_seed(x, h - 1)
    for y in range(h):
        try_seed(0, y)
        try_seed(w - 1, y)

    while q:
        cx, cy = q.popleft()
        px[cx, cy] = (0, 0, 0, 0)
        for nx, ny in ((cx - 1, cy), (cx + 1, cy), (cx, cy - 1), (cx, cy + 1)):
            if 0 <= nx < w and 0 <= ny < h and not visited[nx][ny]:
                r, g, b, a = px[nx, ny]
                if a == 0 or is_bg(r, g, b, mode):
                    visited[nx][ny] = True
                    q.append((nx, ny))

    # Defringe 2px halo touching transparent pixels
    for _ in range(2):
        to_clear = []
        for x in range(w):
            for y in range(h):
                r, g, b, a = px[x, y]
                if a == 0:
                    continue
                is_halo = False
                if mode == "magenta":
                    is_halo = r >= 150 and b >= 150 and g <= 125 and (r - g) >= 45 and (b - g) >= 45
                elif mode == "gray":
                    mx, mn = max(r, g, b), min(r, g, b)
                    is_halo = 95 <= mx <= 175 and (mx - mn) <= 28
                else:
                    mx, mn = max(r, g, b), min(r, g, b)
                    is_halo = mx >= 200 and (mx - mn) <= 42
                if is_halo:
                    for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
                        if 0 <= nx < w and 0 <= ny < h and px[nx, ny][3] == 0:
                            to_clear.append((x, y))
                            break
        for x, y in to_clear:
            px[x, y] = (0, 0, 0, 0)
    return img_rgba


def keep_largest_components(img_rgba: Image.Image, min_ratio=0.012) -> Image.Image:
    w, h = img_rgba.size
    px = img_rgba.load()
    visited = [[False] * h for _ in range(w)]
    comps = []
    for x in range(w):
        for y in range(h):
            if px[x, y][3] > 0 and not visited[x][y]:
                comp, q = [], deque([(x, y)])
                visited[x][y] = True
                while q:
                    cx, cy = q.popleft()
                    comp.append((cx, cy))
                    for dx in (-1, 0, 1):
                        for dy in (-1, 0, 1):
                            if dx == 0 and dy == 0:
                                continue
                            nx, ny = cx + dx, cy + dy
                            if 0 <= nx < w and 0 <= ny < h and not visited[nx][ny] and px[nx, ny][3] > 0:
                                visited[nx][ny] = True
                                q.append((nx, ny))
                comps.append(comp)
    if not comps:
        return img_rgba
    max_len = max(len(c) for c in comps)
    for comp in comps:
        if len(comp) < max_len * min_ratio:
            for cx, cy in comp:
                px[cx, cy] = (0, 0, 0, 0)
    return img_rgba


def dark_tinted_outline(r, g, b):
    h, s, v = colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)
    nr, ng, nb = colorsys.hsv_to_rgb(h, min(0.85, s * 1.15 + 0.08), max(0.11, min(0.22, v * 0.30)))
    return (int(nr * 255), int(ng * 255), int(nb * 255), 255)


def pixelize_crisp(cell: Image.Image, target_size=32, content_max=29, palette_colors=15, bg_mode="white") -> Image.Image:
    cell = keep_largest_components(remove_bg_floodfill(cell.convert("RGBA"), bg_mode))
    bbox = cell.getbbox()
    if not bbox:
        return Image.new("RGBA", (target_size, target_size), (0, 0, 0, 0))

    cropped = cell.crop(bbox)
    cw, ch = cropped.size
    rgb = ImageEnhance.Contrast(ImageEnhance.Color(cropped.convert("RGB")).enhance(1.18)).enhance(1.12)
    rgb = rgb.filter(ImageFilter.MedianFilter(size=3))
    alpha = cropped.getchannel("A")
    apx, rpx = alpha.load(), rgb.load()

    step = max(1, (cw * ch) // 40000)
    opaque = [rpx[x, y] for y in range(ch) for x in range(cw) if apx[x, y] > 128][::step]
    pal_img = Image.new("RGB", (max(1, len(opaque)), 1))
    pal_img.putdata(opaque or [(0, 0, 0)])
    pal_q = pal_img.quantize(colors=palette_colors, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    cpx = rgb.quantize(palette=pal_q, dither=Image.Dither.NONE).convert("RGB").load()

    scale = min(content_max / cw, content_max / ch)
    nw, nh = max(1, int(round(cw * scale))), max(1, int(round(ch * scale)))
    out = Image.new("RGBA", (target_size, target_size), (0, 0, 0, 0))
    ox, oy, opx = (target_size - nw) // 2, (target_size - nh) // 2, out.load()
    cell_w, cell_h = cw / nw, ch / nh

    for ty in range(nh):
        y0 = max(0, int(ty * cell_h + cell_h * 0.18))
        y1 = min(ch, max(y0 + 1, int((ty + 1) * cell_h - cell_h * 0.18)))
        for tx in range(nw):
            x0 = max(0, int(tx * cell_w + cell_w * 0.18))
            x1 = min(cw, max(x0 + 1, int((tx + 1) * cell_w - cell_w * 0.18)))
            total = (y1 - y0) * (x1 - x0)
            cols = [cpx[sx, sy] for sy in range(y0, y1) for sx in range(x0, x1) if apx[sx, sy] > 128]
            if total > 0 and len(cols) >= total * 0.45:
                opx[ox + tx, oy + ty] = (*Counter(cols).most_common(1)[0][0], 255)

    updates = []
    for y in range(target_size):
        for x in range(target_size):
            r, g, b, a = opx[x, y]
            if a == 0:
                continue
            if any(not (0 <= nx < target_size and 0 <= ny < target_size) or opx[nx, ny][3] == 0
                   for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))):
                if colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)[2] > 0.34:
                    updates.append((x, y, dark_tinted_outline(r, g, b)))
    for x, y, col in updates:
        opx[x, y] = col
    return out


def draw_mc_slot(canvas: Image.Image, x: int, y: int, size: int = 144):
    d = ImageDraw.Draw(canvas)
    d.rectangle([x, y, x + size - 1, y + size - 1], fill=(139, 139, 139, 255))
    d.line([x, y, x + size - 1, y], fill=(55, 55, 55, 255), width=4)
    d.line([x, y, x, y + size - 1], fill=(55, 55, 55, 255), width=4)
    d.line([x, y + size - 1, x + size - 1, y + size - 1], fill=(255, 255, 255, 255), width=4)
    d.line([x + size - 1, y, x + size - 1, y + size - 1], fill=(255, 255, 255, 255), width=4)


def main():
    p = argparse.ArgumentParser(description="MC 32x32 Crisp Pixel-Art Pipeline (V2 Majority-Vote)")
    p.add_argument("--sheet", required=True, help="Input sprite sheet image path")
    p.add_argument("--grid", default="3x2", help="Grid ColsxRows, e.g. 3x2, 2x2, 1x1")
    p.add_argument("--names", required=True, help="Comma-separated item names in row-major order (empty slot: _)")
    p.add_argument("--out-dir", required=True, help="Output directory for PNG textures")
    p.add_argument("--bg", choices=["white", "magenta", "gray"], default="white", help="Background color mode")
    p.add_argument("--size", type=int, default=32, help="Output square texture size (default 32)")
    p.add_argument("--content-max", type=int, default=29, help="Max inner sprite size (default 29)")
    p.add_argument("--colors", type=int, default=15, help="Quantized palette size (default 15)")
    p.add_argument("--compare-old-dir", default="", help="Optional old textures dir to build preview PNG")
    p.add_argument("--preview-out", default="", help="Optional path to save comparison preview PNG")
    args = p.parse_args()

    cols, rows = map(int, args.grid.lower().split("x"))
    names = [n.strip() for n in args.names.split(",")]
    os.makedirs(args.out_dir, exist_ok=True)

    sheet = Image.open(args.sheet).convert("RGBA")
    cw, ch = sheet.size[0] // cols, sheet.size[1] // rows
    results = []

    for idx, name in enumerate(names):
        if not name or name == "_":
            continue
        gx, gy = idx % cols, idx // cols
        cell = sheet.crop((gx * cw, gy * ch, (gx + 1) * cw, (gy + 1) * ch))
        icon = pixelize_crisp(cell, args.size, args.content_max, args.colors, args.bg)
        out_path = os.path.join(args.out_dir, f"{name}.png")
        icon.save(out_path)
        results.append((name, out_path))
        print(f"Saved {out_path} ({args.size}x{args.size})")

    if args.preview_out and results:
        slot_sz, pad, pcols = 144, 16, 2
        pair_w = slot_sz * 2 + 36 if args.compare_old_dir else slot_sz + 24
        row_h = slot_sz + 36
        prows = (len(results) + pcols - 1) // pcols
        comp = Image.new("RGBA", (pcols * pair_w + pad * 2, prows * row_h + pad * 2 + 28), (198, 198, 198, 255))
        draw = ImageDraw.Draw(comp)
        draw.text((pad, 8), f"MC {args.size}x{args.size} Crisp V2 Preview (bg={args.bg}, colors={args.colors})", fill=(30, 30, 30, 255))
        for i, (name, new_p) in enumerate(results):
            bx, by = pad + (i % pcols) * pair_w, pad + 28 + (i // pcols) * row_h
            new_img = Image.open(new_p).convert("RGBA").resize((128, 128), Image.Resampling.NEAREST)
            if args.compare_old_dir:
                draw_mc_slot(comp, bx, by, slot_sz)
                draw_mc_slot(comp, bx + slot_sz + 12, by, slot_sz)
                old_p = os.path.join(args.compare_old_dir, f"{name}.png")
                if os.path.exists(old_p):
                    old_img = Image.open(old_p).convert("RGBA").resize((128, 128), Image.Resampling.NEAREST)
                    comp.paste(old_img, (bx + 8, by + 8), old_img)
                comp.paste(new_img, (bx + slot_sz + 20, by + 8), new_img)
            else:
                draw_mc_slot(comp, bx, by, slot_sz)
                comp.paste(new_img, (bx + 8, by + 8), new_img)
            draw.text((bx + 4, by + slot_sz + 6), name, fill=(20, 20, 20, 255))
        os.makedirs(os.path.dirname(os.path.abspath(args.preview_out)), exist_ok=True)
        comp.save(args.preview_out)
        print(f"Saved preview {args.preview_out}")


if __name__ == "__main__":
    main()
