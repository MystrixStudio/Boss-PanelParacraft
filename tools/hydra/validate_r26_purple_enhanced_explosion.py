#!/usr/bin/env python3
from pathlib import Path
from PIL import Image
import json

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
registry = read('src/main/java/com/bossmystrix/hydra/registry/ModParticles.java')
client = read('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
blast = read('src/client/java/com/bossmystrix/hydra/client/particle/HydraBlastWaveParticle.java')
fire = read('src/client/java/com/bossmystrix/hydra/client/particle/HydraFireballParticle.java')
smoke = read('src/client/java/com/bossmystrix/hydra/client/particle/HydraSmokeParticle.java')
spark = read('src/client/java/com/bossmystrix/hydra/client/particle/HydraSparkParticle.java')
screen = read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
entity = read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
minion = read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

checks = {
    'revision R26': 'HYDRA_PORT_REVISION = "R26"' in bootstrap,
    'custom particle common bootstrap': 'ModParticles.init();' in bootstrap,
    'four custom particle registrations': all(x in registry for x in ['HYDRA_BLASTWAVE', 'HYDRA_FIREBALL', 'HYDRA_SMOKE', 'HYDRA_SPARK']),
    'always-spawn particle types': registry.count('FabricParticleTypes.simple(true)') == 1 and 'register("hydra_blastwave")' in registry,
    'client registers four factories': all(x in client for x in ['HydraBlastWaveParticle.Provider::new', 'HydraFireballParticle.Provider::new', 'HydraSmokeParticle.Provider::new', 'HydraSparkParticle.Provider::new']),
    'horizontal blastwave custom render': 'HORIZONTAL' in blast and 'rotationX' in blast and 'Reverse winding' in blast,
    'blastwave animated sprites': 'setSpriteFromAge' in blast and '15 + (int)Math.floor' in blast,
    'fireball animated sprites': 'setSpriteFromAge' in fire and '9 + (int)Math.floor' in fire,
    'fireball emits custom sparks': 'ModParticles.HYDRA_SPARK' in fire and 'addAlwaysVisibleParticle' in fire,
    'smoke uses source direction convention': 'approximatelyDirection' in smoke and '0.15' in smoke and 'this.age == 12' in smoke,
    'spark full-bright': 'FULL_BRIGHT' in spark and 'PARTICLE_SHEET_TRANSLUCENT' in spark,
    'source size ratio blastwave 1.75': 'power * 1.75' in combat,
    'source size ratio fireball 1.25': 'power * 1.25' in combat,
    'source smoke ratio 0.40': 'power * 0.40' in combat,
    'boss-sized initial power': 'LANDING_WAVE_INITIAL_POWER = 6.6' in combat,
    'animated ring nodes': 'ModParticles.HYDRA_FIREBALL' in combat and 'ModParticles.HYDRA_BLASTWAVE' in combat,
    'six macro clusters': 'LANDING_WAVE_MACRO_BURST_POINTS = 6' in combat,
    'R25 multicolor spectrum removed': 'LANDING_WAVE_SPECTRUM' not in combat and 'DustParticleOptions' not in combat,
    'R25 vanilla emitter removed from combat': 'ParticleTypes.EXPLOSION_EMITTER' not in combat,
    'moving radius retained': 'wave.radius = wave.age * LANDING_WAVE_SPEED' in combat,
    'max radius 32 retained': 'LANDING_WAVE_MAX_RADIUS = 32.0' in combat,
    'damage 12 retained': 'LANDING_WAVE_DAMAGE = 12.0f' in combat,
    'jump dodge retained': 'feetAboveGround > LANDING_WAVE_DODGE_HEIGHT' in combat,
    'one hit per player retained': 'wave.hitPlayers.contains(player.getUUID())' in combat and 'wave.hitPlayers.add(player.getUUID())' in combat,
    'WAVE panel button retained': '"WAVE", HydraControlAction.LANDING_WAVE' in screen,
    'R23 no blur retained': 'public void renderBackground' in screen,
    'R23 no culling retained': 'this.noCulling = true;' in entity and 'shouldRenderAtSqrDistance' in entity,
    'R18 visibility fix retained': 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion,
    'R20 ServerLevel scope fix retained': 'level() instanceof ServerLevel serverLevel' in minion,
    'MIT notice packaged': (root / 'src/main/resources/META-INF/licenses/ExplosiveEnhancement-MIT.txt').is_file(),
    'combat braces balanced': balanced(combat),
    'registry braces balanced': balanced(registry),
    'client braces balanced': balanced(client),
    'blastwave braces balanced': balanced(blast),
    'fireball braces balanced': balanced(fire),
    'smoke braces balanced': balanced(smoke),
    'spark braces balanced': balanced(spark),
}

# Validate frame counts and particle JSON references.
expected = {
    'hydra_blastwave': 21,
    'hydra_fireball': 9,
    'hydra_smoke': 48,   # source JSON intentionally repeats late smoke frames
    'hydra_spark': 4,
}
for name, count in expected.items():
    path = root / f'src/main/resources/assets/bossmystrix/particles/{name}.json'
    ok = path.is_file()
    if ok:
        data = json.loads(path.read_text(encoding='utf-8'))
        ok = len(data.get('textures', [])) == count and all(t.startswith('bossmystrix:hydra_') for t in data['textures'])
    checks[f'{name} particle json/frame order'] = ok

# Physical unique textures expected from the source JAR.
for prefix, count in [('blastwave', 21), ('fireball', 9), ('smoke', 12), ('spark', 4)]:
    paths = [root / f'src/main/resources/assets/bossmystrix/textures/particle/hydra_{prefix}{i}.png' for i in range(1, count + 1)]
    checks[f'{prefix} unique texture count {count}'] = all(p.is_file() for p in paths)

# Purple palette sanity: on visible pixels, blue should strongly exceed green on average and red
# should remain present for magenta/lavender rather than collapsing to monochrome blue.
def purple_sanity(path):
    im = Image.open(path).convert('RGBA')
    pixels = [p for p in im.getdata() if p[3] > 0]
    if not pixels:
        return False
    r = sum(p[0] for p in pixels) / len(pixels)
    g = sum(p[1] for p in pixels) / len(pixels)
    b = sum(p[2] for p in pixels) / len(pixels)
    # Bright sparks are intentionally pale lavender, while smoke/fireball/blastwave are much
    # more saturated. Require a meaningful magenta/lavender separation from green without
    # rejecting the near-white highlight frames.
    return b >= r * 0.95 and ((r + b) * 0.5 - g) > 20.0 and b > 90

for sample in ['hydra_blastwave8.png', 'hydra_fireball4.png', 'hydra_smoke6.png', 'hydra_spark1.png']:
    checks[f'purple palette {sample}'] = purple_sanity(root / f'src/main/resources/assets/bossmystrix/textures/particle/{sample}')

failed = []
for name, ok in checks.items():
    print(('PASS' if ok else 'FAIL') + ' - ' + name)
    if not ok:
        failed.append(name)

if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R26 infected-purple enhanced explosion contract validated ({len(checks)} checks).')
