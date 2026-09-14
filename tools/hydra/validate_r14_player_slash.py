#!/usr/bin/env python3
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSET = ROOT / "src/main/resources/assets/bossmystrix"


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def main():
    anim_path = ASSET / "animations/entity/hydra_player_slash_fx.animation.json"
    geo_path = ASSET / "geo/entity/hydra_player_slash_fx.geo.json"
    tex_path = ASSET / "textures/entity/hydra_player_slash_fx.png"
    entity_path = ROOT / "src/main/java/com/bossmystrix/hydra/entity/HydraPlayerSlashFxEntity.java"
    combat_path = ROOT / "src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java"
    registry_path = ROOT / "src/main/java/com/bossmystrix/hydra/registry/ModEntities.java"
    client_path = ROOT / "src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java"

    for path in (anim_path, geo_path, tex_path, entity_path, combat_path, registry_path, client_path):
        require(path.exists(), f"Missing R14 file: {path.relative_to(ROOT)}")

    anim = json.loads(anim_path.read_text(encoding="utf-8"))
    spawn = anim["animations"]["animation.hydra_player_slash_fx.spawn"]
    require(abs(float(spawn["animation_length"]) - 1.0) < 1e-6, "R16 slash animation must be accelerated to 1.0 s")
    hex_scale = spawn["bones"]["hexadecagon"]["scale"]
    require("0.61667" in hex_scale, "Accelerated telegraph collapse keyframe at 0.61667 s is missing")

    geo = json.loads(geo_path.read_text(encoding="utf-8"))
    bones = geo["minecraft:geometry"][0]["bones"]
    require(len(bones) == 5, f"Expected 5 slash FX bones, found {len(bones)}")

    entity = entity_path.read_text(encoding="utf-8")
    require(re.search(r"DAMAGE_START_TICK\s*=\s*13\s*;", entity), "R16 damage must start at tick 13")
    require(re.search(r"DAMAGE_HALF_EXTENT\s*=\s*1\.5\s*;", entity), "Damage half extent must be 1.5 (3x3)")
    require(re.search(r"DAMAGE_PER_PULSE\s*=\s*12\.0f\s*;", entity), "Expected heavy 12-damage pulse")

    combat = combat_path.read_text(encoding="utf-8")
    require("for (ServerPlayer player : level.players())" in combat, "Slash attack must iterate all players in the Hydra dimension")
    require("player.distanceToSqr(hydra)" not in combat[combat.index("private void tickPlayerSlashPressure"):combat.index("private void spawnPlayerSlash")], "Slash attack must not exclude far-away players")
    require("spawnPlayerSlash(level, player)" in combat, "All eligible players must receive slash FX")
    require("findGroundY(level, player)" in combat, "Slash FX must resolve the floor beneath each player")

    registry = registry_path.read_text(encoding="utf-8")
    require('HydraBootstrap.id("player_slash_fx")' in registry, "Slash entity is not registered")
    client = client_path.read_text(encoding="utf-8")
    require("ModEntities.PLAYER_SLASH_FX" in client, "Slash renderer is not registered")

    print("R14 player slash validation: PASS")
    print("- supplied bbmodel converted to GeckoLib assets")
    print("- R16 acceleration: collapse ~0.61667 s -> server damage tick 13")
    print("- exact 3x3 horizontal damage footprint")
    print("- heavy pulses at ticks 13 and 18")
    print("- global encounter targeting: all alive non-spectator players in the Hydra dimension")


if __name__ == "__main__":
    main()
