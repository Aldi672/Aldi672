#!/usr/bin/env python3
"""Generate launcher + notification icons (PNG) at build time.

Ikon dibuat saat build supaya repo hanya berisi file teks.
Dijalankan workflow sebelum `gradle assembleDebug`.
"""
import os
from PIL import Image, ImageDraw

BASE = os.path.join("app", "src", "main", "res")


def launcher_icon(size: int) -> Image.Image:
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle(
        [0, 0, size - 1, size - 1],
        radius=int(size * 0.22),
        fill=(13, 110, 110, 255),
    )
    for cy in (0.62, 0.42):
        y = int(size * cy)
        x0, x1, x2 = int(size * 0.28), int(size * 0.5), int(size * 0.72)
        lw = max(2, int(size * 0.09))
        d.line(
            [(x0, y), (x1, y - int(size * 0.13)), (x2, y)],
            fill=(255, 255, 255, 255),
            width=lw,
            joint="curve",
        )
    return im


def main() -> None:
    for dpi, size in (
        ("mdpi", 48),
        ("hdpi", 72),
        ("xhdpi", 96),
        ("xxhdpi", 144),
        ("xxxhdpi", 192),
    ):
        d = os.path.join(BASE, f"mipmap-{dpi}")
        os.makedirs(d, exist_ok=True)
        icon = launcher_icon(size)
        icon.save(os.path.join(d, "ic_launcher.png"))
        icon.save(os.path.join(d, "ic_launcher_round.png"))

    d = os.path.join(BASE, "drawable-xxxhdpi")
    os.makedirs(d, exist_ok=True)
    im = Image.new("RGBA", (96, 96), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    for cy in (0.62, 0.42):
        y = int(96 * cy)
        dr.line(
            [(27, y), (48, y - 13), (69, y)],
            fill=(255, 255, 255, 255),
            width=8,
            joint="curve",
        )
    im.save(os.path.join(d, "ic_stat_scroll.png"))
    print("icons generated")


if __name__ == "__main__":
    main()
