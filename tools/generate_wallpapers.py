#!/usr/bin/env python3
"""Renders the 10 GlassOS iOS-style wallpapers (1080x2400 lossless PNG) into res/drawable-nodpi.

Each wallpaper is a multi-layer procedural render: deep base gradient, soft light bloom, layered
silk ribbon waves with specular folds, fine thread modulation, film grain and vignette.
"""
import os, sys, math
import numpy as np
from PIL import Image, ImageFilter

W, H = 1080, 2400
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "drawable-nodpi")

def hexc(h):
    h = h.lstrip('#')
    return np.array([int(h[i:i+2], 16) / 255.0 for i in (0, 2, 4)], dtype=np.float32)

# name, base stops [(pos, hex)], ribbons [(color, width, amp, freq, offset, slope, alpha)], glows [(cx,cy,r,hex,strength)]
WALLPAPERS = [
    dict(name="titanium_black",
         stops=[(0.0, "#04050A"), (0.30, "#0C0F15"), (0.58, "#1B2029"), (0.80, "#10141B"), (1.0, "#06070B")],
         ribbons=[("#93A7BE", 0.050, 0.11, 0.9, 0.72, -0.18, 0.55), ("#44536A", 0.035, 0.08, 1.4, 0.60, 0.10, 0.45), ("#C8D6E6", 0.018, 0.05, 1.9, 0.52, -0.06, 0.35)],
         glows=[(0.25, 0.18, 0.55, "#6E82A0", 0.30), (0.85, 0.42, 0.45, "#3B4A62", 0.28), (0.45, 0.92, 0.55, "#141A24", 0.35)]),
    dict(name="deep_ocean_blue",
         stops=[(0.0, "#020917"), (0.30, "#07203F"), (0.58, "#0C3A63"), (0.82, "#071F3C"), (1.0, "#020B18")],
         ribbons=[("#39A7E0", 0.055, 0.13, 0.75, 0.70, -0.22, 0.55), ("#0F5E96", 0.040, 0.09, 1.3, 0.58, 0.14, 0.50), ("#8FD8F5", 0.020, 0.06, 1.7, 0.50, -0.08, 0.40)],
         glows=[(0.20, 0.22, 0.60, "#1E6FB8", 0.34), (0.88, 0.40, 0.48, "#25B4D8", 0.26), (0.45, 0.95, 0.60, "#041226", 0.35)]),
    dict(name="aurora_midnight",
         stops=[(0.0, "#04051A"), (0.28, "#101143"), (0.55, "#2A1D63"), (0.78, "#12284C"), (1.0, "#080B20")],
         ribbons=[("#37E0C8", 0.050, 0.15, 0.65, 0.68, -0.26, 0.55), ("#8C6BFF", 0.045, 0.12, 0.95, 0.56, 0.12, 0.48), ("#5AC8FF", 0.022, 0.07, 1.6, 0.47, -0.10, 0.38)],
         glows=[(0.18, 0.16, 0.60, "#5B4BD6", 0.36), (0.86, 0.30, 0.50, "#1FB8B0", 0.30), (0.50, 0.94, 0.60, "#0A1440", 0.36)]),
    dict(name="sunset_coral",
         stops=[(0.0, "#160A1A"), (0.26, "#3F1736"), (0.52, "#8E3C42"), (0.74, "#D4714B"), (0.90, "#F2B071"), (1.0, "#5B2438")],
         ribbons=[("#FF9276", 0.055, 0.12, 0.70, 0.66, -0.20, 0.50), ("#FFD7A6", 0.028, 0.07, 1.3, 0.56, 0.10, 0.42), ("#7A2B56", 0.040, 0.09, 1.1, 0.80, -0.12, 0.45)],
         glows=[(0.22, 0.20, 0.58, "#E0604F", 0.34), (0.82, 0.46, 0.52, "#FFC078", 0.30), (0.4, 0.95, 0.55, "#3A1026", 0.40)]),
    dict(name="glacier_silver",
         stops=[(0.0, "#0A121B"), (0.28, "#22394A"), (0.55, "#587285"), (0.78, "#A9C0D0"), (1.0, "#DCE8F1")],
         ribbons=[("#F1F7FC", 0.050, 0.10, 0.8, 0.70, -0.16, 0.55), ("#8FB6D2", 0.040, 0.08, 1.4, 0.60, 0.10, 0.45), ("#4B6C84", 0.030, 0.06, 1.8, 0.80, -0.06, 0.40)],
         glows=[(0.22, 0.22, 0.58, "#B9D6E8", 0.32), (0.85, 0.36, 0.50, "#F0F7FC", 0.28), (0.45, 0.96, 0.60, "#3E596C", 0.35)]),
    dict(name="lavender_fog",
         stops=[(0.0, "#0E0C1A"), (0.28, "#262040"), (0.55, "#544980"), (0.80, "#A392CE"), (1.0, "#DDD2F2")],
         ribbons=[("#E2D6FA", 0.055, 0.11, 0.72, 0.66, -0.18, 0.55), ("#9C82D8", 0.042, 0.09, 1.2, 0.57, 0.12, 0.45), ("#5B4A90", 0.035, 0.06, 1.6, 0.81, -0.08, 0.42)],
         glows=[(0.20, 0.20, 0.60, "#7A63C9", 0.34), (0.86, 0.34, 0.50, "#D2BDF5", 0.28), (0.48, 0.95, 0.58, "#33295E", 0.35)]),
    dict(name="emerald_glass",
         stops=[(0.0, "#02110E"), (0.30, "#092822"), (0.56, "#114A3D"), (0.80, "#0D3A33"), (1.0, "#031A17")],
         ribbons=[("#4CE6B8", 0.050, 0.13, 0.75, 0.68, -0.22, 0.52), ("#0E7C69", 0.042, 0.09, 1.25, 0.57, 0.12, 0.48), ("#B8FFE6", 0.020, 0.06, 1.8, 0.49, -0.08, 0.38)],
         glows=[(0.22, 0.18, 0.58, "#1FA883", 0.34), (0.86, 0.42, 0.50, "#38D9B0", 0.26), (0.45, 0.95, 0.60, "#04221C", 0.38)]),
    dict(name="rose_amber",
         stops=[(0.0, "#170B10"), (0.28, "#3A1828"), (0.54, "#7A3542"), (0.76, "#C77A55"), (0.92, "#F0B27E"), (1.0, "#4A1E2E")],
         ribbons=[("#FFA3B5", 0.052, 0.12, 0.72, 0.68, -0.20, 0.50), ("#FFD09A", 0.030, 0.07, 1.3, 0.58, 0.10, 0.44), ("#6E2743", 0.040, 0.08, 1.1, 0.82, -0.12, 0.45)],
         glows=[(0.22, 0.20, 0.58, "#C75B72", 0.34), (0.82, 0.44, 0.52, "#F2A66E", 0.28), (0.42, 0.95, 0.55, "#34121F", 0.40)]),
    dict(name="midnight_slate",
         stops=[(0.0, "#06080C"), (0.30, "#131923"), (0.58, "#242E3D"), (0.82, "#141B26"), (1.0, "#080B11")],
         ribbons=[("#8AA3C2", 0.050, 0.12, 0.8, 0.70, -0.20, 0.52), ("#3E536C", 0.040, 0.09, 1.3, 0.59, 0.12, 0.46), ("#C7D8EC", 0.018, 0.05, 1.8, 0.51, -0.06, 0.36)],
         glows=[(0.24, 0.18, 0.58, "#50698A", 0.32), (0.86, 0.40, 0.50, "#33465C", 0.28), (0.46, 0.95, 0.58, "#0D131C", 0.36)]),
    dict(name="cosmic_violet",
         stops=[(0.0, "#06031A"), (0.28, "#180F4C"), (0.54, "#3A1D78"), (0.78, "#1E2B6E"), (1.0, "#0A0726")],
         ribbons=[("#8B6BFF", 0.052, 0.14, 0.70, 0.69, -0.24, 0.54), ("#3FA9FF", 0.040, 0.10, 1.1, 0.58, 0.12, 0.46), ("#D0B8FF", 0.020, 0.06, 1.7, 0.49, -0.08, 0.38)],
         glows=[(0.20, 0.18, 0.60, "#6238D6", 0.36), (0.86, 0.34, 0.50, "#2F7AE0", 0.30), (0.46, 0.95, 0.60, "#120A44", 0.36)]),
]

