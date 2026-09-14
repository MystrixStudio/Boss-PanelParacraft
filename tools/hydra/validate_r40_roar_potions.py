from pathlib import Path
import json

ROOT = Path(__file__).resolve().parents[2]
checks=[]
def check(name, ok):
    checks.append((name, bool(ok)))

bootstrap=(ROOT/'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java').read_text()
combat=(ROOT/'src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java').read_text()
actions=(ROOT/'src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java').read_text()
entity=(ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java').read_text()
post=(ROOT/'src/client/java/com/bossmystrix/hydra/client/HydraPostFxManager.java').read_text()
screen=(ROOT/'src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java').read_text()
lights=(ROOT/'src/client/java/com/bossmystrix/hydra/client/HydraVeilLightManager.java').read_text()
shader=(ROOT/'src/main/resources/assets/bossmystrix/pinwheel/shaders/program/hydra_screen_fx.fsh').read_text()
effects=(ROOT/'src/main/java/com/bossmystrix/hydra/registry/ModEffects.java').read_text()
abyss=(ROOT/'src/main/java/com/bossmystrix/hydra/effect/AbyssalDisorientationEffect.java').read_text()
inv=(ROOT/'src/main/java/com/bossmystrix/hydra/effect/InvertedRealityEffect.java').read_text()

check('revision R40', 'HYDRA_PORT_REVISION = "R40"' in bootstrap)
check('ModEffects initialized', 'ModEffects.init();' in bootstrap)
check('two holder effects', 'ABYSSAL_DISORIENTATION' in effects and 'INVERTED_REALITY' in effects)
check('Fabric holder registration', effects.count('Registry.registerForHolder') == 2)
check('abyssal effect ticks', 'shouldApplyEffectTickThisTick' in abyss and 'setDeltaMovement' in abyss and 'resetFallDistance' in abyss)
check('inverted marker effect', 'class InvertedRealityEffect extends MobEffect' in inv)
check('actions 24/25', 'ROAR_ABYSSAL(24)' in actions and 'ROAR_INVERTED(25)' in actions)
check('entity dispatches both', 'adminForceAbyssalRoar' in entity and 'adminForceInvertedRoar' in entity)
check('combat applies abyssal potion', 'new MobEffectInstance(\n                    ModEffects.ABYSSAL_DISORIENTATION' in combat)
check('combat applies inverted potion', 'new MobEffectInstance(\n                    ModEffects.INVERTED_REALITY' in combat)
check('no inventory shuffle on special roar', 'roarVariant == RoarVariant.CHAOTIC' in combat)
check('automatic special roar cadence', 'tickSpecialRoarPressure(level);' in combat and 'SPECIAL_ROAR_INTERVAL_TICKS' in combat)
check('panel has dedicated roar section', '"RUGIDOS"' in screen and '"CAÓTICO"' in screen and '"ABISAL"' in screen and '"INVERTIDO"' in screen)
check('panel no blur', 'renderBackground' in screen and 'Intentionally empty' in screen)
check('post reads potion state', 'getEffect(ModEffects.INVERTED_REALITY)' in post and 'getEffect(ModEffects.ABYSSAL_DISORIENTATION)' in post)
check('post status modes 5/6', 'desiredMode = 6' in post and 'desiredMode = 5' in post)
check('shader mode5 desaturation', 'ABYSSAL DISORIENTATION potion' in shader and 'desaturation = 0.88' in shader)
check('shader mode6 180 rotation', 'INVERTED REALITY potion' in shader and '3.14159265359 * clamp(s' in shader)
check('no perspective query in post', all(x not in post for x in ('getPerspective(', 'isFirstPerson(', 'CameraType')))
check('roar telegraph variant lights', 'variant == 1' in lights and 'variant == 2' in lights)
check('18px abyssal icon', (ROOT/'src/main/resources/assets/bossmystrix/textures/mob_effect/abyssal_disorientation.png').exists())
check('18px inverted icon', (ROOT/'src/main/resources/assets/bossmystrix/textures/mob_effect/inverted_reality.png').exists())

# All JSON resources must stay parseable.
json_ok=True
for path in (ROOT/'src').rglob('*.json'):
    try: json.loads(path.read_text())
    except Exception: json_ok=False; print('BAD JSON', path)
check('all JSON parse', json_ok)

passed=sum(v for _,v in checks)
for name,ok in checks: print(('PASS' if ok else 'FAIL'), '-', name)
print(f'{passed}/{len(checks)} PASS')
raise SystemExit(0 if passed == len(checks) else 1)
