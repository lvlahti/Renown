#!/usr/bin/env python3
"""Generate Throid's Android and documentation artwork from the supplied green logo."""

from pathlib import Path
import argparse

from PIL import Image, ImageChops, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
MASTER = Path("branding/throid_logo_master.png")
RES = Path("app/src/main/res")


def artwork(source):
    rgb = Image.open(source).convert("RGB")
    red, green, blue = rgb.split()
    chroma = ImageChops.subtract(green, ImageChops.darker(red, blue))
    alpha = chroma.point(lambda value: max(0, min(255, (value - 8) * 16)))
    box = alpha.getbbox()
    if box is None:
        raise ValueError("No green artwork found in the master image")

    # Keep the original color (including the pale eyes). The monochrome mask
    # uses the same outline with the eyes cut out.
    rgb = rgb.crop(box)
    mono = chroma.crop(box).point(lambda value: max(0, min(255, (value - 68) * 12)))
    color = rgb.copy()
    color.putalpha(alpha.crop(box))
    mark = Image.new("RGBA", rgb.size, "white")
    mark.putalpha(mono)
    return color, mark


def centered(mark, size, width, background=(0, 0, 0, 0)):
    height = round(mark.height * width / mark.width)
    mark = mark.resize((width, height), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", size, background)
    canvas.alpha_composite(mark, ((size[0] - width) // 2, (size[1] - height) // 2))
    return canvas


def save(image, output, path):
    dest = output / path
    dest.parent.mkdir(parents=True, exist_ok=True)
    image.save(dest, optimize=True)


def generate_banner(color, output):
    banner = Image.new("RGBA", (320, 180), "#19232D")
    banner.alpha_composite(centered(color, (120, 120), 110), (21, 30))
    ImageDraw.Draw(banner).text((155, 90), "Throid", fill="white", font=ImageFont.load_default(size=32), anchor="lm")
    save(banner.convert("RGB"), output, RES / "drawable-xhdpi/tv_banner.png")


def generate(source, output):
    color, mono = artwork(source)
    nodpi = RES / "drawable-nodpi"
    save(centered(color, (432, 432), 246), output, nodpi / "ic_renown_logo_foreground.png")
    save(centered(mono, (432, 432), 246), output, nodpi / "ic_renown_logo_monochrome.png")
    save(centered(color, (384, 384), 246), output, nodpi / "ic_renown_logo_splash.png")
    save(centered(color, (256, 256), 224), output, nodpi / "ic_renown_logo_about.png")
    save(centered(color, (256, 256), 224, "white"), output, Path("docs/assets/throid-logo.png"))

    for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        for round_icon in (False, True):
            icon = Image.new("RGBA", (size, size))
            draw = ImageDraw.Draw(icon)
            if round_icon:
                draw.ellipse((0, 0, size - 1, size - 1), fill="white")
            else:
                draw.rounded_rectangle((0, 0, size - 1, size - 1), radius=size // 5, fill="white")
            icon.alpha_composite(centered(color, icon.size, round(size * 0.78)))
            suffix = "_round" if round_icon else ""
            save(icon, output, RES / f"mipmap-{density}" / f"ic_launcher{suffix}.png")

    generate_banner(color, output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, default=ROOT / MASTER)
    parser.add_argument("--output", type=Path, default=ROOT)
    parser.add_argument("--banner-only", action="store_true")
    args = parser.parse_args()
    if args.banner_only:
        color, _ = artwork(args.source)
        generate_banner(color, args.output)
    else:
        generate(args.source, args.output)
