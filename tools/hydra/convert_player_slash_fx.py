#!/usr/bin/env python3
"""Convert the R14 player slash FX bbmodel without regenerating Hydra core assets."""
import json
from pathlib import Path

from convert_bbmodel import build_atlas, convert_animations, convert_geometry, validate_geometry_uv

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "reference/hydra/thearchivist_slash_fx.bbmodel"
OUT = ROOT / "src/main/resources/assets/bossmystrix"
IDENTIFIER = "hydra_player_slash_fx"
ASSET_REL = "entity/hydra_player_slash_fx"
R16_SPEED_MULTIPLIER = 2.5


def _format_time(value: float) -> str:
    text = f"{value:.5f}".rstrip("0").rstrip(".")
    return text or "0"


def _scale_keyframe_times(value, speed: float):
    """Scale numeric JSON object keys used as animation timestamps."""
    if isinstance(value, dict):
        scaled = {}
        for key, child in value.items():
            new_key = key
            try:
                new_key = _format_time(float(key) / speed)
            except (TypeError, ValueError):
                pass
            scaled[new_key] = _scale_keyframe_times(child, speed)
        return scaled
    if isinstance(value, list):
        return [_scale_keyframe_times(child, speed) for child in value]
    return value


def accelerate_animation(animation, speed: float):
    """R16 keeps the authored pose sequence but compresses all timing by 2.5x."""
    for entry in animation.get("animations", {}).values():
        if "animation_length" in entry:
            entry["animation_length"] = float(entry["animation_length"]) / speed
        if "bones" in entry:
            entry["bones"] = _scale_keyframe_times(entry["bones"], speed)
    return animation


def main():
    model = json.loads(SOURCE.read_text(encoding="utf-8-sig"))
    texture_path = OUT / "textures" / f"{ASSET_REL}.png"
    atlas_w, atlas_h, placements = build_atlas(model, "thearchivist_slash_fx", texture_path)

    geometry = convert_geometry(model, IDENTIFIER, atlas_w, atlas_h, placements)
    validate_geometry_uv(geometry, "thearchivist_slash_fx")
    animation = accelerate_animation(convert_animations(model, IDENTIFIER), R16_SPEED_MULTIPLIER)

    geometry_path = OUT / "geo" / f"{ASSET_REL}.geo.json"
    animation_path = OUT / "animations" / f"{ASSET_REL}.animation.json"
    geometry_path.parent.mkdir(parents=True, exist_ok=True)
    animation_path.parent.mkdir(parents=True, exist_ok=True)
    geometry_path.write_text(json.dumps(geometry, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    animation_path.write_text(json.dumps(animation, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print(
        f"thearchivist_slash_fx: atlas {atlas_w}x{atlas_h}, "
        f"bones={len(geometry['minecraft:geometry'][0]['bones'])}, "
        f"animations={len(animation['animations'])}"
    )


if __name__ == "__main__":
    main()
