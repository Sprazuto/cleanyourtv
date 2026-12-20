#!/usr/bin/env python3
"""Draws the wallpapers of themes/maestro from nothing but code: a soft gradient mesh in the manner of
macOS — broad fields of vibrant colour flowing into one another over a dark base, blurred until no edge
remains. Three lights: morning, evening and night. No photos, artwork or fonts are used, so the pictures
are original and anyone can redraw them.

    python3 make_wallpapers.py            # needs Pillow and NumPy; writes wallpapers/*.jpg and captions.txt
    python3 make_wallpapers.py night      # only the pictures whose file name contains "night"

The same seeds give the same pictures. They stay dark where the launcher draws (themes/README.md,
Wallpapers): the clock and the buttons sit on the top corners and the dock on the bottom third, so the
colour is brightest across the middle and melts toward black at the edges.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

W, H = 1920, 1080
OUT = Path(__file__).resolve().parent / "wallpapers"
YY, XX = np.mgrid[0:H, 0:W].astype(np.float32)

# One picture per light. `base` is the vertical gradient the colour flows over, top to bottom; `blobs`
# are the mesh colours as (x, y, radius, rgb, strength), warped together so they run into one another.
MOODS = {
    "morning": dict(
        caption="Blue and violet flowing into dawn orange", seed=131,
        base=[(0.00, (7, 9, 22)), (0.55, (16, 18, 44)), (1.00, (10, 10, 26))],
        warp=190.0,
        blobs=[
            (330, 380, 640, (36, 92, 235), 0.85),      # blue, left
            (1240, 200, 520, (122, 62, 235), 0.62),    # violet, right top
            (1500, 680, 480, (255, 132, 48), 0.75),    # orange, right of centre
            (700, 780, 440, (235, 82, 140), 0.35),     # pink glow under the blue
            (950, 480, 480, (70, 150, 245), 0.30),     # light blue bridge
        ]),
    "evening": dict(
        caption="Magenta and violet dusk, soft as silk", seed=173,
        base=[(0.00, (13, 5, 26)), (0.55, (26, 10, 52)), (1.00, (12, 6, 26))],
        warp=210.0,
        blobs=[
            (420, 300, 620, (208, 44, 150), 0.80),     # magenta, left
            (1350, 420, 600, (118, 46, 216), 0.75),    # violet, right
            (900, 720, 520, (242, 92, 130), 0.45),     # pink, centre bottom
            (1680, 160, 380, (255, 130, 90), 0.30),    # ember, far right top
            (180, 820, 420, (90, 30, 170), 0.40),      # deep purple, left bottom
        ]),
    "night": dict(
        caption="Dark blue and indigo, late and quiet", seed=211,
        base=[(0.00, (2, 3, 10)), (0.55, (5, 8, 24)), (1.00, (2, 3, 9))],
        warp=170.0,
        blobs=[
            (430, 340, 600, (18, 52, 150), 0.70),      # deep blue, left
            (1300, 300, 560, (58, 40, 160), 0.60),     # indigo, right
            (900, 700, 500, (16, 74, 130), 0.40),      # blue-teal, centre bottom
            (1650, 780, 380, (90, 50, 150), 0.28),     # faint violet, right
        ]),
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


def noise(rng, cells):
    """A smooth full-screen field in [0, 1): uniform noise on a coarse grid, upscaled bicubic."""
    small = rng.random((cells, cells + 1)).astype(np.float32)
    return np.asarray(Image.fromarray(small).resize((W, H), Image.Resampling.BICUBIC), np.float32)


# ----------------------------------------------------------------------------------------------- picture

def draw(name, m):
    rng = np.random.default_rng(m["seed"])
    img = np.repeat(gradient(m["base"], H)[:, None, :], W, axis=1)

    # domain warp: two independent smooth fields push the sample point sideways, so the blobs bend and
    # run into each other like liquid instead of sitting as circles
    warp = m["warp"]
    wx = (noise(rng, 5) - 0.5) * 2.0 * warp
    wy = (noise(rng, 5) - 0.5) * 2.0 * warp * 0.7
    xw, yw = XX + wx, YY + wy

    # the mesh: every blob is a gaussian of colour; they add in light, not paint, so overlaps bloom
    acc = np.zeros((H, W), np.float32)
    col = np.zeros((H, W, 3), np.float32)
    for x, y, r, rgb, s in m["blobs"]:
        g = s * np.exp(-(((xw - x) ** 2) + ((yw - y) ** 2)) / (r * r))
        acc += g
        col += g[..., None] * np.asarray(rgb, np.float32)
    img = img * (1 - np.clip(acc, 0, 1)[..., None]) + np.clip(col, 0, 255) * np.clip(acc, 0, 1)[..., None]

    # a second, finer warp of soft light over the mesh, so the surface has a slow ripple like fabric
    rip = noise(rng, 9)
    img = over(img, (255, 255, 255), (rip - 0.5).clip(0) * 0.05)
    img = over(img, (0, 0, 0), (0.5 - rip).clip(0) * 0.10)

    # keep the corners for the clock and the buttons, and the bottom third for the dock, dark
    img = over(img, (0, 0, 0), smoothstep(300, 0, YY) * 0.45)
    img = over(img, (0, 0, 0), smoothstep(H * 0.55, H * 0.95, YY) * 0.62)
    vign = ((XX - W / 2) / (W * 0.72)) ** 2 + ((YY - H * 0.5) / (H * 0.85)) ** 2
    img = over(img, (0, 0, 0), np.clip(vign - 0.22, 0, 0.5))

    # a whisper of grain keeps the slow gradients from banding once JPEG has its way with them
    img += (rng.random((H, W, 1)).astype(np.float32) - 0.5) * 2.2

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
