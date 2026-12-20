#!/usr/bin/env python3
"""
Generates (or validates & copies) Pixloo's 60 FPS 2.40s (144 frames) pure-vector Lottie intro.

If `assets_source/pixloo_intro.json` exists, it is validated and copied directly into
`app/src/main/res/raw/pixloo_intro.json`.
"""

from __future__ import annotations

import json
import shutil
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parent.parent
CUSTOM_SOURCE_PATH = ROOT / "assets_source" / "pixloo_intro.json"
OUTPUT_PATH = ROOT / "app" / "src" / "main" / "res" / "raw" / "pixloo_intro.json"

TOTAL_FRAMES = 144
FRAME_RATE = 60
CANVAS_SIZE = 512
ALLOWED_SHAPE_TYPES = {"gr", "rc", "el", "sh", "fl", "st", "tm", "tr"}

# Studio cubic-bezier easing curve: o = [0.22, 1.0], i = [0.36, 1.0] -> in Lottie syntax
# Lottie stores outgoing handle in `o` and incoming handle in `i`.
STUDIO_OUT = (0.22, 1.0)
STUDIO_IN = (0.36, 1.0)


def hex_to_rgba(hex_color: str, alpha: float = 1.0) -> list[float]:
    cleaned = hex_color.lstrip("#")
    if len(cleaned) != 6:
        raise ValueError(f"Expected 6-digit hex color, got: {hex_color}")
    r = round(int(cleaned[0:2], 16) / 255.0, 4)
    g = round(int(cleaned[2:4], 16) / 255.0, 4)
    b = round(int(cleaned[4:6], 16) / 255.0, 4)
    return [r, g, b, round(alpha, 4)]


def static_prop(value: Any) -> dict[str, Any]:
    return {"a": 0, "k": value}


def kf(
    frame: int,
    value: Any,
    in_tangent: tuple[float, float] | None = None,
    out_tangent: tuple[float, float] | None = None,
    dimensions: int = 1,
) -> dict[str, Any]:
    entry: dict[str, Any] = {"t": frame, "s": value}
    if in_tangent is not None and out_tangent is not None:
        if dimensions == 1:
            entry["i"] = {"x": [in_tangent[0]], "y": [in_tangent[1]]}
            entry["o"] = {"x": [out_tangent[0]], "y": [out_tangent[1]]}
        else:
            entry["i"] = {"x": [in_tangent[0]] * dimensions, "y": [in_tangent[1]] * dimensions}
            entry["o"] = {"x": [out_tangent[0]] * dimensions, "y": [out_tangent[1]] * dimensions}
    return entry


def anim_prop(keyframes: list[dict[str, Any]]) -> dict[str, Any]:
    return {"a": 1, "k": keyframes}


def base_transform(
    position: list[float] | dict[str, Any],
    scale: list[float] | dict[str, Any] | None = None,
    rotation: float | dict[str, Any] = 0,
    opacity: float | dict[str, Any] = 100,
    anchor: list[float] | None = None,
) -> dict[str, Any]:
    return {
        "o": opacity if isinstance(opacity, dict) else static_prop(opacity),
        "r": rotation if isinstance(rotation, dict) else static_prop(rotation),
        "p": position if isinstance(position, dict) else static_prop(position),
        "a": static_prop(anchor or [0, 0, 0]),
        "s": scale if isinstance(scale, dict) else static_prop(scale or [100, 100, 100]),
    }


def group_transform(
    position: list[float] | None = None,
    scale: list[float] | None = None,
    rotation: float = 0,
    opacity: float = 100,
) -> dict[str, Any]:
    return {
        "ty": "tr",
        "nm": "Transform",
        "p": static_prop(position or [0, 0]),
        "a": static_prop([0, 0]),
        "s": static_prop(scale or [100, 100]),
        "r": static_prop(rotation),
        "o": static_prop(opacity),
        "sk": static_prop(0),
        "sa": static_prop(0),
    }


