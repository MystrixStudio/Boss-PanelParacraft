#!/usr/bin/env python3
"""Rebuild the LittleRoom submarine GeckoLib/item assets from the retained source reference.

The source is a ModelEngine/Blockbench + MythicMobs pack. This script intentionally reuses the
project's already-vetted Blockbench 4.10 -> GeckoLib conversion functions so animation direction
semantics stay consistent with the rest of BossMystrix.
"""
from __future__ import annotations

import copy
import importlib.util
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
REF = ROOT / "reference" / "submarine"
OUT = ROOT / "src" / "main" / "resources" / "assets" / "bossmystrix"
CONVERTER_PATH = ROOT / "tools" / "hydra" / "convert_bbmodel.py"


def load_converter():
    spec = importlib.util.spec_from_file_location("bossmystrix_bbmodel_converter", CONVERTER_PATH)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Cannot import converter from {CONVERTER_PATH}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def shift_uv(value, du: float, dv: float):
    if isinstance(value, list) and len(value) >= 2:
        out = list(value)
        out[0] += du
        out[1] += dv
        return out
    if isinstance(value, dict):
        out = copy.deepcopy(value)
        if isinstance(out.get("uv"), list) and len(out["uv"]) >= 2:
            out["uv"][0] += du
            out["uv"][1] += dv
        return out
    return value


def remap_bone_uvs(geo: dict, bone_offsets: dict[str, tuple[float, float]]) -> dict:
    active = copy.deepcopy(geo)
    desc = active["minecraft:geometry"][0]["description"]
    desc["texture_width"] = 512
    desc["texture_height"] = 512
    for bone in active["minecraft:geometry"][0]["bones"]:
        offset = bone_offsets.get(bone.get("name"))
        if offset is None:
            continue
        du, dv = offset
        for cube in bone.get("cubes", []):
            uv = cube.get("uv")
            if isinstance(uv, list):
                cube["uv"] = shift_uv(uv, du, dv)
            elif isinstance(uv, dict):
                cube["uv"] = {face: shift_uv(face_uv, du, dv) for face, face_uv in uv.items()}
    return active






def inset_inverted_source_cubes(model: dict, epsilon: float = 0.08) -> dict:
    """Inset Blockbench cubes authored with reversed from/to bounds.

    LittleRoom's `cube inverted` exactly overlaps the normal cockpit shell. ModelEngine uses the
    reversed cube as an inward-facing surface, but GeckoLib's no-cull entity path can render both
    copies at the same depth and produce severe z-fighting from inside the cockpit. Keeping the
    reversed bounds while shrinking the cube by 0.08 model pixels preserves the intended inner
    shell and gives the depth buffer deterministic separation.
    """
    fixed = copy.deepcopy(model)
    for element in fixed.get("elements", []):
        fr = element.get("from")
        to = element.get("to")
        if not (isinstance(fr, list) and isinstance(to, list) and len(fr) == 3 and len(to) == 3):
            continue
        if not any(float(fr[i]) > float(to[i]) for i in range(3)):
            continue
        for axis in range(3):
            a = float(fr[axis])
            b = float(to[axis])
            if a > b:
                fr[axis] = a - epsilon
                to[axis] = b + epsilon
            elif a < b:
                fr[axis] = a + epsilon
                to[axis] = b - epsilon
        element["from"] = fr
        element["to"] = to
    return fixed

def nudge_interior_coplanar_planes(geo: dict, epsilon: float = 0.06) -> dict:
    """Move zero-thickness interior overlay planes a tiny amount toward the cabin center.

    The LittleRoom bbmodel intentionally layers several interior planes exactly on top of the
    body shell. ModelEngine tolerates those overlays, but GeckoLib's no-cull entity rendering can
    exhibit severe z-fighting when the first-person camera views them at a grazing angle. The
    displacement is only 0.06 model pixels (0.00375 blocks), visually imperceptible but enough to
    make depth ordering deterministic.
    """
    fixed = copy.deepcopy(geo)
    for geometry in fixed.get("minecraft:geometry", []):
        for bone in geometry.get("bones", []):
            if bone.get("name") != "interior_layer":
                continue
            pivot = bone.get("pivot", [0.0, 25.0, 0.0])
            for cube in bone.get("cubes", []):
                origin = list(cube.get("origin", [0.0, 0.0, 0.0]))
                size = cube.get("size", [0.0, 0.0, 0.0])
                changed = False
                for axis in range(3):
                    if abs(float(size[axis])) > 1e-9:
                        continue
                    # Move the overlay plane toward the interior-layer pivot/cabin center.
                    if origin[axis] < pivot[axis]:
                        origin[axis] += epsilon
                    elif origin[axis] > pivot[axis]:
                        origin[axis] -= epsilon
                    else:
                        origin[axis] += epsilon
                    changed = True
                if changed:
                    cube["origin"] = [round(float(v), 6) for v in origin]
    return fixed

def red_tint(image: Image.Image) -> Image.Image:
    image = image.convert("RGBA")
    r, _g, _b, a = image.split()
    zero = Image.new("L", image.size, 0)
    return Image.merge("RGBA", (r, zero, zero, a))


