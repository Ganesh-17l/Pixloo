#!/usr/bin/env python3
"""
Generate 3 self-contained Studio UI mockup SVGs (260x520) for Pixloo's README.md
and validate them with xml.etree.ElementTree.
"""

from __future__ import annotations

from pathlib import Path
import xml.etree.ElementTree as ET

FONT = "'Plus Jakarta Sans', 'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif"
MONO = "'JetBrains Mono', 'SFMono-Regular', Consolas, monospace"


def phone_shell_open(tag: str) -> str:
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="260" height="520" viewBox="0 0 260 520" role="img" aria-label="Pixloo {tag} preview">
  <defs>
    <clipPath id="screen-{tag}">
      <rect x="8" y="8" width="244" height="504" rx="28" />
    </clipPath>
    <linearGradient id="bg-{tag}" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#FAF3EE" />
      <stop offset="100%" stop-color="#F7EAE2" />
    </linearGradient>
    <linearGradient id="coral-{tag}" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#FF8360" />
      <stop offset="100%" stop-color="#E65C3B" />
    </linearGradient>
    <filter id="card-sh-{tag}" x="-15%" y="-15%" width="130%" height="140%">
      <feDropShadow dx="0" dy="4" stdDeviation="6" flood-color="#1E1715" flood-opacity="0.06" />
    </filter>
    <filter id="dock-sh-{tag}" x="-15%" y="-25%" width="130%" height="160%">
      <feDropShadow dx="0" dy="6" stdDeviation="8" flood-color="#1E1715" flood-opacity="0.10" />
    </filter>
  </defs>

  <!-- Outer Aluminum Bezel -->
  <rect x="2" y="2" width="256" height="516" rx="33" fill="#EFE4DD" stroke="#DECFC6" stroke-width="1.5" />
  <rect x="6" y="6" width="248" height="508" rx="30" fill="#FFFFFF" />

  <g clip-path="url(#screen-{tag})">
    <rect x="8" y="8" width="244" height="504" fill="url(#bg-{tag})" />

    <!-- Top Status & Header -->
    <text x="24" y="28" font-family="{MONO}" font-size="8" font-weight="600" fill="#231B1A">10:59</text>
    <rect x="212" y="21" width="16" height="8" rx="2.5" fill="none" stroke="#231B1A" stroke-width="1" />
    <rect x="213.5" y="22.5" width="11" height="5" rx="1.2" fill="#059669" />

    <!-- Seamless Top Header Bar -->
    <rect x="20" y="38" width="20" height="20" rx="6" fill="url(#coral-{tag})" />
    <rect x="24" y="42" width="12" height="12" rx="3" fill="#FAF3EE" />
    <circle cx="30" cy="48" r="2.2" fill="#E65C3B" />
    <text x="46" y="53" font-family="{FONT}" font-size="13.5" font-weight="800" fill="#1E1715">Pixloo</text>

    <!-- Set Wallpaper Pill & Gear -->
    <rect x="135" y="37" width="76" height="22" rx="11" fill="#FFFFFF" stroke="#ECE0D8" stroke-width="1" />
    <rect x="143" y="43.5" width="6.5" height="9" rx="1.5" fill="none" stroke="#E65C3B" stroke-width="1.2" />
    <text x="153" y="51" font-family="{FONT}" font-size="8" font-weight="700" fill="#231B1A">Wallpaper</text>
    <circle cx="227" cy="48" r="11" fill="#FFFFFF" stroke="#ECE0D8" stroke-width="1" />
    <circle cx="227" cy="48" r="3.6" fill="none" stroke="#4A3E3B" stroke-width="1.2" />
    <circle cx="227" cy="48" r="1.2" fill="#4A3E3B" />
