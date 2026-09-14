#!/usr/bin/env python3
"""Convert the user-supplied LittleRoom Archivist Candle Warrior to BossMystrix GeckoLib assets.

Only the summon model is used. The resulting texture is intentionally recolored to the Hydra's
infected-purple palette and a restrained glowmask is generated for the original bright/sigil areas.
"""
from __future__ import annotations

import colorsys
import json
from pathlib import Path
from PIL import Image

import convert_bbmodel as bb

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "reference/hydra/summons/archivist_candlewarrior.bbmodel"
ASSETS = ROOT / "src/main/resources/assets/bossmystrix"
IDENTIFIER = "hydra_candle_warrior"


def recolor_infected_purple(path: Path) -> None:
    image = Image.open(path).convert("RGBA")
    out = Image.new("RGBA", image.size, (0, 0, 0, 0))
    glow = Image.new("RGBA", image.size, (0, 0, 0, 0))

    src = image.load()
    dst = out.load()
    glw = glow.load()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = src[x, y]
            if a == 0:
                continue

            # Keep the source value/detail but collapse hue into an infected violet range.
            h, s, v = colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)
            # Brighter source pixels become hotter magenta-violet; dark material remains deep purple.
            target_h = 0.765 + min(0.055, max(0.0, v - 0.45) * 0.08)
            target_s = min(1.0, 0.74 + s * 0.24)
            target_v = min(1.0, 0.15 + v * 0.94)
            nr, ng, nb = colorsys.hsv_to_rgb(target_h % 1.0, target_s, target_v)
            rr, gg, bbv = int(nr * 255), int(ng * 255), int(nb * 255)
            dst[x, y] = (rr, gg, bbv, a)

            # Preserve the source pack's luminous sigil/candle identity without making every pixel fullbright.
            if v > 0.42 and (s > 0.25 or v > 0.72):
                strength = min(1.0, max(0.0, (v - 0.36) / 0.64))
                ga = int(a * (0.42 + strength * 0.58))
                glw[x, y] = (
                    min(255, int(rr * 1.10 + 22)),
                    min(255, int(gg * 1.05 + 4)),
                    min(255, int(bbv * 1.13 + 18)),
                    ga,
                )

    out.save(path)
    glow.save(path.with_name(path.stem + "_glowmask.png"))


def main() -> None:
    model = json.loads(SOURCE.read_text(encoding="utf-8-sig"))
    texture = ASSETS / "textures/entity/hydra_candle_warrior.png"
    aw, ah, placements = bb.build_atlas(model, "archivist_candlewarrior", texture)
    geometry = bb.convert_geometry(model, IDENTIFIER, aw, ah, placements)
    bb.validate_geometry_uv(geometry, "archivist_candlewarrior")
    animation = bb.convert_animations(model, IDENTIFIER)

    geo_path = ASSETS / "geo/entity/hydra_candle_warrior.geo.json"
    anim_path = ASSETS / "animations/entity/hydra_candle_warrior.animation.json"
    geo_path.parent.mkdir(parents=True, exist_ok=True)
    anim_path.parent.mkdir(parents=True, exist_ok=True)
    geo_path.write_text(json.dumps(geometry, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    anim_path.write_text(json.dumps(animation, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    recolor_infected_purple(texture)

    names = sorted(animation.get("animations", {}).keys())
    print(f"Candle Warrior: atlas={aw}x{ah}, bones={len(geometry['minecraft:geometry'][0]['bones'])}, animations={len(names)}")
    print("Animations:", ", ".join(names))
    print("Wrote infected-purple texture + glowmask")


if __name__ == "__main__":
    main()
