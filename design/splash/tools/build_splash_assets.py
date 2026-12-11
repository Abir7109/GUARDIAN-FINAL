#!/usr/bin/env python3
"""
Guardian AI — splash asset builder.

Regenerates every derived asset in design/splash/ from the single 512x512
mascot master at `design/splash/source/mascot-master-512.png` (an unmodified
copy of `favicon_io (1)/android-chrome-512x512.png` from `main`).
Deterministic: same master in, same assets out (modulo WebP encoder version).

Usage (from the repo root):

    python3 -m venv .venv-img
    .venv-img/bin/pip install pillow numpy scipy
    .venv-img/bin/python design/splash/tools/build_splash_assets.py

Why this file exists
--------------------
Two of the assets in this folder required real image surgery and are easy to
get wrong if done by hand:

  1. `guardian_splash_mark_plain` — the badge with the sparkle *removed*. The
     plate's gradient is smooth and low-frequency, so removal is done with a
     harmonic (Laplace) infill over a mask restricted to the sparkle's bbox
     intersected with the plate. That reconstructs the gradient exactly: no
     smudge, no colour drift, no blur seam.

  2. `guardian_sparkle_layer` — the sparkle *alone*, on its own 512x512 canvas
     so it shares a coordinate space with the mark. Its alpha is recovered by
     colour-unmixing against the repaired plate:

         C_sparkle = (C_original - (1 - a) * C_plate) / a

     and its colour is then normalised to the canonical butter-cream ramp
     (white-hot core -> warm body -> deeper edge), because the unmixed colour
     alone carries a green fringe from the plate.

The remaining assets are resamples and WebP encodes.

NOTE: you only need to run this if the master artwork changes. The assets are
already committed.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage

# ── Geometry constants measured from the master (do not eyeball) ────────────
PLATE_BBOX = (44, 40, 467, 467)      # the rounded-square plate
SPARK_BBOX = (106, 81, 174, 150)     # the sparkle, inside the 512 canvas
MASTER = 512

SPARK_ROI = (30, 160, 32, 220)       # y0, y1, x0, x1 — search window


# ══════════════════════════════════════════════════════════════════════════
# 1. Sparkle removal + extraction
# ══════════════════════════════════════════════════════════════════════════
def split_sparkle(master: Image.Image) -> tuple[Image.Image, Image.Image]:
    """Return (mark_without_sparkle, sparkle_layer). Both are 512x512 RGBA."""
    rgba = np.asarray(master.convert("RGBA")).astype(np.float32)
    rgb, alpha = rgba[..., :3], rgba[..., 3]

    plate = ndimage.binary_fill_holes(alpha > 230)
    plate = ndimage.binary_erosion(plate, iterations=3)
    plate = ndimage.binary_fill_holes(plate)

    y0, y1, x0, x1 = SPARK_ROI
    hsv = np.asarray(
        Image.fromarray(rgb.astype(np.uint8), "RGB").convert("HSV")
    ).astype(np.float32)
    sat, val = hsv[..., 1] / 255.0, hsv[..., 2] / 255.0

    # Find the sparkle: bright, desaturated, upper-left.
    sp = (sat < 0.50) & (val > 0.74)
    sp[165:, :] = False
    sp[:, 225:] = False
    sp = ndimage.binary_fill_holes(ndimage.binary_closing(sp, iterations=3))
    lab, n = ndimage.label(sp)
    if n == 0:
        raise RuntimeError("sparkle not found — has the master artwork changed?")
    sizes = ndimage.sum(sp, lab, range(1, n + 1))
    sp = lab == 1 + int(np.argmax(sizes))

    holes = ndimage.binary_dilation(sp, iterations=5) & plate

    # ── harmonic (Laplace) infill of the hole ──────────────────────────────
    work = rgb.copy()
    seed = rgb[plate & ~holes].mean(axis=0)
    for c in range(3):
        work[..., c][holes] = seed[c]

    kernel = np.array([[0, 1, 0], [1, 0, 1], [0, 1, 0]], np.float32)
    for _ in range(2600):
        for c in range(3):
            nb = ndimage.convolve(work[..., c], kernel, mode="nearest") / 4.0
            work[..., c] = np.where(holes, nb, work[..., c])
    work = np.clip(work, 0, 255)

    # feather the hole boundary so no ring survives
    edge = ndimage.binary_dilation(holes, iterations=2)
    blurred = ndimage.gaussian_filter(work, (1.4, 1.4, 0))
    work[edge] = blurred[edge]

    mark_plain = Image.fromarray(
        np.dstack([work, alpha]).astype(np.uint8), "RGBA"
    )

    # ── colour-unmix the sparkle ───────────────────────────────────────────
    orig = np.asarray(master.convert("RGB")).astype(np.float32)
    base = np.asarray(mark_plain.convert("RGB")).astype(np.float32)

    o = orig[y0:y1, x0:x1]
    b = base[y0:y1, x0:x1]
    d = np.clip(o - b, 0, None)
    mx = d.max(axis=-1)
    a = np.clip(mx / (mx.max() + 1e-6), 0, 1)
    a = np.clip((a - 0.10) / 0.72, 0, 1) ** 0.72
    a *= plate[y0:y1, x0:x1]
    a[a < 0.02] = 0

    lab2, n2 = ndimage.label(a > 0.10)
    if n2:
        sz = ndimage.sum(a > 0.10, lab2, range(1, n2 + 1))
        a *= np.isin(lab2, 1 + np.where(sz > 150)[0])
    a = ndimage.gaussian_filter(a, 0.42)

    # Canonical butter-cream ramp, radially from the star's centre.
    cy = (SPARK_BBOX[1] + SPARK_BBOX[3]) / 2.0 - y0
    cx = (SPARK_BBOX[0] + SPARK_BBOX[2]) / 2.0 - x0
    yy, xx = np.mgrid[0: a.shape[0], 0: a.shape[1]]
    rn = np.clip(np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / 46.0, 0, 1)

    core = np.array([255, 254, 240], np.float32)
    body = np.array([255, 244, 183], np.float32)
    rim = np.array([247, 226, 138], np.float32)

    t1 = np.clip(rn / 0.50, 0, 1)[..., None]
    col = core * (1 - t1) + body * t1
    t2 = np.clip((rn - 0.62) / 0.38, 0, 1)[..., None]
    col = col * (1 - t2) + rim * t2

    spark = np.zeros((MASTER, MASTER, 4), np.float32)
    spark[y0:y1, x0:x1, :3] = np.clip(col, 0, 255)
    spark[y0:y1, x0:x1, 3] = a * 255

    return mark_plain, Image.fromarray(spark.astype(np.uint8), "RGBA")


# ══════════════════════════════════════════════════════════════════════════
# 2. Full-bleed plate gradient (for icon backgrounds)
# ══════════════════════════════════════════════════════════════════════════
def plate_fullbleed(master: Image.Image) -> Image.Image:
    """Extend the plate's gradient outward to a full square, Laplacian-seamless.

    The plate's rounded corners leave transparent triangles. Filling them with
    "nearest edge colour + blur" leaves a visible ridge where the plate's edge
    is — the launcher icon then reads as a sticker on a green square.

    Instead we *solve* for the outside: the plate's rim pixels are Dirichlet
    boundary values and the outside is the harmonic (Laplace) extension, with
    Neumann (edge-replicate) conditions at the canvas border. The extension is
    therefore C0-continuous with the plate edge by construction — there is no
    seam to hide. A light vignette is added afterwards for depth.
    """
    rgba = np.asarray(master.convert("RGBA")).astype(np.float32)
    rgb, alpha = rgba[..., :3], rgba[..., 3] / 255.0

    plate = ndimage.binary_fill_holes(alpha > 0.90)
    rim = plate & ~ndimage.binary_erosion(plate, iterations=1)
    outside = ~plate

    work = rgb.copy()
    seed = rgb[rim].mean(axis=0)
    for c in range(3):
        work[..., c][outside] = seed[c]

    for _ in range(3000):
        for c in range(3):
            p = np.pad(work[..., c], 1, mode="edge")
            nb = (p[:-2, 1:-1] + p[2:, 1:-1] + p[1:-1, :-2] + p[1:-1, 2:]) / 4.0
            work[..., c] = np.where(outside, nb, work[..., c])
    work = np.clip(work, 0, 255)

    yy, xx = np.mgrid[0:MASTER, 0:MASTER]
    r = np.sqrt(((xx - MASTER / 2) / MASTER) ** 2 + ((yy - MASTER / 2) / MASTER) ** 2)
    vig = np.clip(r * 1.35, 0, 1)[..., None] * 0.10
    work = np.clip(work * (1 - vig) + np.array([34, 70, 28], np.float32) * vig, 0, 255)

    return Image.fromarray(work.astype(np.uint8), "RGB")


# ══════════════════════════════════════════════════════════════════════════
# 3. Composite backdrops
# ══════════════════════════════════════════════════════════════════════════
def backdrop(w: int, h: int, night: bool) -> Image.Image:
    base = np.array([11, 14, 12] if night else [247, 243, 233], np.float32)
    wash = np.array([26, 42, 28] if night else [233, 240, 219], np.float32)
    amt = 0.55 if night else 0.60

    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    cy = h * 0.34
    rr = np.sqrt(((xx - w / 2) / (w * 0.62)) ** 2 + ((yy - cy) / (h * 0.44)) ** 2)
    t = np.clip(1 - rr, 0, 1) ** 1.9

    arr = base * (1 - t[..., None] * amt) + wash * t[..., None] * amt
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGB")


def compose_splash(w, h, master, mark_plain, spark, glow, night):
    im = backdrop(w, h, night).convert("RGBA")
    mpx = int(min(w, h) * 0.40)
    cx, cy = w // 2, int(h * 0.345)

    gw = int(mpx * 2.30)
    g = glow.resize((gw, gw), Image.LANCZOS)
    ga = 0.34 if night else 0.46
    g.putalpha(g.split()[3].point(lambda v: int(v * ga)))
    im.alpha_composite(g, (cx - gw // 2, cy - gw // 2))

    ox, oy = cx - mpx // 2, cy - mpx // 2
    im.alpha_composite(mark_plain.resize((mpx, mpx), Image.LANCZOS), (ox, oy))

    sc = mpx / MASTER
    s = spark.resize((max(1, int(spark.size[0] * sc)),) * 2, Image.LANCZOS)
    if night:
        s.putalpha(s.split()[3].point(lambda v: int(v * 0.92)))
    im.alpha_composite(s, (int(ox + SPARK_BBOX[0] * sc), int(oy + SPARK_BBOX[1] * sc)))
    return im.convert("RGB")


# ══════════════════════════════════════════════════════════════════════════
# 4. Icons
# ══════════════════════════════════════════════════════════════════════════
def premult_resize(im: Image.Image, size: int) -> Image.Image:
    """Resize RGBA with premultiplied alpha.

    PIL resizes straight (non-premultiplied) RGBA. The master's transparent
    border is (0,0,0,0), so a naive resize drags that black into the edge and
    leaves a dark fringe around the plate — very visible on a launcher icon.
    Premultiplying first makes the transparent pixels' colour irrelevant.
    """
    a = np.asarray(im).astype(np.float32)
    rgb, alpha = a[..., :3], a[..., 3:] / 255.0
    pm = np.concatenate([rgb * alpha, a[..., 3:]], -1)
    resized = Image.fromarray(pm.astype(np.uint8), "RGBA").resize((size, size), Image.LANCZOS)
    o = np.asarray(resized).astype(np.float32)
    r, aa = o[..., :3], o[..., 3:] / 255.0
    un = np.where(aa > 0.004, r / np.maximum(aa, 1e-6), 0)
    return Image.fromarray(
        np.concatenate([np.clip(un, 0, 255), o[..., 3:]], -1).astype(np.uint8), "RGBA")


def adaptive_foreground(master, size=432, frac=0.72):
    """The badge, sized so its plate nearly fills the launcher's mask.

    frac is measured against the plate width, not the 512 canvas. At 0.58 the
    badge corners sit well inside the mask and the icon reads as a sticker on a
    green square; at ~0.72 the plate's edge lands almost on the mask edge and
    the badge *becomes* the icon. Any larger and the sparkle gets clipped.
    """
    k = int(size * frac)
    pw = PLATE_BBOX[2] - PLATE_BBOX[0]
    scale = k / pw
    fg = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    art = premult_resize(master, int(round(MASTER * scale)))
    fg.alpha_composite(art, ((size - art.size[0]) // 2, (size - art.size[1]) // 2))
    return fg


def save_webp(im, dst, lossless=False, q=92):
    if lossless:
        im.save(dst, "WEBP", lossless=True, method=6, exact=True)
    else:
        im.save(dst, "WEBP", quality=q, method=6)
    return os.path.getsize(dst)


# ══════════════════════════════════════════════════════════════════════════
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--master", default="design/splash/source/mascot-master-512.png")
    ap.add_argument("--out", default="design/splash")
    args = ap.parse_args()

    out = Path(args.out)
    res = out / "android" / "res"
    exports = out / "exports"
    for d in (exports, res, res / "drawable-nodpi", res / "drawable-night-nodpi"):
        d.mkdir(parents=True, exist_ok=True)

    master = Image.open(args.master).convert("RGBA")
    print(f"master: {master.size}")

    mark_plain, spark = split_sparkle(master)
    grad = plate_fullbleed(master)
    print("split sparkle + plate gradient")

    # ── logos ───────────────────────────────────────────────────────────────
    master.save(exports / "guardian_logo_512.png")
    master.resize((1024, 1024), Image.LANCZOS).save(exports / "guardian_logo_1024.png")
    mark_plain.resize((1024, 1024), Image.LANCZOS).save(exports / "guardian_mark_1024.png")
    print("logos")

    # ── backdrops ───────────────────────────────────────────────────────────
    glow = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    yy, xx = np.mgrid[0:512, 0:512].astype(np.float32)
    rr = np.sqrt(((xx - 256) / 256) ** 2 + ((yy - 256) / 256) ** 2)
    f = np.clip(1 - rr, 0, 1) ** 3.0
    arr = np.zeros((512, 512, 4), np.float32)
    arr[..., 0], arr[..., 1], arr[..., 2] = 116, 176, 96
    arr[..., 3] = f * 255
    glow = Image.fromarray(arr.astype(np.uint8), "RGBA")
    glow.save(res / "drawable-nodpi" / "guardian_glow.webp", "WEBP", lossless=True, method=6)

    sizes = {"1080x1920": (1080, 1920), "1080x2400": (1080, 2400), "1440x2560": (1440, 2560)}
    for name, (w, h) in sizes.items():
        compose_splash(w, h, master, mark_plain, spark, glow, False).save(
            exports / f"splash_{name}.png")
        compose_splash(w, h, master, mark_plain, spark, glow, True).save(
            exports / f"splash_{name}_night.png")
    print("backdrops")

    # shipping backdrops
    day = Image.open(exports / "splash_1080x1920.png").convert("RGB")
    night = Image.open(exports / "splash_1080x1920_night.png").convert("RGB")
    save_webp(day, res / "drawable-nodpi" / "guardian_splash_backdrop.webp")
    save_webp(night, res / "drawable-night-nodpi" / "guardian_splash_backdrop.webp")
    save_webp(Image.open(exports / "splash_1440x2560.png").convert("RGB"),
              res / "drawable-nodpi" / "guardian_splash_backdrop_xxhdpi.webp")
    save_webp(Image.open(exports / "splash_1440x2560_night.png").convert("RGB"),
              res / "drawable-night-nodpi" / "guardian_splash_backdrop_xxhdpi.webp")

    # ── marks ───────────────────────────────────────────────────────────────
    save_webp(master, res / "drawable-nodpi" / "guardian_splash_mark.webp")
    save_webp(master.resize((768, 768), Image.LANCZOS),
              res / "drawable-nodpi" / "guardian_splash_mark_x3.webp", q=95)
    save_webp(mark_plain, res / "drawable-nodpi" / "guardian_splash_mark_plain.webp")
    save_webp(spark, res / "drawable-nodpi" / "guardian_sparkle_layer.webp", lossless=True)
    print("marks + sparkle")

    # ── icons ───────────────────────────────────────────────────────────────
    anydpi = res / "mipmap-anydpi-v26"
    anydpi.mkdir(parents=True, exist_ok=True)
    grad.resize((432, 432), Image.LANCZOS).save(anydpi / "ic_launcher_background.png")
    adaptive_foreground(master, 432).save(anydpi / "ic_launcher_foreground.png")
    grad.resize((432, 432), Image.LANCZOS).save(
        res / "drawable-nodpi" / "ic_splash_background.png")
    adaptive_foreground(master, 432).save(
        res / "drawable-nodpi" / "ic_splash_foreground.png")

    for dpi, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        d = res / f"mipmap-{dpi}"
        d.mkdir(parents=True, exist_ok=True)
        premult_resize(master, px).save(d / "ic_launcher.png")
        m = Image.new("L", (px * 4, px * 4), 0)
        ImageDraw.Draw(m).ellipse((0, 0, px * 4 - 1, px * 4 - 1), fill=255)
        r = premult_resize(master, px * 4)
        r.putalpha(m)
        r.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_round.png")
    print("icons")

    print("\ndone — weights:")
    total = 0
    for p in sorted(res.rglob("*.webp")):
        n = p.stat().st_size
        total += n
        print(f"  {p.relative_to(res)}  {n/1024:6.1f} KB")
    print(f"  TOTAL webp: {total/1024:.1f} KB")


if __name__ == "__main__":
    main()
