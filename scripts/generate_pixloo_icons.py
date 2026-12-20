#!/usr/bin/env python3
"""
Generate Pixloo Android Adaptive Icon and legacy mipmap WebP assets from a source PNG.

Usage:
    python scripts/generate_pixloo_icons.py
    python scripts/generate_pixloo_icons.py --input assets_source/pixloo_logo.png
"""

from __future__ import annotations

import argparse
from collections import deque
from pathlib import Path
from statistics import median
from PIL import Image, ImageChops, ImageDraw, ImageFilter

DENSITIES: dict[str, tuple[int, int]] = {
    "mipmap-mdpi": (108, 48),
    "mipmap-hdpi": (162, 72),
    "mipmap-xhdpi": (216, 96),
    "mipmap-xxhdpi": (324, 144),
    "mipmap-xxxhdpi": (432, 192),
}

ADAPTIVE_CANVAS_DP = 108.0
SAFE_ZONE_DP = 66.0
LEGACY_VISIBLE_DP = 72.0
DEFAULT_SLATE_BG = (24, 28, 36)


def sample_outer_background_color(rgba: Image.Image) -> tuple[int, int, int]:
    """
    Samples the outer opaque theme/backdrop color from the artwork ring.
    Falls back to clean dark slate when the perimeter is transparent.
    """
    w, h = rgba.size
    px = rgba.load()
    samples: list[tuple[int, int, int]] = []

    # Probe inward from top/bottom/left/right midlines to find the first opaque card backdrop pixels.
    probes = [
        [(w // 2, y) for y in range(int(h * 0.03), int(h * 0.14), 4)],
        [(w // 2, y) for y in range(int(h * 0.86), int(h * 0.97), 4)],
        [(x, h // 2) for x in range(int(w * 0.03), int(w * 0.14), 4)],
        [(x, h // 2) for x in range(int(w * 0.86), int(w * 0.97), 4)],
    ]
    for line in probes:
        for x, y in line:
            r, g, b, a = px[x, y]
            if a >= 220:
                samples.append((r, g, b))

    if not samples:
        return DEFAULT_SLATE_BG

    r_med = int(median(c[0] for c in samples))
    g_med = int(median(c[1] for c in samples))
    b_med = int(median(c[2] for c in samples))
    return (r_med, g_med, b_med)


def extract_foreground_artwork(rgba: Image.Image, bg_rgb: tuple[int, int, int]) -> Image.Image:
    """
    Flood-fills outward from the image borders to strip any baked rounded-square card
    backdrop/border while keeping enclosed white/light artwork inside outlines intact.
    """
    w, h = rgba.size
    out = rgba.copy()
    px = out.load()

    # Check if the perimeter actually has a light card backdrop around transparent corners.
    corner_alpha = px[0, 0][3]
    has_outer_card = corner_alpha < 32 and any(
        px[w // 2, y][3] >= 220 for y in range(int(h * 0.04), int(h * 0.12), 4)
    )
    if not has_outer_card:
        bbox = out.getbbox()
        return out.crop(bbox) if bbox else out

    br, bg_g, bb = bg_rgb
    visited = bytearray(w * h)
    queue: deque[tuple[int, int]] = deque()

    def is_backdrop_pixel(r: int, g: int, b: int, a: int) -> bool:
        if a < 180:
            return True
        # White/grey outer squircle rim or soft pale blush card matching sampled backdrop.
        chroma = max(r, g, b) - min(r, g, b)
        dist = abs(r - br) + abs(g - bg_g) + abs(b - bb)
        is_near_white_rim = r >= 235 and g >= 232 and b >= 230 and chroma <= 22
        is_near_bg = dist <= 52 and chroma <= 28
        return is_near_white_rim or is_near_bg

    for x in range(w):
        for y in (0, h - 1):
            idx = y * w + x
            if not visited[idx] and is_backdrop_pixel(*px[x, y]):
                visited[idx] = 1
                queue.append((x, y))
    for y in range(1, h - 1):
        for x in (0, w - 1):
            idx = y * w + x
            if not visited[idx] and is_backdrop_pixel(*px[x, y]):
                visited[idx] = 1
                queue.append((x, y))

    while queue:
        cx, cy = queue.popleft()
        px[cx, cy] = (0, 0, 0, 0)
        for nx, ny in ((cx - 1, cy), (cx + 1, cy), (cx, cy - 1), (cx, cy + 1)):
            if 0 <= nx < w and 0 <= ny < h:
                nidx = ny * w + nx
                if not visited[nidx]:
                    if is_backdrop_pixel(*px[nx, ny]):
                        visited[nidx] = 1
                        queue.append((nx, ny))

    # Feather 1px anti-aliased fringe and strip ultra-faint residual backdrop haze.
    alpha = out.getchannel("A")
    eroded = alpha.filter(ImageFilter.MinFilter(3))
    fringe_alpha = ImageChops.lighter(
        eroded,
        alpha.point(lambda a: 0 if a <= 16 else (int(a * 0.72) if a < 250 else a)),
    )
    out.putalpha(fringe_alpha)

    solid_mask = fringe_alpha.point(lambda a: 255 if a > 16 else 0)
    bbox = solid_mask.getbbox()
    return out.crop(bbox) if bbox else out


def render_foreground(artwork: Image.Image, size: int) -> Image.Image:
    """Centers extracted artwork strictly within the 66x66 dp safe zone on a 108x108 dp canvas."""
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    safe_px = max(1, round(size * (SAFE_ZONE_DP / ADAPTIVE_CANVAS_DP)))

    src_w, src_h = artwork.size
    scale = min(safe_px / src_w, safe_px / src_h)
    target_w = max(1, round(src_w * scale))
    target_h = max(1, round(src_h * scale))

    resized = artwork.resize((target_w, target_h), Image.Resampling.LANCZOS)
    offset_x = (size - target_w) // 2
    offset_y = (size - target_h) // 2
    canvas.paste(resized, (offset_x, offset_y), resized)
    return canvas


def render_background(bg_rgb: tuple[int, int, int], size: int) -> Image.Image:
    """Generates a full 108x108 dp opaque backdrop matching the sampled theme color."""
    r, g, b = bg_rgb
    top_rgb = (min(255, r + 3), min(255, g + 3), min(255, b + 3))
    bottom_rgb = (max(0, r - 6), max(0, g - 8), max(0, b - 8))

    bg = Image.new("RGBA", (size, size), (*bg_rgb, 255))
    px = bg.load()
    denom = max(1, size - 1)
    for y in range(size):
        t = y / denom
        row_r = round(top_rgb[0] + (bottom_rgb[0] - top_rgb[0]) * t)
        row_g = round(top_rgb[1] + (bottom_rgb[1] - top_rgb[1]) * t)
        row_b = round(top_rgb[2] + (bottom_rgb[2] - top_rgb[2]) * t)
        for x in range(size):
            px[x, y] = (row_r, row_g, row_b, 255)
    return bg


def render_monochrome(foreground: Image.Image) -> Image.Image:
    """
    Produces an Android 13+ monochrome silhouette layer from the safe-zoned foreground.
    Preserves high-contrast facial/frame silhouette cues via alpha modulation.
    """
    w, h = foreground.size
    mono = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    src_px = foreground.load()
    dst_px = mono.load()

    for y in range(h):
        for x in range(w):
            r, g, b, a = src_px[x, y]
            if a == 0:
                continue
            luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            # Darker outlines and warm orange regions stay strong; bright interior whites stay subtle.
            tone_weight = 1.0 - 0.62 * (luma ** 1.4)
            mono_alpha = max(0, min(255, round(a * tone_weight)))
            if mono_alpha > 0:
                dst_px[x, y] = (0, 0, 0, mono_alpha)

    return mono


def render_legacy_icon(
    background: Image.Image,
    foreground: Image.Image,
    legacy_size: int,
    round_shape: bool,
) -> Image.Image:
    """Composites the adaptive 72/108 dp viewport into a legacy 48dp squircle or circle icon."""
    adaptive_size = background.size[0]
    composited = Image.alpha_composite(background, foreground)

    crop_px = round(adaptive_size * (LEGACY_VISIBLE_DP / ADAPTIVE_CANVAS_DP))
    margin = (adaptive_size - crop_px) // 2
    cropped = composited.crop((margin, margin, margin + crop_px, margin + crop_px))
    scaled = cropped.resize((legacy_size, legacy_size), Image.Resampling.LANCZOS)

    mask = Image.new("L", (legacy_size, legacy_size), 0)
    draw = ImageDraw.Draw(mask)
    if round_shape:
        draw.ellipse((0, 0, legacy_size - 1, legacy_size - 1), fill=255)
    else:
        radius = max(4, round(legacy_size * 0.22))
        draw.rounded_rectangle((0, 0, legacy_size - 1, legacy_size - 1), radius=radius, fill=255)

    scaled.putalpha(mask)
    return scaled


def clean_existing_launcher_icons(res_dir: Path) -> None:
    """Deletes any old ic_launcher* files across mipmap-* directories to avoid duplicate resources."""
    for folder in res_dir.glob("mipmap-*"):
        if not folder.is_dir():
            continue
        for old_file in folder.glob("ic_launcher*"):
            if old_file.is_file():
                old_file.unlink()


def write_adaptive_xmls(res_dir: Path) -> None:
    anydpi_dir = res_dir / "mipmap-anydpi-v26"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    xml_content = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@mipmap/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n'
    )
    (anydpi_dir / "ic_launcher.xml").write_text(xml_content, encoding="utf-8")
    (anydpi_dir / "ic_launcher_round.xml").write_text(xml_content, encoding="utf-8")


def generate_icons(input_path: Path, res_dir: Path) -> None:
    if not input_path.exists():
        raise FileNotFoundError(
            f"Source logo not found at {input_path}. Place pixloo_logo.png there and re-run."
        )

    source_rgba = Image.open(input_path).convert("RGBA")
    bg_rgb = sample_outer_background_color(source_rgba)
    artwork = extract_foreground_artwork(source_rgba, bg_rgb)

    clean_existing_launcher_icons(res_dir)
    write_adaptive_xmls(res_dir)

    for folder_name, (adaptive_px, legacy_px) in DENSITIES.items():
        out_dir = res_dir / folder_name
        out_dir.mkdir(parents=True, exist_ok=True)

        foreground = render_foreground(artwork, adaptive_px)
        background = render_background(bg_rgb, adaptive_px)
        monochrome = render_monochrome(foreground)
        legacy_square = render_legacy_icon(background, foreground, legacy_px, round_shape=False)
        legacy_round = render_legacy_icon(background, foreground, legacy_px, round_shape=True)

        save_kwargs = {"format": "WEBP", "lossless": True, "quality": 100, "method": 6}
        foreground.save(out_dir / "ic_launcher_foreground.webp", **save_kwargs)
        background.save(out_dir / "ic_launcher_background.webp", **save_kwargs)
        monochrome.save(out_dir / "ic_launcher_monochrome.webp", **save_kwargs)
        legacy_square.save(out_dir / "ic_launcher.webp", **save_kwargs)
        legacy_round.save(out_dir / "ic_launcher_round.webp", **save_kwargs)

    print(
        f"Generated Pixloo adaptive & legacy lossless WebP icons from {input_path} "
        f"(sampled background RGB={bg_rgb}, artwork bbox={artwork.size}) into {res_dir}"
    )


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Generate Pixloo Android launcher icons.")
    parser.add_argument(
        "--input",
        type=Path,
        default=repo_root / "assets_source" / "pixloo_logo.png",
        help="Path to source square PNG logo.",
    )
    parser.add_argument(
        "--res-dir",
        type=Path,
        default=repo_root / "app" / "src" / "main" / "res",
        help="Target Android res directory.",
    )
    args = parser.parse_args()
    generate_icons(args.input, args.res_dir)


if __name__ == "__main__":
    main()