def render(spec):
    y = np.linspace(0, 1, H, dtype=np.float32)[:, None]
    x = np.linspace(0, 1, W, dtype=np.float32)[None, :]
    # 1) base vertical gradient
    stops = spec["stops"]
    pos = np.array([s[0] for s in stops], dtype=np.float32)
    cols = np.stack([hexc(s[1]) for s in stops])
    base = np.empty((H, W, 3), dtype=np.float32)
    for c in range(3):
        base[:, :, c] = np.interp(y[:, 0], pos, cols[:, c])[:, None]
    # diagonal light variance (richer depth left→right)
    diag = (0.92 + 0.16 * x)
    base *= diag[:, :, None] if diag.ndim == 2 else diag

    # 2) soft radial blooms (quarter resolution for speed, then bilinear via numpy interp → use PIL)
    hs, ws = H // 4, W // 4
    ys = np.linspace(0, 1, hs, dtype=np.float32)[:, None]
    xs = np.linspace(0, 1, ws, dtype=np.float32)[None, :]
    halo = np.zeros((hs, ws, 3), dtype=np.float32)
    for (cx, cy, r, hx, strength) in spec["glows"]:
        col = hexc(hx)
        d2 = ((xs - cx) * (W / H)) ** 2 + (ys - cy) ** 2
        g = np.exp(-d2 / (r * r)).astype(np.float32)
        halo += g[:, :, None] * col[None, None, :] * strength
    halo_img = Image.fromarray(np.clip(halo * 255, 0, 255).astype(np.uint8)).resize((W, H), Image.BICUBIC)
    base += np.asarray(halo_img, dtype=np.float32) / 255.0

    # 3) silk ribbons
    for (hx, width, amp, freq, offset, slope, alpha) in spec["ribbons"]:
        col = hexc(hx)
        ph = (hash(hx) % 1000) / 1000.0 * 6.283
        yc = offset + slope * (x - 0.5) + amp * np.sin(freq * 6.283 * x + ph) + amp * 0.35 * np.sin(freq * 2.3 * 6.283 * x + ph * 1.7)
        d = y - yc
        band = np.exp(-(d / width) ** 2).astype(np.float32)
        # fine silk threads along the ribbon
        threads = (0.86 + 0.14 * np.sin(x * 140.0 + d * 55.0 + ph * 3.0)).astype(np.float32)
        # darker fold below, bright specular line just above centre
        speck = np.exp(-((d + width * 0.32) / (width * 0.26)) ** 2).astype(np.float32)
        shadow = np.exp(-((d - width * 1.15) / (width * 0.55)) ** 2).astype(np.float32)
        base *= (1.0 - 0.22 * shadow * alpha)[:, :, None]
        base += (band * threads * alpha)[:, :, None] * col[None, None, :] * 0.55
        spec_white = np.array([1.0, 1.0, 1.0], dtype=np.float32)
        base += (speck * alpha * 0.30)[:, :, None] * spec_white[None, None, :]

    # 4) subtle bottom depth + vignette
    vig = 1.0 - 0.42 * np.clip(((x - 0.5) ** 2) * 1.5 + ((y - 0.45) ** 2) * 0.85, 0, 1)
    base *= vig[:, :, None] if vig.ndim == 2 else vig
    bottom = (0.82 + 0.18 * (1.0 - y) ** 0.6)
    base *= bottom[:, :, None]

    # 5) soft blur to remove banding, then film grain + dither
    img8 = Image.fromarray(np.clip(base * 255.0, 0, 255).astype(np.uint8))
    img8 = img8.filter(ImageFilter.GaussianBlur(1.1))
    arr = np.asarray(img8, dtype=np.float32)
    rng = np.random.default_rng(abs(hash(spec["name"])) % (2 ** 31))
    grain = rng.normal(0.0, 2.6, (H, W, 1)).astype(np.float32)
    arr = np.clip(arr + grain, 0, 255).astype(np.uint8)
    return Image.fromarray(arr)

def main():
    os.makedirs(OUT, exist_ok=True)
    only = sys.argv[1:] if len(sys.argv) > 1 else None
    total = 0
    for i, spec in enumerate(WALLPAPERS):
        name = "wallpaper_" + spec["name"] + ".png"
        if only and spec["name"] not in only:
            continue
        img = render(spec)
        path = os.path.join(OUT, name)
        img.save(path, format="PNG", optimize=False, compress_level=6)
        sz = os.path.getsize(path)
        total += sz
        print(f"[{i+1:2d}/10] {name}  {sz/1e6:.2f} MB")
    print(f"total: {total/1e6:.2f} MB")

if __name__ == "__main__":
    main()
