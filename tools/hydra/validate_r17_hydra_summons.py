#!/usr/bin/env python3
"""Static regression contract for the R17 Tower Skeleton reinforcement system."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main"
ASSETS = SRC / "resources/assets/bossmystrix"
REF = ROOT / "reference/hydra/summons"

errors: list[str] = []
passed: list[str] = []


def require(ok: bool, message: str) -> None:
    (passed if ok else errors).append(message)


def text(path: Path) -> str:
    return path.read_text(encoding="utf-8-sig")


boot = text(SRC / "java/com/bossmystrix/hydra/HydraBootstrap.java")
entities = text(SRC / "java/com/bossmystrix/hydra/registry/ModEntities.java")
sounds_java = text(SRC / "java/com/bossmystrix/hydra/registry/ModSounds.java")
combat = text(SRC / "java/com/bossmystrix/hydra/combat/HydraCombatController.java")
minion = text(SRC / "java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java")
hole = text(SRC / "java/com/bossmystrix/hydra/entity/HydraSummonHoleEntity.java")
client = text(ROOT / "src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java")
source_mobs = text(REF / "tower_skeleton_mobs_original.yml")
source_skills = text(REF / "tower_skeleton_skills_original.yml")

require('HYDRA_PORT_REVISION = "R17"' in boot, "current Hydra revision is R17")
require('TOWER_SKELETON_MINION:' in source_mobs, "supplied source contains Tower Skeleton minion mob")
require('TOWER_SKELETON_SPAWNER_HOLE:' in source_mobs, "supplied source contains summon-hole mob")
require('summon{t=TOWER_SKELETON_MINION;delay=<random.30to60>}' in source_mobs,
        "source summon hole uses randomized 30-60 tick minion emergence")
require('summon{t=TOWER_SKELETON_SPAWNER_HOLE;delay=25} @ring{r=12;p=6}' in source_skills,
        "source boss summons six holes on a radius-12 ring")

for asset in [
    "geo/entity/hydra_summon_minion.geo.json",
    "animations/entity/hydra_summon_minion.animation.json",
    "textures/entity/hydra_summon_minion.png",
    "textures/entity/hydra_summon_minion_glowmask.png",
    "geo/entity/hydra_summon_hole.geo.json",
    "animations/entity/hydra_summon_hole.animation.json",
    "textures/entity/hydra_summon_hole.png",
    "textures/entity/hydra_summon_hole_glowmask.png",
    "sounds/tower_skeleton_summoning_chant.ogg",
]:
    require((ASSETS / asset).is_file(), f"asset exists: {asset}")

minion_anim = json.loads(text(ASSETS / "animations/entity/hydra_summon_minion.animation.json"))["animations"]
for name in ("spawn", "idle", "walk", "attack_1", "in_air", "land"):
    require(f"animation.hydra_summon_minion.{name}" in minion_anim, f"minion animation exported: {name}")
hole_anim = json.loads(text(ASSETS / "animations/entity/hydra_summon_hole.animation.json"))["animations"]
require("animation.hydra_summon_hole.spawn" in hole_anim, "summon-hole 5s spawn animation exported")

# Ensure generated PNGs are decodable and glow masks exactly match atlas dimensions.
for base in ("hydra_summon_minion", "hydra_summon_hole"):
    image = Image.open(ASSETS / f"textures/entity/{base}.png")
    glow = Image.open(ASSETS / f"textures/entity/{base}_glowmask.png")
    require(image.size == glow.size, f"{base} glowmask dimensions match atlas: {image.size}")

require("HYDRA_SUMMON_HOLE" in entities and 'hydra_summon_hole' in entities,
        "summon-hole entity type registered")
require("HYDRA_SUMMON_MINION" in entities and 'hydra_summon_minion' in entities,
        "summon-minion entity type registered")
require("HydraSummonMinionEntity.createAttributes()" in entities, "minion attributes registered")
require("HydraSummonHoleRenderer" in client and "HydraSummonMinionRenderer" in client,
        "client renderers registered for both summon entities")

for snippet, label in [
    ("MAX_HEALTH, 16.0", "minion max health 16"),
    ("ATTACK_DAMAGE, 3.5", "minion attack damage 3.5"),
    ("MOVEMENT_SPEED, 0.34", "minion movement speed 0.34"),
    ("FOLLOW_RANGE, 48.0", "minion follow range 48"),
    ("KNOCKBACK_RESISTANCE, 0.65", "minion knockback resistance bounded"),
    ("SPAWN_LOCK_TICKS = 40", "source-like two-second spawn movement lock"),
    ("MAX_LIFETIME_TICKS = 20 * 60", "minion has 60-second hard lifetime"),
    ("owner == null || !owner.isAlive()", "minion self-cleans when Hydra owner disappears/dies"),
    ("triggerAnim(\"main\", \"attack\")", "melee hit triggers authored attack animation"),
    ("PreventOtherDrops", "minion drops are suppressed"),
]:
    require(snippet in minion, label)

for snippet, label in [
    ("LIFETIME_TICKS = 100", "summon hole lifetime matches source 100 ticks"),
    ("MIN_SPAWN_DELAY = 30", "summon-hole minimum emergence delay 30 ticks"),
    ("MAX_SPAWN_DELAY = 60", "summon-hole maximum emergence delay 60 ticks"),
    ("new HydraSummonMinionEntity", "summon hole creates native minion entity"),
    ("ParticleTypes.SOUL", "summon hole emits soul particles"),
]:
    require(snippet in hole, label)

for snippet, label in [
    ("SUMMON_FIRST_DELAY_TICKS = 200", "first reinforcement wave after 10 seconds"),
    ("SUMMON_INTERVAL_TICKS = 480", "reinforcement cadence is 24 seconds"),
    ("SUMMON_RING_MIN_RADIUS = 10.0", "summon ring minimum radius 10"),
    ("SUMMON_RING_MAX_RADIUS = 14.0", "summon ring maximum radius 14"),
    ("Mth.clamp(3 + participants + phaseBonus, 4, 8)", "wave scales with players/health and caps at 8 holes"),
    ("Mth.clamp(6 + participants * 2 + phaseBonus * 2, 8, 16)", "active minion cap scales and never exceeds 16"),
    ("globalCooldown = Math.max(globalCooldown, 40)", "Hydra gets readable two-second summon cast window"),
    ("ModSounds.SUMMON_CHANT", "summon wave plays supplied chant"),
    ("HydraSummonHoleEntity.MIN_SPAWN_DELAY", "wave delegates randomized emergence timing to holes"),
]:
    require(snippet in combat, label)

sounds = json.loads(text(ASSETS / "sounds.json"))
require(sounds.get("hydra.summon_chant", {}).get("sounds") == ["bossmystrix:tower_skeleton_summoning_chant"],
        "summoning chant sound event registered in sounds.json")
require('SUMMON_CHANT = register("hydra.summon_chant")' in sounds_java,
        "summoning chant SoundEvent registered in Java")

# Byte identity: R17 must use the sound provided by the supplied Tower Skeleton pack, not a re-encode.
def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()

source_sound = Path("/mnt/data/tower_skel/LITTLEROOM_TowerSkeleton_v1_0/resourcepack (custom items and sounds)/assets/littleroom_towerskeleton/sounds/summoning_chant.ogg")
if source_sound.exists():
    require(sha(source_sound) == sha(ASSETS / "sounds/tower_skeleton_summoning_chant.ogg"),
            "summoning_chant.ogg copied byte-for-byte from supplied pack")

if errors:
    print("R17 Hydra summons validation: FAIL")
    for item in passed: print("PASS -", item)
    for item in errors: print("FAIL -", item)
    raise SystemExit(1)

print("R17 Hydra summons validation: PASS")
for item in passed: print("PASS -", item)
