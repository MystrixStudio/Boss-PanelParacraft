#!/usr/bin/env python3
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
actions = read('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

def balanced(text):
    bal = 0
    min_bal = 0
    for ch in text:
        if ch == '{': bal += 1
        elif ch == '}': bal -= 1
        min_bal = min(min_bal, bal)
    return bal == 0 and min_bal >= 0

checks = {
    'revision R24': 'HYDRA_PORT_REVISION = "R24"' in bootstrap,
    'landing wave max radius 32': 'LANDING_WAVE_MAX_RADIUS = 32.0' in combat,
    'landing wave speed 1.15': 'LANDING_WAVE_SPEED = 1.15' in combat,
    'landing wave thickness 1.60': 'LANDING_WAVE_THICKNESS = 1.60' in combat,
    'landing wave damage 12': 'LANDING_WAVE_DAMAGE = 12.0f' in combat,
    'landing wave knockback 2.20': 'LANDING_WAVE_KNOCKBACK = 2.20' in combat,
    'jump dodge threshold': 'LANDING_WAVE_DODGE_HEIGHT = 1.15' in combat and 'feetAboveGround > LANDING_WAVE_DODGE_HEIGHT' in combat,
    'wave starts at leap landing tick': 'bodyTick == LEAP_LAND_TICK' in combat and 'startLandingShockwave(level, hydra.position(), "leap_land@40")' in combat,
    'damage follows moving radius': 'wave.radius = wave.age * LANDING_WAVE_SPEED' in combat and 'horizontalSq < innerSq || horizontalSq > outerSq' in combat,
    'one hit per player': 'wave.hitPlayers.contains(player.getUUID())' in combat and 'wave.hitPlayers.add(player.getUUID())' in combat,
    'player-only server damage': 'for (ServerPlayer player : level.players())' in combat and 'player.hurt(level.damageSources().mobAttack(hydra), LANDING_WAVE_DAMAGE)' in combat,
    'outward knockback': 'away.x * LANDING_WAVE_KNOCKBACK' in combat and 'player.setDeltaMovement' in combat,
    'cyan visual band': 'LANDING_WAVE_CYAN' in combat,
    'purple infected visual band': 'LANDING_WAVE_PURPLE' in combat and 'ParticleTypes.DRAGON_BREATH' in combat,
    'white impact visual band': 'ParticleTypes.POOF' in combat and 'ParticleTypes.CLOUD' in combat,
    'visual throttled': 'LANDING_WAVE_VISUAL_INTERVAL = 2' in combat and 'points = Mth.clamp' in combat and ', 20, 72)' in combat,
    'manual admin WAVE action id 17': 'LANDING_WAVE(17)' in actions,
    'admin dispatcher handles wave': 'case LANDING_WAVE -> combat.adminForceLandingWave(serverLevel);' in entity,
    'admin wave method exists': 'public boolean adminForceLandingWave(ServerLevel level)' in combat,
    'panel exposes WAVE button': '"WAVE", HydraControlAction.LANDING_WAVE' in screen,
    'panel remains compact 220x118': 'PANEL_WIDTH = 220' in screen and 'PANEL_HEIGHT = 118' in screen,
    'panel no-blur override retained': re.search(r'public void renderBackground\([^)]*\)\s*\{\s*//', screen, re.S) is not None,
    'R23 no culling retained': 'this.noCulling = true;' in entity and 'shouldRenderAtSqrDistance' in entity,
    'R18 save visibility retained': 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion,
    'R20 ServerLevel binding retained': 'level() instanceof ServerLevel serverLevel' in minion,
    'reset clears landing wave': 'landingShockwave = null;' in combat,
    'combat braces balanced': balanced(combat),
    'entity braces balanced': balanced(entity),
    'screen braces balanced': balanced(screen),
    'actions braces balanced': balanced(actions),
}

failed = []
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
    if not ok:
        failed.append(name)

# Numerical sanity check: the ring should complete in roughly 30 ticks, not linger for seconds.
max_radius = 32.0
speed = 1.15
thickness = 1.60
completion_ticks = int((max_radius + thickness) / speed) + 1
num_ok = 29 <= completion_ticks <= 31
print(('PASS' if num_ok else 'FAIL') + f' - numerical duration sanity ({completion_ticks} ticks)')
if not num_ok:
    failed.append('numerical duration sanity')

if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R24 landing-shockwave contract validated ({len(checks)+1} checks).')
