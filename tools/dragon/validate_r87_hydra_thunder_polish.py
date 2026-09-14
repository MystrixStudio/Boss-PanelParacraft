#!/usr/bin/env python3
from pathlib import Path
import json, sys

ROOT = Path(__file__).resolve().parents[2]
checks=[]
def ck(name, cond): checks.append((name,bool(cond)))

engine=(ROOT/'src/client/java/com/bossmystrix/client/bossfx/BossVisualEngine.java').read_text()
world=(ROOT/'src/client/java/com/bossmystrix/client/bossfx/BossWorldVisualManager.java').read_text()
hydra=(ROOT/'src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java').read_text()
dragon=(ROOT/'src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java').read_text()
sounds_java=(ROOT/'src/main/java/com/bossmystrix/dragon/registry/DragonBossSounds.java').read_text()
thunder=(ROOT/'src/client/java/com/bossmystrix/dragon/client/vfx/ThunderWorldVfxManager.java').read_text()
sounds=json.loads((ROOT/'src/main/resources/assets/bossmystrix/sounds.json').read_text())

ck('Hydra no shared geometry trigger', 'BossWorldVisualManager.triggerHydra' not in engine)
ck('Hydra geometry entry removed', 'void triggerHydra' not in world)
ck('Hydra shared post FX kept', 'BossVisualPostFxManager.trigger(BossVisualProfile.HYDRA' in engine)
ck('Hydra original Veil attack lights kept', 'HydraVeilLightManager.trigger(payload)' in hydra)
ck('Hydra original PostFx kept', 'HydraPostFxManager.trigger(payload)' in hydra and 'HydraPostFxManager.triggerRoar()' in hydra)
ck('Hydra shared presence lighting kept', 'BossVisualEngine.onHydraAttack' in hydra and 'BossVisualEngine.onHydraRoar' in hydra)

for key in ['THUNDER_CHARGE','THUNDER_BEAM_HOLD','THUNDER_PROJECTILE']:
    ck(f'{key} registered', f'public static final SoundEvent {key}' in sounds_java)
for key,maxv in [('dragon.thunder.charge',0.36),('dragon.thunder.beam_hold',0.30),('dragon.thunder.projectile',0.32),('dragon.thunder.attack',0.34),('dragon.thunder.tail_swing',0.40)]:
    ck(f'{key} exists', key in sounds)
    ck(f'{key} volume <= {maxv}', key in sounds and all(x.get('volume',1)<=maxv+1e-6 for x in sounds[key]['sounds']))
ck('Thunder anti-spam guard exists', 'lastThunderAttackSfxTick' in dragon and 'playThunderAttackSfx' in dragon)
ck('Thunder attack calls routed through limiter', dragon.count('playThunderAttackSfx(') >= 12)
ck('Thunder creature death voice unchanged', sounds['dragon.stage3.death']['sounds'][0].get('volume') == 0.7)
ck('Thunder idle voice unchanged', all(x.get('volume') == 0.7 for x in sounds['dragon.stage3.idle']['sounds']))
ck('Long range attack audio preserved', sounds['dragon.thunder.attack']['sounds'][0].get('attenuation_distance') == 352)

ck('Thunder layered beam aura', 'three-layer lightning cross-section' in thunder)
ck('Thunder beam plasma core', 'white/cyan plasma core' in thunder)
ck('Thunder beam source-impact corona', 'Source/impact corona' in thunder)
ck('Thunder projectile layered wake', 'projectile = purple outer wake' in thunder)
ck('Thunder projectile rotating rings', 'float spin = fx.age * 0.17f' in thunder)
ck('Thunder impact 3D detonation', 'three-dimensional energy detonation' in thunder)

# Basic delimiter sanity for edited Java files (comments/strings are not stripped, but catches truncation).
for rel in [
 'src/client/java/com/bossmystrix/client/bossfx/BossVisualEngine.java',
 'src/client/java/com/bossmystrix/client/bossfx/BossWorldVisualManager.java',
 'src/client/java/com/bossmystrix/dragon/client/vfx/ThunderWorldVfxManager.java',
 'src/main/java/com/bossmystrix/dragon/registry/DragonBossSounds.java',
 'src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java']:
    t=(ROOT/rel).read_text()
    ck(f'brace balance {Path(rel).name}', t.count('{')==t.count('}'))

bad=[n for n,v in checks if not v]
print(f'R87 static validation: {len(checks)-len(bad)}/{len(checks)} passed')
if bad:
    for n in bad: print('FAIL:',n)
    sys.exit(1)