"""


def phone_dock(tag: str, active_idx: int) -> str:
    tabs = ["Photos", "Frame Fit", "Motion"]
    parts = []
    # Centered floating dock: x=20..240 (width=220), y=458..494 (height=36)
    parts.append('    <g filter="url(#dock-sh-' + tag + ')">')
    parts.append('      <rect x="20" y="458" width="220" height="36" rx="18" fill="#FFFFFF" fill-opacity="0.96" stroke="#EFE4DD" stroke-width="1" />')
    parts.append('    </g>')
    slot_w = 212 / 3.0
    hx = 24 + slot_w * active_idx
    parts.append(f'    <rect x="{hx:.1f}" y="461" width="{slot_w:.1f}" height="30" rx="15" fill="#FFEAE2" />')
    for i, label in enumerate(tabs):
        cx = 24 + slot_w * (i + 0.5)
        color = "#E05A3A" if i == active_idx else "#8E7F79"
        weight = "700" if i == active_idx else "600"
        parts.append(f'    <text x="{cx:.1f}" y="479.5" text-anchor="middle" font-family="{FONT}" font-size="8.5" font-weight="{weight}" fill="{color}">{label}</text>')
    # Bottom Gesture Home Indicator
    parts.append('    <rect x="98" y="502" width="64" height="3" rx="1.5" fill="#1E1715" opacity="0.24" />')
    parts.append("  </g>")
    parts.append("</svg>\n")
    return "\n".join(parts)


def build_photos_svg() -> str:
    t = "photos"
    scenic = [
        ("#FFAE8C", "#E65C3B", "#FFF1E6", "sun"),
        ("#3B4D6B", "#88A2C4", "#FDE68A", "moon"),
        ("#F59E7A", "#9E4738", "#FFE4D6", "ridge"),
        ("#2E4A43", "#6FA38D", "#E6F6EE", "pine"),
        ("#7C5368", "#D98A7C", "#FFF0EA", "dusk"),
        ("#C96B4B", "#4A2C2A", "#FDE6D8", "dune"),
    ]
    tiles_markup = []
    for idx, (c1, c2, glow, motif) in enumerate(scenic):
        row = idx // 3
        col = idx % 3
        x = 20 + col * 75
        y = 186 + row * 82
        gid = f"tile-{idx}"
        tiles_markup.append(f"""    <defs>
      <linearGradient id="{gid}" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="{c1}" />
        <stop offset="100%" stop-color="{c2}" />
      </linearGradient>
    </defs>
    <rect x="{x}" y="{y}" width="69" height="72" rx="11" fill="url(#{gid})" stroke="url(#coral-{t})" stroke-width="1.6" />
    <circle cx="{x + 48}" cy="{y + 20}" r="8" fill="{glow}" opacity="0.85" />
    <path d="M{x} {y + 52} Q{x + 22} {y + 36} {x + 44} {y + 48} T{x + 69} {y + 44} L{x + 69} {y + 61} Q{x + 69} {y + 72} {x + 58} {y + 72} L{x + 11} {y + 72} Q{x} {y + 72} {x} {y + 61} Z" fill="#1E1715" opacity="0.22" />
    <!-- Top-right check -->
    <circle cx="{x + 56}" cy="{y + 13}" r="7" fill="url(#coral-{t})" stroke="#FFFFFF" stroke-width="1.2" />
    <polyline points="{x + 52.5},{y + 13.2} {x + 55},{y + 15.6} {x + 59.5},{y + 10.6}" fill="none" stroke="#FFFFFF" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
    <!-- Bottom-right crop icon pill -->
    <circle cx="{x + 56}" cy="{y + 58}" r="7" fill="#FFFFFF" fill-opacity="0.92" />
    <path d="M{x + 53.5} {y + 54.5} L{x + 53.5} {y + 59.5} L{x + 58.5} {y + 59.5}" fill="none" stroke="#1E1715" stroke-width="1.1" stroke-linecap="round" />""")

    body = f"""
    <!-- Home Wallpaper Hero Card -->
    <g filter="url(#card-sh-{t})">
      <rect x="20" y="72" width="220" height="64" rx="14" fill="#FFFFFF" stroke="#F3E8E1" stroke-width="1" />
    </g>
    <rect x="30" y="80" width="22" height="48" rx="6" fill="#F3E8E2" stroke="#EADED8" stroke-width="1" />
    <rect x="35" y="99" width="12" height="12" rx="1.5" fill="url(#coral-{t})" />
    <text x="61" y="98" font-family="{FONT}" font-size="11" font-weight="700" fill="#1E1715">Home Wallpaper</text>
    <rect x="61" y="105" width="70" height="15" rx="7.5" fill="#FFF0EA" />
    <text x="96" y="115" text-anchor="middle" font-family="{FONT}" font-size="7.5" font-weight="600" fill="#E65C3B">Custom backdrop</text>
    <rect x="172" y="94" width="46" height="20" rx="10" fill="#FFF0EA" stroke="#F3DFD7" stroke-width="1" />
    <text x="195" y="107" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="700" fill="#E65C3B">Change</text>

    <!-- Loop Gallery Header -->
    <text x="20" y="160" font-family="{FONT}" font-size="12" font-weight="700" fill="#1E1715">Loop Gallery</text>
    <rect x="98" y="148" width="46" height="16" rx="8" fill="#FFF0EA" stroke="#F6DDD5" stroke-width="1" />
    <text x="121" y="158.8" text-anchor="middle" font-family="{MONO}" font-size="7.5" font-weight="600" fill="#E65C3B">6 active</text>
    <rect x="190" y="146" width="50" height="20" rx="10" fill="url(#coral-{t})" />
    <text x="215" y="159" text-anchor="middle" font-family="{FONT}" font-size="8.5" font-weight="700" fill="#FFFFFF">+ Add</text>

    <text x="174" y="177" font-family="{FONT}" font-size="7.5" font-weight="600" fill="#E65C3B">Select all</text>
    <text x="212" y="177" font-family="{FONT}" font-size="7.5" font-weight="500" fill="#8E7F79">Clear</text>

    <!-- 3x2 Scenic Polaroid Grid -->
{chr(10).join(tiles_markup)}

    <!-- Subtle Row 3 Peeking Under Frosted Dock -->
    <rect x="20" y="350" width="69" height="72" rx="11" fill="#F2DFD6" opacity="0.85" />
    <rect x="95" y="350" width="69" height="72" rx="11" fill="#EED9D0" opacity="0.85" />
    <rect x="170" y="350" width="69" height="72" rx="11" fill="#F5E4DC" opacity="0.85" />
