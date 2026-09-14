from pathlib import Path
import json, re, sys
ROOT=Path(__file__).resolve().parents[2]
errors=[]
checks={}
def text(rel):
    return (ROOT/rel).read_text(encoding='utf-8')
manager=text('src/client/java/com/bossmystrix/hydra/client/HydraProjectileVfxManager.java')
boot=text('src/client/java/com/bossmystrix/hydra/client/HydraClientBootstrap.java')
combat=text('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
actions=text('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')
entity=text('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
screen=text('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
payload=text('src/main/java/com/bossmystrix/hydra/network/HydraProjectileVfxPayload.java')
dispatch=text('src/main/java/com/bossmystrix/hydra/network/HydraVfxDispatcher.java')
bootstrap=text('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
checks['projectile manager exists']=bool(manager)
checks['vanilla dragon projectile retained']='DragonFireball' in combat and 'new DragonFireball(level, hydra' in combat
checks['veil point light']='PointLightData' in manager and 'addLight(data)' in manager
checks['hard light cap']='MAX_LIGHTS = 12' in manager
checks['no world scans']='getEntitiesOfClass' not in manager and 'getAllEntities' not in manager
checks['entity event tracking']='HydraProjectileVfxManager.onEntityLoad' in boot and 'HydraProjectileVfxManager.onEntityUnload' in boot
checks['single consolidated tick']='HydraProjectileVfxManager.tick(client)' in boot
checks['no perspective branch']=all(x not in manager for x in ['getPerspective(', 'CameraType', 'isFirstPerson(', 'FIRST_PERSON'])
checks['no hot path log']=all(x not in manager for x in ['LOGGER.', 'HydraDiagnostics.'])
checks['purple color']='setColor(0.72f, 0.10f, 1.00f)' in manager
checks['sparse trail']='ageTicks % 3' in manager and 'ageTicks % 6' in manager and 'ageTicks % 8' in manager
checks['near post fx']='HydraPostFxManager.trigger' in manager and 'HydraScreenFxPayload.corruption' in manager
checks['purple fan']='launchPurpleFan' in combat and 'RANGED_FAN_SHOTS = 7' in combat
checks['purple crossfire']='launchPurpleCrossfire' in combat and 'RANGED_CROSSFIRE_SHOTS = 10' in combat
checks['reuse head flame anim']='head_" + headIndex + "_flamethrower' in combat and 'head_4_flamethrower' in combat
checks['automatic ranged tick']='tickRangedPatternPressure(level)' in combat
checks['spacing guard']='rangedPatternCooldown = Math.max(rangedPatternCooldown, 70)' in combat and 'dragonFireballCooldown = Math.max(dragonFireballCooldown, 80)' in combat
checks['aggregate logs only']='barrage shot " + (shotIndex + 1)' not in combat
checks['admin ids']='PURPLE_FAN(22)' in actions and 'PURPLE_CROSSFIRE(23)' in actions
checks['server admin handlers']='case PURPLE_FAN' in entity and 'case PURPLE_CROSSFIRE' in entity
checks['panel buttons']='VOID FAN' in screen and 'X-FIRE' in screen
checks['projectile distance LOD']='MAX_LIGHT_DISTANCE_SQ = 72.0 * 72.0' in manager and 'MAX_VFX_DISTANCE_SQ = 96.0 * 96.0' in manager
checks['one-shot projectile payload']='hydra_projectile_vfx' in payload and 'projectileSpawn' in dispatch
checks['payload registered common']='HydraProjectileVfxPayload.TYPE' in bootstrap
checks['payload received client']='markHydraProjectile' in boot and 'HydraProjectileVfxPayload.TYPE' in boot
checks['pending marker bounded']='MAX_PENDING_MARKS = 48' in manager and 'PENDING_MARKS' in manager
checks['screen fx globally throttled']='nearFxCooldown = 10' in manager and 'impactFxCooldown = 6' in manager
checks['server live projectile cap']='MAX_LIVE_HYDRA_DRAGON_FIREBALLS = 24' in combat and 'availableHydraFireballBudget' in combat
checks['ranged cast locks']='lockRangedCast(46)' in combat and 'lockRangedCast(52)' in combat
checks['revision R36']='HYDRA_PORT_REVISION = "R36"' in bootstrap
# JSON integrity
json_count=0
for path in ROOT.rglob('*.json'):
    if 'build' in path.parts: continue
    json_count+=1
    try: json.loads(path.read_text(encoding='utf-8'))
    except Exception as exc: errors.append(f'Invalid JSON {path.relative_to(ROOT)}: {exc}')
for k,v in checks.items():
    if not v: errors.append('FAIL '+k)
print(f'R36 checks: {sum(checks.values())}/{len(checks)} PASS | JSON parsed: {json_count}')
if errors:
    print('\n'.join(errors)); sys.exit(1)
