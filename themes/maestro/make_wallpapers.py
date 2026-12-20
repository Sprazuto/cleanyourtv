#!/usr/bin/env python3
"""Draws the wallpapers of themes/maestro from nothing but code: ranges of mountains in flat layers of
colour, each ridge paler than the one before it, with mist settling in the valleys between them. Three
lights: morning, evening and night. No photos, artwork or fonts are used, so the pictures are original
and anyone can redraw them.

    python3 make_wallpapers.py            # needs Pillow and NumPy; writes wallpapers/*.jpg and captions.txt
    python3 make_wallpapers.py night      # only the pictures whose file name contains "night"

The same seeds give the same pictures. They stay dark where the launcher draws (themes/README.md,
Wallpapers): the clock and the buttons sit on the top corners and the dock on the bottom third, so the
light lives on the far ridges and the horizon.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

W, H = 1920, 1080
OUT = Path(__file__).resolve().parent / "wallpapers"
YY, XX = np.mgrid[0:H, 0:W].astype(np.float32)

# One picture per light. Sky stops run from the top (0) to the bottom (1) of the screen; `near` is the
# colour of the closest ridge and `far` the colour the farthest ridge fades into.
MOODS = {
    "morning": dict(
        caption="Mist in the valleys at first light", seed=131,
        sky=[(0.00, (12, 18, 32)), (0.35, (48, 66, 92)), (0.60, (126, 146, 162)), (0.80, (188, 190, 188))],
        near=(12, 20, 28), far=(152, 168, 178), mist=(196, 200, 200), mist_amount=0.55,
        sun=dict(x=640, y=430, disc=20, glow=(250, 238, 214), size=320, strength=0.4),
        layers=7, stars=0.0),
    "evening": dict(
        caption="Dusk over the ridges, magenta to indigo", seed=173,
        sky=[(0.00, (10, 10, 34)), (0.30, (44, 28, 84)), (0.52, (146, 56, 118)), (0.68, (234, 108, 114)),
             (0.82, (252, 168, 124))],
        near=(14, 8, 30), far=(190, 80, 122), mist=(228, 118, 128), mist_amount=0.30,
        sun=dict(x=1420, y=630, disc=0, glow=(255, 148, 116), size=520, strength=0.55),
        layers=6, stars=0.10),
    "night": dict(
        caption="A clear night full of stars", seed=211,
        sky=[(0.00, (2, 3, 10)), (0.45, (6, 10, 28)), (0.75, (18, 28, 56))],
        near=(2, 3, 9), far=(26, 36, 66), mist=(36, 48, 82), mist_amount=0.24,
        milky_way=True, layers=5, stars=1.0),
}


# ----------------------------------------------------------------------------------------------- helpers

def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def gradient(stops, n):
    """n rows of colour from (fraction, (r, g, b)) stops."""
    t = np.linspace(0.0, 1.0, n)
    out = np.zeros((n, 3), np.float32)
    for c in range(3):
        out[:, c] = np.interp(t, [p for p, _ in stops], [rgb[c] for _, rgb in stops])
    return out


def over(img, rgb, alpha):
    """Paint colour rgb over img with alpha (rows x columns)."""
    a = alpha[..., None]
    return img * (1.0 - a) + np.asarray(rgb, np.float32) * a


def lerp(a, b, t):
    return tuple(float(x) + (float(y) - float(x)) * t for x, y in zip(a, b))


def ridge(rng, base, amp, peaks, sharp=False):
    """One ridge line across the screen: summed octaves of smooth 1D noise, y in pixels for every column."""
    x = np.arange(W, dtype=np.float32)
    y = np.zeros(W, np.float32)
    a, n = 1.0, peaks
    for _ in range(5):
        pts = rng.random(n + 2).astype(np.float32)
        xs = np.linspace(-W / n, W + W / n, n + 2)
        # cosine interpolation between the points keeps the slopes soft
        idx = np.clip(np.searchsorted(xs, x) - 1, 0, n)
        t = (x - xs[idx]) / (xs[idx + 1] - xs[idx])
        t = (1 - np.cos(t * np.pi)) / 2
        v = pts[idx] * (1 - t) + pts[idx + 1] * t
        if a == 1.0 and sharp:
            v = 1.0 - np.abs(2.0 * v - 1.0)          # folds the curve into ridged peaks
        y += a * v
        a *= 0.45
        n *= 2
    y = (y - y.min()) / (np.ptp(y) + 1e-6)
    return base - amp * y


def trees(rng, line, rgb_mask, density, scale):
    """Pine silhouettes standing on a ridge line, drawn on a 2x mask for clean edges."""
    img = Image.new("L", (W * 2, H * 2), 0)
    d = ImageDraw.Draw(img)
    x = 0.0
    while x < W:
        x += rng.uniform(4, 40) / density
        if rng.random() < 0.35:
            continue
        xi = int(min(W - 1, x))
        h = rng.uniform(14, 46) * scale
        w = h * rng.uniform(0.26, 0.34)
        top = line[xi] - h
        tiers = 4
        for k in range(tiers):
            ty = top + h * k / (tiers + 1)
            by = top + h * (k + 1.6) / (tiers + 1) if k < tiers - 1 else line[xi] + 3
            hw = w * (k + 1) / tiers
            d.polygon([(2 * x, 2 * ty), (2 * (x - hw), 2 * by), (2 * (x + hw), 2 * by)], fill=255)
    small = img.resize((W, H), Image.Resampling.BOX)
    return np.maximum(rgb_mask, np.asarray(small, np.float32) / 255.0)


def stars(img, rng, amount, horizon):
    if amount <= 0:
        return img
    n = int(1400 * amount)
    xs = rng.integers(0, W, n)
    ys = (rng.random(n) ** 1.6 * horizon).astype(int)
    b = rng.random(n) ** 3 * 200 * amount + 25
    for x, y, v in zip(xs, ys, b):
        img[y, x] = np.maximum(img[y, x], v)
        if v > 150:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                yy, xx = y + dy, x + dx
                if 0 <= yy < H and 0 <= xx < W:
                    img[yy, xx] = np.maximum(img[yy, xx], v * 0.45)
    return img


def glow(img, x, y, rgb, size, strength):
    d2 = ((XX - x) ** 2 + (YY - y) ** 2) / (size * size)
    return over(img, rgb, strength * np.exp(-d2 * 2.2))


def disc(img, x, y, r, rgb):
    d = np.sqrt((XX - x) ** 2 + (YY - y) ** 2)
    return over(img, rgb, np.clip(r - d + 0.5, 0, 1))


# ----------------------------------------------------------------------------------------------- picture

def draw(name, m):
    rng = np.random.default_rng(m["seed"])
    img = np.repeat(gradient(m["sky"], H)[:, None, :], W, axis=1)

    horizon = 640
    if m.get("milky_way"):
        band = np.abs((YY - 120) - (XX - 300) * 0.32) / 150.0
        n = rng.random((H // 8 + 2, W // 8 + 2)).astype(np.float32)
        n = np.asarray(Image.fromarray(n).resize((W, H), Image.Resampling.BICUBIC), np.float32)
        img = over(img, (120, 120, 170), np.clip(np.exp(-band ** 2) * (0.10 + 0.10 * n), 0, 1))
    img = stars(img, rng, m.get("stars", 0), horizon)
    if m.get("aurora"):
        x = np.arange(W, dtype=np.float32)
        curve = (330 + 80 * np.sin(x / 300.0 + 1.2) + 30 * np.sin(x / 110.0 + 0.4))[None, :]
        # rays: smooth noise along the curtain, fine in x and stretched upwards
        rays = np.zeros(W, np.float32)
        for cells, a in ((24, 0.5), (70, 0.3), (180, 0.2)):
            pts = rng.random(cells + 2).astype(np.float32)
            rays += a * np.interp(x, np.linspace(0, W, cells + 2), pts)
        rays = (0.25 + 0.75 * smoothstep(0.35, 0.75, rays))[None, :]
        lower = np.exp(-np.maximum(YY - curve, 0) / 14.0) * (YY >= curve - 0)
        upper = np.exp(-np.maximum(curve - YY, 0) / 120.0) * (YY < curve)
        body = (lower + upper) * smoothstep(curve + 40, curve - 10, YY)
        img = over(img, (70, 230, 160), np.clip(body * rays * 0.55 * m["aurora"], 0, 1))
        img = over(img, (160, 90, 200), np.clip(np.exp(-((YY - curve + 230) / 70.0) ** 2) * rays * 0.14, 0, 1))
    if "sun" in m:
        s = m["sun"]
        img = glow(img, s["x"], s["y"], s["glow"], s["size"], s["strength"])
        if s.get("disc"):
            img = disc(img, s["x"], s["y"], s["disc"], s.get("disc_rgb", (255, 244, 220)))
    if "moon" in m:
        mo = m["moon"]
        img = glow(img, mo["x"], mo["y"], (150, 170, 210), 260, 0.25)
        img = disc(img, mo["x"], mo["y"], mo["r"], (232, 236, 240))

    n = m["layers"]
    for i in range(n):
        depth = i / (n - 1)                       # 0 farthest, 1 nearest
        base = 560 + 470 * depth ** 1.15          # where the ridge's lowest point sits
        amp = 140 + 120 * depth
        line = ridge(rng, base, amp, peaks=int(rng.integers(3, 6)), sharp=i % 2 == 1 and i < n - 2)
        col = lerp(m["far"], m["near"], depth ** 0.8)
        mask = np.clip(YY - line[None, :] + 0.5, 0.0, 1.0)
        if i >= n - 2:
            mask = trees(rng, line, mask, density=1.0 + depth, scale=0.8 + 1.4 * depth)
        layer = np.empty((H, W, 3), np.float32)
        layer[:] = col
        # mist pooling in the valley below each ridge, so the next ridge stands out against it
        if i < n - 1:
            pool = m["mist_amount"] * (1 - depth * 0.6) * smoothstep(line[None, :] + 30, line[None, :] + 260, YY)
            layer = over(layer, m["mist"], np.clip(pool, 0, 1))
        img = img * (1 - mask[..., None]) + layer * mask[..., None]

    # keep the corners for the clock and the buttons, and the bottom third for the dock, dark
    top = smoothstep(260, 0, YY) * 0.35
    img = over(img, (0, 0, 0), top)
    vign = ((XX - W / 2) / (W * 0.75)) ** 2 + ((YY - H * 0.45) / (H * 0.9)) ** 2
    img = over(img, (0, 0, 0), np.clip(vign - 0.25, 0, 0.45))

    out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    path = OUT / f"{name}.jpg"
    out.save(path, "JPEG", quality=85, optimize=True, progressive=True)
    return path


def main():
    OUT.mkdir(exist_ok=True)
    only = sys.argv[1] if len(sys.argv) > 1 else ""
    for name, m in MOODS.items():
        if only in name:
            p = draw(name, m)
            print(f"{p.name}: {p.stat().st_size // 1024} KB")
    (OUT / "captions.txt").write_text("".join(f"{k}.jpg\t{v['caption']}\n" for k, v in MOODS.items()),
                                      encoding="utf-8")


if __name__ == "__main__":
    main()
