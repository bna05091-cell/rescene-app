#!/usr/bin/env python3
"""RESCENE app icon generator.

Source art:
  /workspace/rescene-web-deploy/icon-192.png        (192x192 wing logo)
  /workspace/rescene-web-deploy/apple-touch-icon.png (180x180)

Outputs (under app/src/main/res):
  mipmap-{mdpi..xxxhdpi}/ic_launcher.png        full-bleed square launcher icon
  mipmap-{mdpi..xxxhdpi}/ic_launcher_round.png  circular launcher icon
  drawable-nodpi/ic_launcher_foreground_art.png 432x432 transparent wing art (adaptive FG)
  drawable-{mdpi..xxxhdpi}/ic_stat_rescene.png  white status-bar silhouette
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
SRC_SQUARE = Path("/workspace/rescene-web-deploy/icon-192.png")
SRC_TOUCH = Path("/workspace/rescene-web-deploy/apple-touch-icon.png")

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
LAUNCHER_DP = 48


def extract_wings(src: Image.Image) -> Image.Image:
    """Key out the purple gradient background, keeping the cream/gold wings."""
    rgb = np.asarray(src.convert("RGB")).astype(np.float32)
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    # Warmth score: wings are warm/neutral (R,G ~ B or higher); background is blue-purple (B >> R,G).
    score = np.maximum(r, g) - b
    lo, hi = -32.0, 10.0
    alpha = np.clip((score - lo) / (hi - lo), 0.0, 1.0)
    out = np.zeros((src.height, src.width, 4), dtype=np.uint8)
    out[..., :3] = rgb.astype(np.uint8)
    out[..., 3] = (alpha * 255.0 + 0.5).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def circle_mask(size: int, ss: int = 4) -> Image.Image:
    big = Image.new("L", (size * ss, size * ss), 0)
    d = ImageDraw.Draw(big)
    d.ellipse((0, 0, size * ss - 1, size * ss - 1), fill=255)
    return big.resize((size, size), Image.LANCZOS)


def main() -> None:
    square = Image.open(SRC_SQUARE).convert("RGB")
    touch = Image.open(SRC_TOUCH).convert("RGB")
    wings = extract_wings(square)

    for name, scale in DENSITIES.items():
        px = int(round(LAUNCHER_DP * scale))
        folder = RES / f"mipmap-{name}"
        folder.mkdir(parents=True, exist_ok=True)

        # Square (legacy) launcher icon
        ic = square.resize((px, px), Image.LANCZOS)
        ic.save(folder / "ic_launcher.png", optimize=True)

        # Round launcher icon (circular crop from the higher-res 192 art)
        base = square.resize((px, px), Image.LANCZOS)
        mask = circle_mask(px)
        out = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        out.paste(base, (0, 0), mask)
        out.save(folder / "ic_launcher_round.png", optimize=True)

        # White monochrome status-bar silhouette (24dp)
        stat_px = int(round(24 * scale))
        wings_small = wings.resize((stat_px, stat_px), Image.LANCZOS)
        a = wings_small.split()[3]
        # boost faint glow so the silhouette stays legible at 24dp
        a_arr = np.asarray(a).astype(np.float32)
        alpha = np.clip(a_arr * 1.35, 0, 255).astype(np.uint8)
        stat = Image.new("RGBA", (stat_px, stat_px), (255, 255, 255, 0))
        stat.putalpha(Image.fromarray(alpha, "L"))
        d_folder = RES / f"drawable-{name}"
        d_folder.mkdir(parents=True, exist_ok=True)
        stat.save(d_folder / "ic_stat_rescene.png", optimize=True)

    # Transparent wing art for adaptive icon foreground (108dp @ 4x = 432px) + in-app splash
    art = wings.resize((432, 432), Image.LANCZOS)
    nodpi = RES / "drawable-nodpi"
    nodpi.mkdir(parents=True, exist_ok=True)
    art.save(nodpi / "ic_launcher_foreground_art.png", optimize=True)

    # apple-touch-icon is identical art at 180px; keep a copy as a 180px round source too
    assert touch.size == (180, 180)

    # Previews for inspection
    preview_dir = Path("/workspace/.tmp/rescene-icon-work")
    preview_dir.mkdir(parents=True, exist_ok=True)

    # Adaptive icon preview: gradient bg + 86dp foreground in 108dp canvas, masked to circle & squircle
    bg = Image.new("RGB", (432, 432))
    px = bg.load()
    c1, c2 = (111, 108, 175), (41, 28, 82)
    for y in range(432):
        for x in range(432):
            t = (x + y) / (2 * 431)
            px[x, y] = tuple(int(c1[i] * (1 - t) + c2[i] * t) for i in range(3))
    fg_px = int(round(76 / 108 * 432))
    fg = art.resize((fg_px, fg_px), Image.LANCZOS)
    canvas = bg.convert("RGBA")
    canvas.alpha_composite(fg, ((432 - fg_px) // 2, (432 - fg_px) // 2))
    # visible 72dp circle within 108dp canvas (launcher mask)
    vis = 288
    crop = canvas.crop(((432 - vis) // 2, (432 - vis) // 2, (432 + vis) // 2, (432 + vis) // 2))
    circle = Image.new("RGBA", (432, 432), (245, 245, 248, 255))
    circle.alpha_composite(crop.resize((360, 360), Image.LANCZOS), (36, 36))
    cm = circle_mask(360)
    circle_preview = Image.new("RGB", (432, 432), (245, 245, 248))
    cannon = Image.new("RGBA", (360, 360), (0, 0, 0, 0))
    cannon.paste(crop.resize((360, 360), Image.LANCZOS), (0, 0), cm)
    circle_preview.paste(cannon, (36, 36), cannon)
    circle_preview.save(preview_dir / "adaptive_preview.png")

    # status bar silhouette preview on dark bar
    bar = Image.new("RGB", (300, 120), (22, 27, 40))
    bar.paste(square.resize((96, 96), Image.LANCZOS), (10, 12))
    stat_big = wings.split()[3]
    stat_i = Image.new("RGBA", (72, 72), (255, 255, 255, 0))
    sa = np.clip(np.asarray(wings.resize((72, 72), Image.LANCZOS).split()[3]).astype(np.float32) * 1.35, 0, 255).astype(np.uint8)
    stat_i.putalpha(Image.fromarray(sa, "L"))
    bar.paste(stat_i, (130, 24), stat_i)
    bar.paste(square.resize((72, 72), Image.LANCZOS), (218, 24))
    bar.save(preview_dir / "stat_preview.png")
    print("icons generated")


if __name__ == "__main__":
    main()
