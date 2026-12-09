#!/usr/bin/env python3
"""
Generate all Android launcher, adaptive, monochrome, splash, About, TV banner,
and README branding assets from the master Renown artwork (branding/renown_logo_master.png).

Technical adaptations ONLY — preserves the exact monochrome composition,
thick circular black outline, geometric Throne crown, and facial expression
without redesign or added colors.
"""

from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

REPO_ROOT = Path(__file__).resolve().parent.parent
MASTER_PATH = REPO_ROOT / "branding" / "renown_logo_master.png"
RES_DIR = REPO_ROOT / "app" / "src" / "main" / "res"
DOCS_ASSETS_DIR = REPO_ROOT / "docs" / "assets"


def load_centered_circular_artwork(master_path: Path) -> tuple[Image.Image, Image.Image]:
    """
    Returns:
      1. rgba_circle: square RGBA image tightly cropped to the circular black outline,
         keeping pure white inside the circle and transparent outside the outer black ring.
      2. ink_alpha: square L-mode mask representing black ink density (255 = pure black ink,
         0 = pure white) aligned identically to rgba_circle, for Android 13+ monochrome icons.
    """
    raw = Image.open(master_path).convert("RGB")
    gray = raw.convert("L")

    # Threshold to locate exact bounding box of the dark circular outline
    dark_mask = gray.point(lambda p: 255 if p < 220 else 0)
    bbox = dark_mask.getbbox()
    if bbox is None:
        raise RuntimeError("Could not detect non-white artwork in master image")

    # Make the crop strictly square around the circle center
    x0, y0, x1, y1 = bbox
    cx = (x0 + x1) / 2.0
    cy = (y0 + y1) / 2.0
    side = max(x1 - x0, y1 - y0)
    half = side / 2.0
    crop_box = (
        max(0, int(round(cx - half))),
        max(0, int(round(cy - half))),
        min(raw.width, int(round(cx + half))),
        min(raw.height, int(round(cy + half))),
    )
    sq_gray = gray.crop(crop_box)

    # Normalize to exact square canvas if border clipped by 1px
    sq_size = max(sq_gray.width, sq_gray.height)
    canvas_gray = Image.new("L", (sq_size, sq_size), 255)
    canvas_gray.paste(
        sq_gray, ((sq_size - sq_gray.width) // 2, (sq_size - sq_gray.height) // 2)
    )

    # Contrast cleanup: preserve monochrome black/white fidelity without introducing gray haze
    def clean_luma(p: int) -> int:
        if p >= 242:
            return 255
        if p <= 24:
            return 0
        return int((p - 24) * 255 / (242 - 24))

    clean_gray = canvas_gray.point(clean_luma)

    # Build exact outer circular alpha mask by flood-filling pure white outside the black ring.
    # Anything reachable from the 4 corners through light pixels (> 200) is exterior background.
    w, h = clean_gray.size
    flood_img = clean_gray.copy()
    # Add 2px white border to guarantee corner connectivity
    padded = Image.new("L", (w + 4, h + 4), 255)
    padded.paste(flood_img, (2, 2))
    # Binary barrier: pixels <= 180 stop the exterior flood fill
    barrier = padded.point(lambda p: 0 if p <= 180 else 255)
    ImageDraw.floodfill(barrier, (0, 0), 128)
    exterior_mask = barrier.crop((2, 2, w + 2, h + 2)).point(
        lambda p: 0 if p == 128 else 255
    )
    # Soften 1px anti-aliased edge on exterior mask
    exterior_mask = exterior_mask.filter(ImageFilter.GaussianBlur(radius=0.6))

    # Build crisp monochrome RGBA (white interior + black ink + transparent outside ring)
    rgba_circle = Image.merge("RGBA", (clean_gray, clean_gray, clean_gray, exterior_mask))

    # Ink alpha for Android 13+ monochrome icon: pure black strokes = opaque, white = transparent
    ink_alpha = ImageChops.invert(clean_gray)
    # Boost mid-gray fine lines slightly so small monochrome icons stay legible
    ink_alpha = ink_alpha.point(lambda p: min(255, int(p * 1.15)) if p > 18 else 0)
    ink_alpha = ImageChops.multiply(ink_alpha, exterior_mask)

    return rgba_circle, ink_alpha


def render_centered_on_canvas(
    img: Image.Image,
    canvas_size: int,
    fill_ratio: float,
    bg_rgba: tuple[int, int, int, int] = (0, 0, 0, 0),
) -> Image.Image:
    target = max(1, int(round(canvas_size * fill_ratio)))
    resized = img.resize((target, target), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (canvas_size, canvas_size), bg_rgba)
    offset = (canvas_size - target) // 2
    canvas.paste(resized, (offset, offset), resized)
    return canvas


def main() -> None:
    if not MASTER_PATH.exists():
        raise FileNotFoundError(f"Master logo not found: {MASTER_PATH}")

    rgba_circle, ink_alpha = load_centered_circular_artwork(MASTER_PATH)

    # 1. Adaptive launcher foreground (432x432 = xxxhdpi 108dp).
    # Android safe zone is 66dp/108dp = 0.611. Use 0.60 so the full thick circular
    # outline, crown, and facial expression stay cleanly inside every launcher mask.
    nodpi_dir = RES_DIR / "drawable-nodpi"
    nodpi_dir.mkdir(parents=True, exist_ok=True)

    adaptive_fg = render_centered_on_canvas(rgba_circle, 432, 0.60)
    adaptive_fg.save(nodpi_dir / "ic_renown_logo_foreground.png", "PNG", optimize=True)

    # 2. Android 13+ monochrome themed icon layer (432x432, solid black ink on transparent).
    black_ink_rgba = Image.new("RGBA", ink_alpha.size, (0, 0, 0, 255))
    black_ink_rgba.putalpha(ink_alpha)
    adaptive_mono = render_centered_on_canvas(black_ink_rgba, 432, 0.60)
    adaptive_mono.save(nodpi_dir / "ic_renown_logo_monochrome.png", "PNG", optimize=True)

    # 3. Legacy launcher & round launcher PNGs for all densities
    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, size in densities.items():
        out_dir = RES_DIR / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        icon = render_centered_on_canvas(rgba_circle, size, 0.92)
        icon.save(out_dir / "ic_launcher.png", "PNG", optimize=True)
        icon.save(out_dir / "ic_launcher_round.png", "PNG", optimize=True)

    # 4. Splash screen artwork & About page logo
    splash_icon = render_centered_on_canvas(rgba_circle, 384, 0.94)
    splash_icon.save(nodpi_dir / "ic_renown_logo_splash.png", "PNG", optimize=True)

    about_icon = render_centered_on_canvas(rgba_circle, 256, 0.94)
    about_icon.save(nodpi_dir / "ic_renown_logo_about.png", "PNG", optimize=True)

    # 5. GitHub README / Release branding asset
    DOCS_ASSETS_DIR.mkdir(parents=True, exist_ok=True)
    readme_icon = render_centered_on_canvas(rgba_circle, 256, 0.94)
    readme_icon.save(DOCS_ASSETS_DIR / "renown-logo.png", "PNG", optimize=True)

    # 6. Android TV monochrome banner (320x180)
    tv_dir = RES_DIR / "drawable-xhdpi"
    tv_dir.mkdir(parents=True, exist_ok=True)
    banner = Image.new("RGBA", (320, 180), (25, 35, 45, 255))  # QDarkStyle #19232D
    banner_logo = render_centered_on_canvas(rgba_circle, 112, 0.96)
    banner.paste(banner_logo, (24, 34), banner_logo)
    draw = ImageDraw.Draw(banner)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 28)
        sub_font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
    except OSError:
        font = ImageFont.load_default()
        sub_font = ImageFont.load_default()
    draw.text((152, 64), "Renown", fill=(223, 225, 226, 255), font=font)
    draw.text((153, 102), "Desktop-Class Proxy", fill=(157, 169, 181, 255), font=sub_font)
    banner.convert("RGB").save(tv_dir / "tv_banner.png", "PNG", optimize=True)

    print("Generated all Renown branding assets successfully.")


if __name__ == "__main__":
    main()
