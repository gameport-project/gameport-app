#!/usr/bin/env python3
"""Makes the portrait cover (600x900) of each port of the catalog from its own pictures, so every port has the same kind of image.

The cover is the picture of the port (its banner, else its icon) laid over a blurred, darkened copy of itself, with the name at the bottom.
Needs Pillow. Run it after a change to an icon or a banner, then scripts/build_catalog_index.py."""
import json, pathlib, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageEnhance

root = pathlib.Path(__file__).resolve().parent.parent / "core/catalog/src/main/assets/catalog/ports"
W, H = 600, 900

def font(size):
    for path, index in (("/System/Library/Fonts/HelveticaNeue.ttc", 1), ("/System/Library/Fonts/Helvetica.ttc", 1)):
        try:
            return ImageFont.truetype(path, size, index=index)
        except OSError:
            continue
    return ImageFont.load_default()

def cover_fill(img):
    scale = max(W / img.width, H / img.height)
    img = img.resize((int(img.width * scale) + 1, int(img.height * scale) + 1), Image.LANCZOS)
    left, top = (img.width - W) // 2, (img.height - H) // 2
    return img.crop((left, top, left + W, top + H))

def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, img.width, img.height), radius, fill=255)
    out = img.convert("RGBA"); out.putalpha(mask)
    return out

def wrap(draw, text, fnt, width):
    lines, line = [], ""
    for word in text.split():
        trial = (line + " " + word).strip()
        if draw.textlength(trial, font=fnt) <= width: line = trial
        else: lines.append(line); line = word
    return lines + [line]

for manifest in sorted(root.glob("*/port.json")):
    port = json.loads(manifest.read_text())
    folder = manifest.parent
    art = next((p for p in (folder / "icon.png", folder / "icon.jpg", folder / "hero.jpg") if p.is_file()), None)
    if art is None:
        print("no picture for", folder.name, file=sys.stderr); continue
    src = Image.open(art).convert("RGB")
    wide = src.width / src.height >= 1.5
    if wide:
        # A banner has nothing to blur into a cover: its average colour fades to dark instead.
        r, g, b = src.resize((1, 1), Image.LANCZOS).getpixel((0, 0))
        back = Image.new("RGB", (W, H))
        bd = ImageDraw.Draw(back)
        for row in range(H):
            t = row / H
            k = 0.62 * (1 - t) ** 1.2
            bd.line((0, row, W, row), fill=(int(r * k), int(g * k), int(b * k)))
    else:
        back = ImageEnhance.Brightness(cover_fill(src).filter(ImageFilter.GaussianBlur(28))).enhance(0.42)
    canvas = back.convert("RGBA")
    if wide:
        # A banner crosses the whole cover, as the header of a game does.
        fg = src.resize((W, int(src.height * W / src.width)), Image.LANCZOS).convert("RGBA")
        canvas.alpha_composite(fg, (0, 250))
    else:
        # A square picture, as wide as the cover allows, with soft corners.
        target_w = 520
        fg = rounded(src.resize((target_w, int(src.height * target_w / src.width)), Image.LANCZOS), 28)
        canvas.alpha_composite(fg, ((W - target_w) // 2, 130 + max(0, (520 - fg.height) // 2)))
    # The name, at the bottom, over a fade to dark.
    fade = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(fade)
    for i in range(300):
        d.rectangle((0, H - 300 + i, W, H - 299 + i), fill=(0, 0, 0, int(190 * (i / 300) ** 1.4)))
    canvas.alpha_composite(fade)
    draw = ImageDraw.Draw(canvas)
    fnt = font(54)
    lines = wrap(draw, port["name"], fnt, W - 80)
    ty = H - 70 - 62 * len(lines)
    for line in lines:
        draw.text((41, ty + 2), line, font=fnt, fill=(0, 0, 0, 160))
        draw.text((40, ty), line, font=fnt, fill=(255, 255, 255, 255))
        ty += 62
    out = folder / "cover.jpg"
    canvas.convert("RGB").save(out, "JPEG", quality=84)
    print(out.relative_to(root), out.stat().st_size // 1000, "Ko", file=sys.stderr)
