#!/usr/bin/env python3
from pathlib import Path

root = Path(__file__).resolve().parents[2]

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

def balanced(text):
    bal = 0
    low = 0
    for ch in text:
        if ch == '{': bal += 1
        elif ch == '}': bal -= 1
        low = min(low, bal)
    return bal == 0 and low >= 0

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

checks = {
    'revision R27': 'HYDRA_PORT_REVISION = "R27"' in bootstrap,
    'SoundEvents import': 'import net.minecraft.sounds.SoundEvents;' in combat,
    '48 block max radius': 'LANDING_WAVE_MAX_RADIUS = 48.0' in combat,
    'expanded speed 1.25': 'LANDING_WAVE_SPEED = 1.25' in combat,
    'initial explosion power 8.5': 'LANDING_WAVE_INITIAL_POWER = 8.5' in combat,
    'larger node power 3.45': 'LANDING_WAVE_NODE_POWER = 3.45' in combat,
    '8 macro burst points': 'LANDING_WAVE_MACRO_BURST_POINTS = 8' in combat,
    'macro power 5.25': 'LANDING_WAVE_MACRO_POWER = 5.25' in combat,
    'macro step 7.0': 'LANDING_WAVE_MACRO_BURST_STEP = 7.0' in combat,
    'ring density max 30': 'Mth.clamp((int)Math.ceil(radius * 0.68), 14, 30)' in combat,
    'sound method exists': 'private void playLandingExplosionSound(ServerLevel level, Vec3 center)' in combat,
    'sound called at start': 'playLandingExplosionSound(level, center);' in combat,
    'heavy explosion layer': 'SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 9.0f, 0.62f' in combat,
    'bright explosion layer': 'SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 6.5f, 0.88f' in combat,
    'rolling macro boom': 'SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.5f, boomPitch' in combat,
    'enhanced explosion retained': 'spawnPurpleEnhancedExplosion(level, center.x, center.y, center.z' in combat,
    'moving front retained': 'wave.radius = wave.age * LANDING_WAVE_SPEED' in combat,
    'damage 12 retained': 'LANDING_WAVE_DAMAGE = 12.0f' in combat,
    'knockback 2.20 retained': 'LANDING_WAVE_KNOCKBACK = 2.20' in combat,
    'jump dodge retained': 'feetAboveGround > LANDING_WAVE_DODGE_HEIGHT' in combat,
    'one hit retained': 'wave.hitPlayers.add(player.getUUID())' in combat,
    'WAVE panel retained': '"WAVE", HydraControlAction.LANDING_WAVE' in screen,
    'no blur retained': 'public void renderBackground' in screen,
    'no culling retained': 'this.noCulling = true;' in entity,
    'R18 visibility retained': 'public void addAdditionalSaveData(CompoundTag tag)' in minion,
    'R20 ServerLevel retained': 'level() instanceof ServerLevel serverLevel' in minion,
    'combat braces balanced': balanced(combat),
}

failed=[]
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
    if not ok: failed.append(name)
if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R27 larger purple explosion + audio contract validated ({len(checks)} checks).')
