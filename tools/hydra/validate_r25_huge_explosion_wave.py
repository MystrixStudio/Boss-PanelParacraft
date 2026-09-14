#!/usr/bin/env python3
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]

def read(rel):
    return (root / rel).read_text(encoding='utf-8')

bootstrap = read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat = read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

def balanced(text):
    bal = 0
    low = 0
    for ch in text:
        if ch == '{': bal += 1
        elif ch == '}': bal -= 1
        low = min(low, bal)
    return bal == 0 and low >= 0

checks = {
    'revision R25': 'HYDRA_PORT_REVISION = "R25"' in bootstrap,
    'vanilla huge explosion emitter used': 'ParticleTypes.EXPLOSION_EMITTER' in combat,
    'large gust impact used': 'ParticleTypes.GUST_EMITTER_LARGE' in combat,
    'flash impact used': 'ParticleTypes.FLASH' in combat,
    'eight-color spectrum array': 'LANDING_WAVE_SPECTRUM' in combat and combat.count('new DustParticleOptions(new Vector3f(') >= 8,
    'crimson spectrum': '1.00f, 0.08f, 0.22f' in combat,
    'orange spectrum': '1.00f, 0.36f, 0.05f' in combat,
    'gold spectrum': '1.00f, 0.86f, 0.08f' in combat,
    'green spectrum': '0.30f, 1.00f, 0.18f' in combat,
    'cyan spectrum': '0.04f, 1.00f, 0.90f' in combat,
    'blue spectrum': '0.10f, 0.42f, 1.00f' in combat,
    'violet spectrum': '0.62f, 0.10f, 1.00f' in combat,
    'magenta spectrum': '1.00f, 0.08f, 0.78f' in combat,
    'macro start radius 5.5': 'LANDING_WAVE_MACRO_BURST_START_RADIUS = 5.5' in combat,
    'macro step radius 7': 'LANDING_WAVE_MACRO_BURST_STEP = 7.0' in combat,
    'five emitter nodes per milestone': 'LANDING_WAVE_MACRO_BURST_POINTS = 5' in combat,
    'macro burst method exists': 'spawnLandingWaveMacroBurst' in combat,
    'milestones tracked in wave state': 'nextMacroBurstRadius' in combat and 'macroBurstIndex' in combat,
    'center emitter count two': re.search(r'ParticleTypes\.EXPLOSION_EMITTER,\s*\n\s*center\.x.*?\n\s*center\.x.*?, 2,', combat, re.S) is not None,
    'continuous ring explosion nodes': 'boolean explosionNode = (i % 4) == 0;' in combat and 'ParticleTypes.EXPLOSION' in combat,
    'firework spectrum sparks': 'ParticleTypes.FIREWORK' in combat,
    'purple infection retained': 'LANDING_WAVE_PURPLE' in combat and 'ParticleTypes.DRAGON_BREATH' in combat,
    'same max radius 32': 'LANDING_WAVE_MAX_RADIUS = 32.0' in combat,
    'same speed 1.15': 'LANDING_WAVE_SPEED = 1.15' in combat,
    'same damage 12': 'LANDING_WAVE_DAMAGE = 12.0f' in combat,
    'same jump dodge': 'feetAboveGround > LANDING_WAVE_DODGE_HEIGHT' in combat,
    'one hit per player retained': 'wave.hitPlayers.contains(player.getUUID())' in combat and 'wave.hitPlayers.add(player.getUUID())' in combat,
    'WAVE admin button retained': '"WAVE", HydraControlAction.LANDING_WAVE' in screen,
    'R23 no blur retained': re.search(r'public void renderBackground\([^)]*\)\s*\{\s*//', screen, re.S) is not None,
    'R23 no culling retained': 'this.noCulling = true;' in entity and 'shouldRenderAtSqrDistance' in entity,
    'R18 save visibility retained': 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion,
    'R20 server level binding retained': 'level() instanceof ServerLevel serverLevel' in minion,
    'duplicate Dust import removed': combat.count('import net.minecraft.core.particles.DustParticleOptions;') == 1,
    'duplicate Vector3f import removed': combat.count('import org.joml.Vector3f;') == 1,
    'combat braces balanced': balanced(combat),
}

failed = []
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
    if not ok:
        failed.append(name)

# Four milestones should occur before 32 blocks: 5.5, 12.5, 19.5, 26.5 => 20 macro emitters,
# plus 2 center emitters. This is intentionally huge but bounded.
start = 5.5
step = 7.0
r = start
milestones = 0
while r <= 32.0:
    milestones += 1
    r += step
macro_emitters = milestones * 5
bounded = milestones == 4 and macro_emitters == 20
print(('PASS' if bounded else 'FAIL') + f' - bounded emitter budget ({milestones} milestones / {macro_emitters} macro emitters + 2 center)')
if not bounded:
    failed.append('bounded emitter budget')

if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R25 huge-explosion shockwave contract validated ({len(checks)+1} checks).')