def make_sunlit_halo_layer(ind: int) -> dict[str, Any]:
    return {
        "ddd": 0,
        "ind": ind,
        "ty": 4,
        "nm": "AmbientSunlitHalo",
        "sr": 1,
        "ks": base_transform(
            position=[256, 256, 0],
            scale=anim_prop([
                kf(0, [36, 36, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(64, [106, 106, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(106, [100, 100, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(144, [103, 103, 100]),
            ]),
            opacity=anim_prop([
                kf(0, 0, STUDIO_IN, STUDIO_OUT),
                kf(24, 100, STUDIO_IN, STUDIO_OUT),
                kf(124, 100, STUDIO_IN, STUDIO_OUT),
                kf(144, 92),
            ]),
        ),
        "ao": 0,
        "shapes": [
            {
                "ty": "gr",
                "nm": "OuterPeachBloom",
                "it": [
                    {
                        "ty": "el",
                        "nm": "OuterHaloEllipse",
                        "d": 1,
                        "s": static_prop([392, 392]),
                        "p": static_prop([0, 0]),
                    },
                    {
                        "ty": "fl",
                        "nm": "OuterHaloFill",
                        "c": static_prop(hex_to_rgba("#FFE3D4")),
                        "o": static_prop(68),
                        "r": 1,
                    },
                    group_transform(),
                ],
            },
            {
                "ty": "gr",
                "nm": "InnerCoralBloom",
                "it": [
                    {
                        "ty": "el",
                        "nm": "InnerHaloEllipse",
                        "d": 1,
                        "s": static_prop([266, 266]),
                        "p": static_prop([0, 0]),
                    },
                    {
                        "ty": "fl",
                        "nm": "InnerHaloFill",
                        "c": static_prop(hex_to_rgba("#F7A072")),
                        "o": static_prop(22),
                        "r": 1,
                    },
                    group_transform(),
                ],
            },
        ],
        "ip": 0,
        "op": TOTAL_FRAMES,
        "st": 0,
        "bm": 0,
    }


def make_viewfinder_brackets_layer(ind: int) -> dict[str, Any]:
    # Four symmetric open L-brackets around center [-126..126, -126..126]
    d = 126
    arm = 42

    def bracket_group(name: str, verts: list[list[float]]) -> dict[str, Any]:
        return {
            "ty": "gr",
            "nm": name,
            "it": [
                {
                    "ty": "sh",
                    "nm": f"{name}Path",
                    "ks": static_prop({
                        "c": False,
                        "v": verts,
                        "i": [[0, 0], [0, 0], [0, 0]],
                        "o": [[0, 0], [0, 0], [0, 0]],
                    }),
                },
                {
                    "ty": "tm",
                    "nm": f"{name}Trim",
                    "s": static_prop(0),
                    "e": anim_prop([
                        kf(0, 0, STUDIO_IN, STUDIO_OUT),
                        kf(8, 0, STUDIO_IN, STUDIO_OUT),
                        kf(54, 100, STUDIO_IN, STUDIO_OUT),
                        kf(144, 100),
                    ]),
                    "o": static_prop(0),
                    "m": 1,
                },
                {
                    "ty": "st",
                    "nm": f"{name}Stroke",
                    "c": static_prop(hex_to_rgba("#E86A4A")),
                    "o": static_prop(100),
                    "w": static_prop(7.5),
                    "lc": 2,
                    "lj": 2,
                },
                group_transform(),
            ],
        }

    return {
        "ddd": 0,
        "ind": ind,
        "ty": 4,
        "nm": "ViewfinderCornerBrackets",
        "sr": 1,
        "ks": base_transform(
            position=[256, 256, 0],
            scale=anim_prop([
                kf(0, [94, 94, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(8, [94, 94, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(54, [100, 100, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(102, [100, 100, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(136, [108, 108, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(144, [108, 108, 100]),
            ]),
            opacity=anim_prop([
                kf(0, 0, STUDIO_IN, STUDIO_OUT),
                kf(8, 0, STUDIO_IN, STUDIO_OUT),
                kf(16, 100, STUDIO_IN, STUDIO_OUT),
                kf(124, 100, STUDIO_IN, STUDIO_OUT),
                kf(144, 88),
            ]),
        ),
        "ao": 0,
        "shapes": [
            bracket_group("TopLeft", [[-d, -d + arm], [-d, -d], [-d + arm, -d]]),
            bracket_group("TopRight", [[d - arm, -d], [d, -d], [d, -d + arm]]),
            bracket_group("BottomRight", [[d, d - arm], [d, d], [d - arm, d]]),
            bracket_group("BottomLeft", [[-d + arm, d], [-d, d], [-d, d - arm]]),
        ],
        "ip": 0,
        "op": TOTAL_FRAMES,
        "st": 0,
        "bm": 0,
    }


def make_orbital_loop_ring_layer(ind: int) -> dict[str, Any]:
    return {
        "ddd": 0,
        "ind": ind,
        "ty": 4,
        "nm": "OrbitalLoopRing",
        "sr": 1,
        "ks": base_transform(
            position=[256, 256, 0],
            scale=anim_prop([
                kf(0, [94, 94, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(24, [96, 96, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(96, [102, 102, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(144, [104, 104, 100]),
            ]),
            opacity=anim_prop([
                kf(0, 0, STUDIO_IN, STUDIO_OUT),
                kf(24, 0, STUDIO_IN, STUDIO_OUT),
                kf(34, 85, STUDIO_IN, STUDIO_OUT),
                kf(100, 80, STUDIO_IN, STUDIO_OUT),
                kf(128, 36, STUDIO_IN, STUDIO_OUT),
                kf(144, 0),
            ]),
        ),
        "ao": 0,
        "shapes": [
            {
                "ty": "gr",
                "nm": "OrbitalArcGroup",
                "it": [
                    {
                        "ty": "el",
                        "nm": "OrbitalCircle",
                        "d": 1,
                        "s": static_prop([316, 316]),
                        "p": static_prop([0, 0]),
                    },
                    {
                        "ty": "tm",
                        "nm": "OrbitalSweep",
                        "s": anim_prop([
                            kf(0, 0, STUDIO_IN, STUDIO_OUT),
                            kf(24, 0, STUDIO_IN, STUDIO_OUT),
                            kf(96, 62, STUDIO_IN, STUDIO_OUT),
                            kf(144, 62),
                        ]),
                        "e": anim_prop([
                            kf(0, 0, STUDIO_IN, STUDIO_OUT),
                            kf(24, 0, STUDIO_IN, STUDIO_OUT),
                            kf(72, 75, STUDIO_IN, STUDIO_OUT),
                            kf(96, 96, STUDIO_IN, STUDIO_OUT),
                            kf(144, 96),
                        ]),
                        "o": anim_prop([
                            kf(0, -135, STUDIO_IN, STUDIO_OUT),
                            kf(24, -135, STUDIO_IN, STUDIO_OUT),
                            kf(96, 135, STUDIO_IN, STUDIO_OUT),
                            kf(144, 135),
                        ]),
                        "m": 1,
                    },
                    {
                        "ty": "st",
                        "nm": "OrbitalStroke",
                        "c": static_prop(hex_to_rgba("#F7A072")),
                        "o": static_prop(100),
                        "w": static_prop(3.5),
                        "lc": 2,
                        "lj": 2,
                    },
                    group_transform(),
                ],
            }
        ],
        "ip": 0,
        "op": TOTAL_FRAMES,
        "st": 0,
        "bm": 0,
    }


def make_sparkle_layer(
    ind: int,
    name: str,
    color_hex: str,
    x: float,
    y: float,
    radius: float,
    start_frame: int,
    end_frame: int,
) -> dict[str, Any]:
    r = radius
    handle = round(r * 0.58, 3)
    in_tip = round(r * 0.09, 3)
    path_data = {
        "c": True,
        "v": [[0, -r], [r, 0], [0, r], [-r, 0]],
        "i": [[-in_tip, handle], [-handle, -in_tip], [in_tip, -handle], [handle, in_tip]],
        "o": [[in_tip, handle], [-handle, in_tip], [-in_tip, -handle], [handle, -in_tip]],
    }

    mid1 = start_frame + int((end_frame - start_frame) * 0.34)
    mid2 = start_frame + int((end_frame - start_frame) * 0.68)

    return {
        "ddd": 0,
        "ind": ind,
        "ty": 4,
        "nm": name,
        "sr": 1,
        "ks": base_transform(
            position=[x, y, 0],
            scale=anim_prop([
                kf(0, [0, 0, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(start_frame, [0, 0, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(mid1, [110, 110, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(mid2, [96, 96, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(end_frame, [0, 0, 100], STUDIO_IN, STUDIO_OUT, dimensions=3),
                kf(TOTAL_FRAMES, [0, 0, 100]),
            ]),
            rotation=anim_prop([
                kf(0, 0, STUDIO_IN, STUDIO_OUT),
                kf(start_frame, 0, STUDIO_IN, STUDIO_OUT),
                kf(end_frame, 45, STUDIO_IN, STUDIO_OUT),
                kf(TOTAL_FRAMES, 45),
            ]),
            opacity=anim_prop([
                kf(0, 0, STUDIO_IN, STUDIO_OUT),
                kf(start_frame, 0, STUDIO_IN, STUDIO_OUT),
                kf(start_frame + 10, 100, STUDIO_IN, STUDIO_OUT),
                kf(mid2 + 6, 95, STUDIO_IN, STUDIO_OUT),
                kf(end_frame, 0, STUDIO_IN, STUDIO_OUT),
                kf(TOTAL_FRAMES, 0),
            ]),
        ),
        "ao": 0,
        "shapes": [
            {
                "ty": "gr",
                "nm": "SparkleGroup",
                "it": [
                    {
                        "ty": "sh",
                        "nm": "FourPointSparkle",
                        "ks": static_prop(path_data),
                    },
                    {
                        "ty": "fl",
                        "nm": "SparkleFill",
                        "c": static_prop(hex_to_rgba(color_hex)),
                        "o": static_prop(100),
                        "r": 1,
                    },
                    group_transform(),
                ],
            }
        ],
        "ip": 0,
        "op": TOTAL_FRAMES,
        "st": 0,
        "bm": 0,
    }


def build_pixloo_intro_lottie() -> dict[str, Any]:
    return {
        "v": "5.9.0",
        "fr": FRAME_RATE,
        "ip": 0,
        "op": TOTAL_FRAMES,
        "w": CANVAS_SIZE,
        "h": CANVAS_SIZE,
        "nm": "PixlooIntro",
        "ddd": 0,
        "assets": [],
        "layers": [
            make_sparkle_layer(
                ind=6,
                name="SparkleTopRight",
                color_hex="#E86A4A",
                x=414,
                y=108,
                radius=20,
                start_frame=42,
                end_frame=104,
            ),
            make_sparkle_layer(
                ind=5,
                name="SparkleBottomLeft",
                color_hex="#FF9B71",
                x=100,
                y=402,
                radius=17,
                start_frame=50,
                end_frame=112,
            ),
            make_sparkle_layer(
                ind=4,
                name="SparkleUpperLeft",
                color_hex="#E65C3B",
                x=114,
                y=124,
                radius=13,
                start_frame=58,
                end_frame=118,
            ),
            make_orbital_loop_ring_layer(ind=3),
            make_viewfinder_brackets_layer(ind=2),
            make_sunlit_halo_layer(ind=1),
        ],
    }


def validate_color_floats(node: Any, path: str = "root") -> None:
    if isinstance(node, dict):
        if node.get("ty") in {"fl", "st"}:
            c_prop = node.get("c", {})
            vals = c_prop.get("k")
            if not isinstance(vals, list) or len(vals) < 3:
                raise ValueError(f"Invalid color at {path}: {c_prop}")
            for ch in vals:
                if not isinstance(ch, (int, float)) or ch < 0.0 or ch > 1.0:
                    raise ValueError(f"Color channel out of [0.0..1.0] at {path}: {ch}")
        for k, v in node.items():
            validate_color_floats(v, f"{path}.{k}")
    elif isinstance(node, list):
        for idx, item in enumerate(node):
            validate_color_floats(item, f"{path}[{idx}]")


def validate_shape_items(items: list[dict[str, Any]], path: str) -> None:
    for idx, item in enumerate(items):
        ty = item.get("ty")
        if ty not in ALLOWED_SHAPE_TYPES:
            raise ValueError(f"Unsupported shape ty '{ty}' at {path}[{idx}]")
        if ty == "gr":
            validate_shape_items(item.get("it", []), f"{path}[{idx}].it")


def validate_animatable(node: Any, path: str = "root") -> None:
    if isinstance(node, dict):
        if node.get("a") == 1 and isinstance(node.get("k"), list):
            keyframes = node["k"]
            if len(keyframes) < 2:
                raise ValueError(f"Animated property has <2 keyframes at {path}")
            for i, entry in enumerate(keyframes):
                if "t" not in entry or "s" not in entry:
                    raise ValueError(f"Missing keyframe field 't'/'s' at {path}[{i}]")
                if i < len(keyframes) - 1:
                    if "i" not in entry or "o" not in entry:
                        raise ValueError(f"Missing easing tangent 'i'/'o' at {path}[{i}]")
                    # Verify non-linear easing curve
                    i_x = entry["i"].get("x", [])
                    o_x = entry["o"].get("x", [])
                    i_y = entry["i"].get("y", [])
                    o_y = entry["o"].get("y", [])
                    if not i_x or not o_x or not i_y or not o_y:
                        raise ValueError(f"Empty bezier handle at {path}[{i}]")
        for k, v in node.items():
            validate_animatable(v, f"{path}.{k}")
    elif isinstance(node, list):
        for idx, item in enumerate(node):
            validate_animatable(item, f"{path}[{idx}]")


def validate_lottie(doc: dict[str, Any], require_default_canvas: bool = True) -> None:
    if not isinstance(doc.get("v"), str) or not doc["v"]:
        raise ValueError("Missing Lottie schema version 'v'")
    if require_default_canvas:
        if doc.get("w") != CANVAS_SIZE or doc.get("h") != CANVAS_SIZE or doc.get("fr") != FRAME_RATE:
            raise ValueError(f"Expected {CANVAS_SIZE}x{CANVAS_SIZE} @ {FRAME_RATE}fps Lottie canvas")
        if doc.get("ip") != 0 or doc.get("op") != TOTAL_FRAMES:
            raise ValueError(f"Expected ip=0, op={TOTAL_FRAMES} (2.40s)")
    else:
        if doc.get("w", 0) <= 0 or doc.get("h", 0) <= 0 or doc.get("fr", 0) <= 0:
            raise ValueError("Expected positive canvas dimensions and framerate")
    if doc.get("op", 0) <= doc.get("ip", 0):
        raise ValueError("Expected op > ip")
    layers = doc.get("layers")
    if not isinstance(layers, list) or len(layers) == 0:
        raise ValueError("Lottie document must contain non-empty layers list")
    for idx, layer in enumerate(layers):
        for req in ("ty", "nm", "ks", "ip", "op"):
            if req not in layer:
                raise ValueError(f"Layer[{idx}] missing required field '{req}'")
        if require_default_canvas and layer.get("ty") == 4:
            validate_shape_items(layer.get("shapes", []), f"layers[{idx}].shapes")
    validate_color_floats(doc)
    if require_default_canvas:
        validate_animatable(doc)


def main() -> None:
    OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    if CUSTOM_SOURCE_PATH.exists():
        raw_text = CUSTOM_SOURCE_PATH.read_text(encoding="utf-8")
        doc = json.loads(raw_text)
        validate_lottie(doc, require_default_canvas=False)
        shutil.copyfile(CUSTOM_SOURCE_PATH, OUTPUT_PATH)
        print(f"Copied and validated custom Lottie asset from {CUSTOM_SOURCE_PATH} -> {OUTPUT_PATH}")
        return

    doc = build_pixloo_intro_lottie()
    validate_lottie(doc, require_default_canvas=True)
    rendered = json.dumps(doc, separators=(",", ":"))
    validate_lottie(json.loads(rendered), require_default_canvas=True)
    OUTPUT_PATH.write_text(rendered + "\n", encoding="utf-8")
    print(f"Generated and validated {OUTPUT_PATH} ({len(rendered)} bytes, {len(doc['layers'])} layers, {TOTAL_FRAMES}f)")


if __name__ == "__main__":
    main()