"""
    return phone_shell_open(t) + body + phone_dock(t, 0)


def build_fit_svg() -> str:
    t = "fit"
    ticks = []
    center_x = 130
    for i in range(-10, 11):
        tx = center_x + i * 7
        is_major = (i % 5 == 0)
        th = 14 if is_major else 8
        ty1 = 408 - th / 2
        ty2 = 408 + th / 2
        opacity = max(0.18, 1.0 - abs(i) / 11.5)
        color = "#E86A4A" if i == 0 else ("#C9B9B2" if is_major else "#E3D7D1")
        sw = "1.3" if is_major else "0.9"
        if i != 0:
            ticks.append(f'    <line x1="{tx}" y1="{ty1:.1f}" x2="{tx}" y2="{ty2:.1f}" stroke="{color}" stroke-width="{sw}" stroke-linecap="round" opacity="{opacity:.2f}" />')

    body = f"""
    <!-- Top Pinned 6:13 Mockup Stage -->
    <g filter="url(#card-sh-{t})">
      <rect x="85" y="72" width="90" height="195" rx="14" fill="#1D1715" stroke="#E8DDD6" stroke-width="1.5" />
    </g>
    <!-- Mockup Backdrop Art inside 6:13 Phone -->
    <rect x="88" y="75" width="84" height="189" rx="12" fill="#F6EAE2" />
    <circle cx="110" cy="100" r="10" fill="#FDE68A" opacity="0.7" />
    <circle cx="154" cy="116" r="7" fill="#FF9C7B" opacity="0.45" />
    <rect x="102" y="96" width="56" height="22" rx="6" fill="#FFFFFF" opacity="0.75" />
    <rect x="102" y="218" width="56" height="30" rx="6" fill="#FFFFFF" opacity="0.75" />

    <!-- Pixel-Locked Square Photo Cutout with Coral Drag Brackets -->
    <rect x="110" y="158" width="40" height="39" fill="url(#coral-{t})" />
    <circle cx="139" cy="171" r="6" fill="#FFF3E8" opacity="0.9" />
    <path d="M110 185 Q124 173 136 183 T150 180 L150 197 L110 197 Z" fill="#8C2F1C" opacity="0.55" />
    <g fill="none" stroke="#FFFFFF" stroke-width="1.5" stroke-linecap="round">
      <path d="M110 166 L110 158 L118 158" />
      <path d="M142 158 L150 158 L150 166" />
      <path d="M110 189 L110 197 L118 197" />
      <path d="M142 197 L150 197 L150 189" />
    </g>

    <!-- 1x Zoom Toggle Pill -->
    <rect x="196" y="74" width="40" height="22" rx="11" fill="#FFFFFF" stroke="#EAE0DA" stroke-width="1" />
    <circle cx="208" cy="85" r="4" fill="none" stroke="#1E1715" stroke-width="1.1" />
    <text x="223" y="88" text-anchor="middle" font-family="{MONO}" font-size="8" font-weight="700" fill="#1E1715">1&#x00D7;</text>

    <text x="130" y="280" text-anchor="middle" font-family="{FONT}" font-size="7.5" font-weight="500" fill="#A6968F">Drag frame to align</text>

    <!-- Bottom Zero-Scroll White Porcelain Control Deck -->
    <path d="M8 310 Q8 290 28 290 L232 290 Q252 290 252 310 L252 512 L8 512 Z" fill="#FFFFFF" stroke="#F2E7E1" stroke-width="1" />
    <rect x="116" y="298" width="28" height="3" rx="1.5" fill="#E8DDD7" />

    <!-- 5-Mode Selector Strip -->
    <rect x="18" y="311" width="42" height="20" rx="10" fill="#FFEAE2" />
    <text x="39" y="324" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="700" fill="#D95637">Width</text>
    <text x="79" y="324" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="600" fill="#7D6D68">Height</text>
    <text x="126" y="324" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="600" fill="#7D6D68">Position</text>
    <text x="176" y="324" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="600" fill="#7D6D68">Corners</text>
    <text x="218" y="324" text-anchor="middle" font-family="{FONT}" font-size="8" font-weight="600" fill="#7D6D68">Style</text>

    <!-- Ruler Value Pill -->
    <rect x="104" y="352" width="52" height="19" rx="9.5" fill="#F6EEE9" stroke="#EAE0DA" stroke-width="1" />
    <text x="130" y="364.5" text-anchor="middle" font-family="{MONO}" font-size="8" font-weight="700" fill="#8E7F79">Default</text>

    <!-- Vernier Ruler Dial + Left/Right Steppers -->
    <circle cx="34" cy="408" r="12" fill="#F6EEE9" stroke="#231B1A" stroke-opacity="0.16" stroke-width="1" />
    <line x1="30" y1="408" x2="38" y2="408" stroke="#231B1A" stroke-width="1.3" stroke-linecap="round" />