def build() -> None:
    conv = load_converter()
    model_path = REF / "lrd_submarine.bbmodel"
    model = json.loads(model_path.read_text(encoding="utf-8-sig"))
    model = inset_inverted_source_cubes(model)

    texture_path = OUT / "textures" / "entity" / "submarine.png"
    aw, ah, placements = conv.build_atlas(model, "lrd_submarine", texture_path)
    if (aw, ah) != (256, 256):
        raise RuntimeError(f"Unexpected submarine atlas size: {aw}x{ah}")

    geo = conv.convert_geometry(model, "submarine", aw, ah, placements)
    geo = nudge_interior_coplanar_planes(geo)
    conv.validate_geometry_uv(geo, "lrd_submarine")
    anim = conv.convert_animations(model, "submarine")

    # GeckoLib cannot reproduce ModelEngine's per-bone priority stack across independent
    # controllers without visible STOP/start snapping. Generate four runtime blend poses: the
    # p=20 steering animation keeps body/tail/yoke, while the p=15 vertical animation keeps
    # ownership of p_seat (the steering states do not animate that point). These are derived
    # mechanically from LittleRoom's authored tracks; no source keyframe is changed.
    animations = anim["animations"]
    for side in ("left", "right"):
        for vertical in ("ascend", "descend"):
            turn_name = f"animation.submarine.turn_{side}"
            vertical_name = f"animation.submarine.{vertical}"
            combined_name = f"animation.submarine.turn_{side}_{vertical}"
            combined = copy.deepcopy(animations[turn_name])
            combined.setdefault("bones", {})["p_seat"] = copy.deepcopy(
                animations[vertical_name]["bones"]["p_seat"]
            )
            animations[combined_name] = combined

    geo_path = OUT / "geo" / "entity" / "submarine.geo.json"
    anim_path = OUT / "animations" / "entity" / "submarine.animation.json"
    geo_path.parent.mkdir(parents=True, exist_ok=True)
    anim_path.parent.mkdir(parents=True, exist_ok=True)
    geo_path.write_text(json.dumps(geo, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    anim_path.write_text(json.dumps(anim, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # ModelEngine applies occupied-only tint/brightness to three bones. GeckoLib cannot assign
    # independent textures to individual bones in a plain GeoEntityRenderer, so a 2x2 atlas gives
    # each affected bone an isolated copy of the original UV space.
    base = Image.open(texture_path).convert("RGBA")
    active = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    active.alpha_composite(base, (0, 0))
    active.alpha_composite(red_tint(base), (256, 0))       # yoke -> ff0000 tint
    active.alpha_composite(red_tint(base), (0, 256))       # interior_layer -> ff0000 tint
    active.alpha_composite(base, (256, 256))               # lights -> original color
    active.save(OUT / "textures" / "entity" / "submarine_active.png")

    # GeckoLib 4.9.x rejects a fully transparent glowmask at runtime. The unoccupied
    # ModelEngine state is intentionally non-emissive, so keep the mask visually empty
    # while placing one opaque sentinel texel in atlas space that no submarine face uses.
    # (255, 255) is outside every generated face UV, including a conservative 1px margin.
    normal_glow = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    normal_glow.putpixel((255, 255), (255, 255, 255, 255))
    normal_glow.save(OUT / "textures" / "entity" / "submarine_glowmask.png")

    active_glow = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    active_glow.alpha_composite(red_tint(base), (256, 0))
    active_glow.alpha_composite(red_tint(base), (0, 256))
    active_glow.alpha_composite(base, (256, 256))
    active_glow.save(OUT / "textures" / "entity" / "submarine_active_glowmask.png")

    active_geo = remap_bone_uvs(geo, {
        "yoke": (256, 0),
        "interior_layer": (0, 256),
        "lights": (256, 256),
    })
    active_geo_path = OUT / "geo" / "entity" / "submarine_active.geo.json"
    active_geo_path.write_text(json.dumps(active_geo, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    capsule_index = next(
        (i for i, tex in enumerate(model.get("textures", [])) if tex.get("name") == "lrd_submarine_capsule.png"),
        None,
    )
    if capsule_index is None:
        raise RuntimeError("Embedded capsule texture was not found")
    capsule = conv.decode_texture(model["textures"][capsule_index])
    capsule_path = OUT / "textures" / "item" / "submarine_capsule.png"
    capsule_path.parent.mkdir(parents=True, exist_ok=True)
    capsule.save(capsule_path)

    source_item_model = json.loads((REF / "source_config" / "submarine_capsule.source.json").read_text(encoding="utf-8-sig"))
    source_item_model["textures"] = {
        key: "bossmystrix:item/submarine_capsule" for key in source_item_model.get("textures", {})
    }
    item_model_path = OUT / "models" / "item" / "submarine_capsule.json"
    item_model_path.parent.mkdir(parents=True, exist_ok=True)
    item_model_path.write_text(json.dumps(source_item_model, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print(f"geometry cubes={sum(len(b.get('cubes', [])) for b in geo['minecraft:geometry'][0]['bones'])}")
    print(f"animations={len(anim['animations'])}")
    print("submarine assets rebuilt successfully")


if __name__ == "__main__":
    build()
