#!/usr/bin/env python3
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[2]
checks=[]

def check(name, cond):
    ok=bool(cond)
    checks.append((name,ok))
    print(('PASS' if ok else 'FAIL') + ' - ' + name)

def read(rel):
    return (root/rel).read_text(encoding='utf-8')

def balanced(text):
    bal=0
    low=0
    for ch in text:
        if ch=='{': bal+=1
        elif ch=='}': bal-=1
        low=min(low,bal)
    return bal==0 and low>=0

bootstrap=read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
flame=read('src/main/java/com/bossmystrix/hydra/combat/HydraFlameManager.java')
combat=read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
screen=read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
entity=read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
minion=read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')

check('revision R31', 'HYDRA_PORT_REVISION = "R31"' in bootstrap)
check('flame uses solid collider ray trace', 'ClipContext.Block.COLLIDER' in flame)
check('flame no longer uses SEE_THROUGH', 'FLAG_SEE_THROUGH' not in flame and 'hydra$setFlags((byte)0)' in flame)
check('flame stops at block hit', 'FLAME_BLOCKED' in flame and 'display.discard();' in flame and 'FLAMES.remove(flame.displayId);' in flame)
check('flame ricochet reflection removed', '-v.x * 0.5' not in flame and '-v.y * 0.5' not in flame and '-v.z * 0.5' not in flame)
check('flame block impact particles', 'ParticleTypes.SMOKE' in flame and 'ParticleTypes.FLAME' in flame)

check('minimum barrage is 10', 'DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 10' in combat)
check('phase two barrage is 14', 'DRAGON_FIREBALL_BARRAGE_PHASE_TWO_SHOTS = 14' in combat)
check('phase three barrage is 18', 'DRAGON_FIREBALL_BARRAGE_PHASE_THREE_SHOTS = 18' in combat)
check('barrage loops over requested shots', 'for (int i = 0; i < shots; i++)' in combat)
check('barrage distributes round robin', 'targets.get(i % targets.size())' in combat)
check('barrage appends all valid in-range players', 'LinkedHashSet<ServerPlayer> ordered' in combat and '.forEach(ordered::add)' in combat)
check('distinct scatter target points', 'DRAGON_FIREBALL_BARRAGE_SCATTER_MIN' in combat and 'Math.cos(angle) * scatterRadius' in combat and 'Math.sin(angle) * scatterRadius' in combat)
check('ground-biased prediction retained', 'Vec3 predictedGround = victim.position()' in combat and '.add(victim.getDeltaMovement().scale(leadTicks))' in combat)
check('vanilla dragon fireball retained', 'new DragonFireball(level, hydra, aim.normalize())' in combat)
check('fireballs obey vanilla world spawn', 'level.addFreshEntity(fireball)' in combat)
check('fireball origins alternate heads', 'shotIndex & 1' in combat and 'GeneratedCombatAnchors.flameJaw(head, 0)' in combat)
check('automatic pressure launches barrage', 'launchDragonFireballBarrage(level, targets, shots, "automatic_pressure")' in combat)
check('admin panel launches same barrage', 'launchDragonFireballBarrage(level, targets, dragonFireballBarrageShotCount(), "admin_panel")' in combat)
check('panel label reflects barrage', '"BARRAGE", HydraControlAction.DRAGON_FIREBALL' in screen)
check('server admin permission retained', 'operator.hasPermissions(2)' in entity)
check('pressure combo still includes fireballs', 'combat.adminForceDragonFireball(serverLevel)' in entity)
check('64 block shockwave retained', 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat)
check('R18 save visibility retained', 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion)
check('R20 ServerLevel binding retained', 'level() instanceof ServerLevel serverLevel' in minion)
check('flame braces balanced', balanced(flame))
check('combat braces balanced', balanced(combat))
check('screen braces balanced', balanced(screen))

json_files=list((root/'src').rglob('*.json'))
ok=True
for f in json_files:
    try: json.loads(f.read_text(encoding='utf-8'))
    except Exception as exc:
        print('JSON ERROR', f, exc)
        ok=False
check(f'all {len(json_files)} JSON resources parse', ok)

failed=[name for name,ok in checks if not ok]
if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R31 flame collision + multi-target Dragon Fireball barrage validated ({len(checks)} checks).')