{chr(10).join(ticks)}

    <!-- Center Coral Needle + Soft Glow -->
    <line x1="130" y1="395" x2="130" y2="421" stroke="#E86A4A" stroke-opacity="0.22" stroke-width="5.5" stroke-linecap="round" />
    <line x1="130" y1="395" x2="130" y2="421" stroke="#E86A4A" stroke-width="2.2" stroke-linecap="round" />

    <circle cx="226" cy="408" r="12" fill="#F6EEE9" stroke="#231B1A" stroke-opacity="0.16" stroke-width="1" />
    <line x1="222" y1="408" x2="230" y2="408" stroke="#231B1A" stroke-width="1.3" stroke-linecap="round" />
    <line x1="226" y1="404" x2="226" y2="412" stroke="#231B1A" stroke-width="1.3" stroke-linecap="round" />
"""
    return phone_shell_open(t) + body + phone_dock(t, 1)


def build_motion_svg() -> str:
    t = "motion"
    presets = [
        ("Silk Fade", False),
        ("Parallax", False),
        ("3D Flip", False),
        ("Dissolve", False),
        ("Liquid", True),
        ("Soft Blur", False),
    ]
    grid = []
    for i, (name, active) in enumerate(presets):
        r = i // 2
        c = i % 2
        px = 20 + c * 113
        py = 264 + r * 36
        fill = "#FFF0EA" if active else "#FFFFFF"
        stroke = "url(#coral-" + t + ")" if active else "#F1E5DE"
        sw = "1.4" if active else "1"
        tcolor = "#E65C3B" if active else "#1E1715"
        gcolor = "#E65C3B" if active else "#8E7F79"
        grid.append(f"""    <rect x="{px}" y="{py}" width="107" height="30" rx="10" fill="{fill}" stroke="{stroke}" stroke-width="{sw}" />
    <circle cx="{px + 16}" cy="{py + 15}" r="7" fill="{gcolor}" fill-opacity="0.15" stroke="{gcolor}" stroke-width="1.1" />
    <circle cx="{px + 16}" cy="{py + 15}" r="2.8" fill="{gcolor}" />
    <text x="{px + 30}" y="{py + 18}" font-family="{FONT}" font-size="8.5" font-weight="700" fill="{tcolor}">{name}</text>""")

    body = f"""
    <!-- Top Pinned Live AGSL Stage -->
    <g filter="url(#card-sh-{t})">
      <rect x="74" y="72" width="112" height="109" rx="18" fill="url(#coral-{t})" stroke="#FFFFFF" stroke-width="2" />
    </g>
    <circle cx="152" cy="108" r="14" fill="#FFF3E8" opacity="0.88" />
    <path d="M74 149 Q110 120 144 143 T186 135 L186 163 Q186 181 168 181 L92 181 Q74 181 74 163 Z" fill="#8C2F1C" opacity="0.45" />
    <!-- Liquid Ripple Rings Inside Stage -->
    <circle cx="136" cy="132" r="14" fill="none" stroke="#FFFFFF" stroke-width="1.4" opacity="0.78" />
    <circle cx="136" cy="132" r="27" fill="none" stroke="#FFFFFF" stroke-width="1.1" opacity="0.48" />
    <circle cx="136" cy="132" r="40" fill="none" stroke="#FFFFFF" stroke-width="0.9" opacity="0.22" />

    <rect x="59" y="191" width="142" height="18" rx="9" fill="#FFFFFF" stroke="#F1E5DE" stroke-width="1" />
    <text x="130" y="202.8" text-anchor="middle" font-family="{FONT}" font-size="7.5" font-weight="600" fill="#7D6D68">Tap preview to test transition</text>

    <!-- Bottom Porcelain Tray (No Double-Boxing) -->
    <path d="M8 240 Q8 220 28 220 L232 220 Q252 220 252 240 L252 512 L8 512 Z" fill="#FFFFFF" stroke="#F2E7E1" stroke-width="1" />
    <rect x="116" y="228" width="28" height="3" rx="1.5" fill="#E8DDD7" />

    <text x="20" y="254" font-family="{FONT}" font-size="10.5" font-weight="700" fill="#1E1715">Transition Presets</text>

