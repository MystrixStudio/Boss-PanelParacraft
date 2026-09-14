#!/usr/bin/env python3
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[2]
ASSET = ROOT / "src/main/resources/assets/bossmystrix"


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def main():
    boot_path = ROOT / "src/main/java/com/bossmystrix/hydra/HydraBootstrap.java"
    combat_path = ROOT / "src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java"
    hydra_path = ROOT / "src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java"
    slash_path = ROOT / "src/main/java/com/bossmystrix/hydra/entity/HydraPlayerSlashFxEntity.java"
    sounds_java_path = ROOT / "src/main/java/com/bossmystrix/hydra/registry/ModSounds.java"
    sounds_json_path = ASSET / "sounds.json"
    sound_file = ASSET / "sounds/magic_ground2.ogg"
    anim_path = ASSET / "animations/entity/hydra_player_slash_fx.animation.json"
    converter_path = ROOT / "tools/hydra/convert_player_slash_fx.py"

    for path in (boot_path, combat_path, hydra_path, slash_path, sounds_java_path,
                 sounds_json_path, sound_file, anim_path, converter_path):
        require(path.exists(), f"Missing R16 file: {path.relative_to(ROOT)}")

    boot = boot_path.read_text(encoding="utf-8")
    combat = combat_path.read_text(encoding="utf-8")
    hydra = hydra_path.read_text(encoding="utf-8")
    slash = slash_path.read_text(encoding="utf-8")
    sounds_java = sounds_java_path.read_text(encoding="utf-8")
    converter = converter_path.read_text(encoding="utf-8")

    require('HYDRA_PORT_REVISION = "R17"' in boot, "Hydra revision must be R17 while retaining R16 behavior")

    # Leap: exact 20-block apex between authored takeoff/landing ticks.
    require(re.search(r"LEAP_TAKEOFF_TICK\s*=\s*20\s*;", combat), "Leap takeoff must remain tick 20")
    require(re.search(r"LEAP_LAND_TICK\s*=\s*40\s*;", combat), "Leap landing must remain tick 40")
    require(re.search(r"LEAP_APEX_HEIGHT\s*=\s*20\.0\s*;", combat), "Leap apex must be exactly 20 blocks")
    require("4.0 * LEAP_APEX_HEIGHT * t * (1.0 - t)" in combat, "Parabolic 20-block leap trajectory missing")
    require("hydra.setPos(hydra.getX(), leapBaseY + height, hydra.getZ());" in combat,
            "Leap must move the actual Hydra entity vertically")
    require("hydra.setDeltaMovement(Vec3.ZERO);" in combat, "Leap must neutralize forced downward velocity")
    require("public boolean causeFallDamage" in hydra and "return false;" in hydra[hydra.index("public boolean causeFallDamage"):hydra.index("public boolean hurt")],
            "Hydra must be immune to fall damage")

    # Fast pressure FX: 2.5x visual speed and ~0.65 s reaction window.
    anim = json.loads(anim_path.read_text(encoding="utf-8"))
    spawn = anim["animations"]["animation.hydra_player_slash_fx.spawn"]
    require(abs(float(spawn["animation_length"]) - 1.0) < 1e-6, "Fast slash animation must last 1.0 s")
    require("0.61667" in spawn["bones"]["hexadecagon"]["scale"], "Accelerated warning collapse keyframe missing")
    require(re.search(r"DAMAGE_START_TICK\s*=\s*13\s*;", slash), "Damage must begin at tick 13 (~0.65 s)")
    require(re.search(r"DAMAGE_END_TICK\s*=\s*18\s*;", slash), "Damage end tick must be 18")
    require(re.search(r"LIFETIME_TICKS\s*=\s*20\s*;", slash), "Fast FX lifetime must be 20 ticks")
    require(re.search(r"DAMAGE_INTERVAL_TICKS\s*=\s*5\s*;", slash), "Fast FX pulses must be 5 ticks apart")
    require("R16_SPEED_MULTIPLIER = 2.5" in converter, "Converter must preserve R16 2.5x speed on regeneration")

    # User-supplied warning audio wired as a proper sound event.
    data = sound_file.read_bytes()
    require(len(data) > 1000 and data[:4] == b"OggS", "magic_ground2.ogg is missing/invalid")
    sounds = json.loads(sounds_json_path.read_text(encoding="utf-8"))
    require(sounds.get("hydra.player_slash_warning", {}).get("sounds") == ["bossmystrix:magic_ground2"],
            "player slash warning sound event must point to magic_ground2.ogg")
    require('PLAYER_SLASH_WARNING = register("hydra.player_slash_warning")' in sounds_java,
            "ModSounds PLAYER_SLASH_WARNING registration missing")
    require("ModSounds.PLAYER_SLASH_WARNING" in combat and "level.playSound(null, slash.getX(), slash.getY(), slash.getZ()" in combat,
            "Fast pressure marker must play magic_ground2 warning at spawn position")

    print("R16 leap + fast pressure validation: PASS")
    print("- leap-turn takeoff tick 20 -> 20-block apex -> landing tick 40")
    print("- actual entity Y is scripted with a parabola; X/Z stay fixed")
    print("- Hydra fall damage is disabled")
    print("- player slash FX runs 2.5x faster (1.0 s total)")
    print("- lethal 3x3 window starts at tick 13 (~0.65 s reaction)")
    print("- supplied magic_ground2.ogg is registered and played at each marker")


if __name__ == "__main__":
    main()
