#!/usr/bin/env python3
"""Convert the supplied LittleRoom Tower Skeleton minion + summon-hole models for Hydra R17."""
import json
from pathlib import Path
from PIL import Image

from convert_bbmodel import build_atlas, convert_animations, convert_geometry, decode_texture, validate_geometry_uv

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "reference/hydra/summons"
OUT = ROOT / "src/main/resources/assets/bossmystrix"


def write_asset(source_name: str, identifier: str, asset_name: str, glow_mode: str) -> None:
    model = json.loads((SRC / f"{source_name}.bbmodel").read_text(encoding="utf-8-sig"))
    texture_path = OUT / "textures/entity" / f"{asset_name}.png"
    aw, ah, placements = build_atlas(model, source_name, texture_path)

    geometry = convert_geometry(model, identifier, aw, ah, placements)
    validate_geometry_uv(geometry, source_name)
    animation = convert_animations(model, identifier)

    geometry_path = OUT / "geo/entity" / f"{asset_name}.geo.json"
    animation_path = OUT / "animations/entity" / f"{asset_name}.animation.json"
    geometry_path.parent.mkdir(parents=True, exist_ok=True)
    animation_path.parent.mkdir(parents=True, exist_ok=True)
    geometry_path.write_text(json.dumps(geometry, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    animation_path.write_text(json.dumps(animation, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    glow_path = texture_path.with_name(texture_path.stem + "_glowmask.png")
    if glow_mode == "minion_emissive":
        # The source ModelEngine blueprint keeps the emissive sheet as texture index 1 while
        # all visible cubes reference texture index 0. Align that glow sheet over the base atlas.
        glow = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
        base_pos = placements.get(0)
        if base_pos is not None and len(model.get("textures", [])) > 1:
            glow.alpha_composite(decode_texture(model["textures"][1]), base_pos)
        glow.save(glow_path)
    elif glow_mode == "fullbright":
        # Original TOWER_SKELETON_SPAWNER_HOLE applies brightness 15 to the entire model.
        # AutoGlowingGeoLayer on an atlas-identical mask recreates that strong supernatural glow.
        Image.open(texture_path).convert("RGBA").save(glow_path)

    print(
        f"{source_name}: atlas={aw}x{ah}, bones={len(geometry['minecraft:geometry'][0]['bones'])}, "
        f"animations={len(animation['animations'])}, glow={glow_mode}"
    )


def main() -> None:
    write_asset("tower_skeleton_minion", "hydra_summon_minion", "hydra_summon_minion", "minion_emissive")
    write_asset("tower_skeleton_summon_hole", "hydra_summon_hole", "hydra_summon_hole", "fullbright")


if __name__ == "__main__":
    main()