{chr(10).join(grid)}

    <line x1="20" y1="376" x2="240" y2="376" stroke="#F3EAE4" stroke-width="0.8" />

    <!-- Hairline Speed Slider -->
    <text x="20" y="394" font-family="{FONT}" font-size="9.5" font-weight="700" fill="#1E1715">Transition Speed</text>
    <rect x="210" y="383" width="30" height="15" rx="7.5" fill="#FFF0EA" stroke="#FAD8CD" stroke-width="0.8" />
    <text x="225" y="393" text-anchor="middle" font-family="{MONO}" font-size="7.5" font-weight="700" fill="#E65C3B">0.9s</text>

    <rect x="20" y="407" width="220" height="3.5" rx="1.75" fill="#EBE0DA" />
    <rect x="20" y="407" width="104" height="3.5" rx="1.75" fill="url(#coral-{t})" />
    <circle cx="124" cy="408.7" r="8" fill="#FFFFFF" stroke="#E86A4A" stroke-width="1.4" />
    <text x="20" y="424" font-family="{FONT}" font-size="7" font-weight="600" fill="#7D6D68">Fast</text>
    <text x="240" y="424" text-anchor="end" font-family="{FONT}" font-size="7" font-weight="600" fill="#7D6D68">Cinematic</text>

    <line x1="20" y1="432" x2="240" y2="432" stroke="#F3EAE4" stroke-width="0.8" />

    <!-- Mini Switch Row -->
    <text x="20" y="448" font-family="{FONT}" font-size="9" font-weight="700" fill="#1E1715">Gentle Zoom Motion</text>
    <rect x="210" y="438" width="30" height="16" rx="8" fill="#E86A4A" />
    <circle cx="232" cy="446" r="6" fill="#FFFFFF" />
"""
    return phone_shell_open(t) + body + phone_dock(t, 2)


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    out_dir = repo_root / "docs" / "assets"
    out_dir.mkdir(parents=True, exist_ok=True)

    outputs = {
        "preview-photos.svg": build_photos_svg(),
        "preview-fit.svg": build_fit_svg(),
        "preview-motion.svg": build_motion_svg(),
    }

    for filename, svg in outputs.items():
        try:
            ET.fromstring(svg)
        except ET.ParseError as exc:
            raise RuntimeError(f"XML validation failed for {filename}: {exc}") from exc
        target = out_dir / filename
        target.write_text(svg, encoding="utf-8")
        print(f"Validated & wrote {target} ({len(svg)} bytes)")


if __name__ == "__main__":
    main()
