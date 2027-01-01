#!/usr/bin/env python3
"""Generates legacy launcher PNGs (API 24-25 + fallbacks) for GlassOS 런처.

Mirrors the adaptive vector icon: deep navy → violet → teal aurora gradient, a frosted glass
slab with gloss, 2×2 glass app tiles and a clock sparkle. Supersampled 4x for smooth edges.
"""
import os
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def gradient(size, stops):
    """Radial-ish multi-stop aurora gradient."""
    img = Image.new("RGB", (size, size))
    px = img.load()
    for y in range(size):
        for x in range(size):
            t = (x * 0.55 + y * 0.75) / (size * 1.3)
            if t <= stops[0][0]:
                px[x, y] = stops[0][1]
            else:
                col = stops[-1][1]
                for i in range(len(stops) - 1):
                    t0, c0 = stops[i]
                    t1, c1 = stops[i + 1]
                    if t0 <= t <= t1:
                        col = lerp(c0, c1, (t - t0) / (t1 - t0) if t1 > t0 else 0)
                        break
                px[x, y] = col
    return img


def draw_icon(size, rounded=True, circle=False):
    big = size * SS
    bg = gradient(big, [(0.0, (11, 16, 48)), (0.45, (46, 38, 128)), (0.78, (74, 58, 200)), (1.0, (30, 164, 186))]).convert("RGBA")

    # aurora glow blobs
    glow = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([big * 0.42, -big * 0.30, big * 1.30, big * 0.58], fill=(92, 225, 245, 90))
    gd.ellipse([-big * 0.45, big * 0.55, big * 0.55, big * 1.45], fill=(140, 108, 255, 110))
    glow = glow.filter(ImageFilter.GaussianBlur(big * 0.07))
    bg.alpha_composite(glow)

    layer = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    s = big / 108.0

    def R(x0, y0, x1, y1, r, fill=None, outline=None, width=0):
        d.rounded_rectangle([x0 * s, y0 * s, x1 * s, y1 * s], radius=r * s, fill=fill, outline=outline, width=max(1, int(width * s)))

    # frosted glass slab
    R(20, 22, 88, 86, 14, fill=(255, 255, 255, 54), outline=(255, 255, 255, 140), width=1.6)
    # gloss sweep (top half)
    gloss = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(gloss)
    gdraw.ellipse([big * 0.08, -big * 0.35, big * 0.95, big * 0.47], fill=(255, 255, 255, 60))
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle([20 * s, 22 * s, 88 * s, 86 * s], radius=14 * s, fill=255)
    layer.paste(gloss, (0, 0), mask)
    # 2x2 app tiles
    R(25, 35, 54, 64, 8, fill=(234, 246, 255, 244))
    R(54, 35, 83, 64, 8, fill=(183, 166, 255, 250))
    R(25, 64, 54, 80, 7, fill=(100, 210, 255, 245))
    R(54, 64, 83, 80, 7, fill=(99, 230, 190, 245))
    # small white clock dot
    cx, cy, rr = 54 * s, 59 * s, 3.6 * s
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(255, 255, 255, 255))
    bg.alpha_composite(layer)

    out_mask = Image.new("L", (big, big), 0)
    md = ImageDraw.Draw(out_mask)
    if circle:
        md.ellipse([0, 0, big - 1, big - 1], fill=255)
    elif rounded:
        md.rounded_rectangle([0, 0, big - 1, big - 1], radius=int(big * 0.225), fill=255)
    else:
        md.rectangle([0, 0, big, big], fill=255)
    out = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    out.paste(bg, (0, 0), out_mask)
    return out.resize((size, size), Image.LANCZOS)


def main():
    for dpi, size in SIZES.items():
        folder = os.path.join(RES, "mipmap-" + dpi)
        os.makedirs(folder, exist_ok=True)
        draw_icon(size, rounded=True).save(os.path.join(folder, "ic_launcher.png"))
        draw_icon(size, circle=True).save(os.path.join(folder, "ic_launcher_round.png"))
        print("wrote mipmap-%s (%dpx)" % (dpi, size))


if __name__ == "__main__":
    main()
