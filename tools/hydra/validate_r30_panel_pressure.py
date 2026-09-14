from pathlib import Path
import json

root = Path(__file__).resolve().parents[2]
checks = []

def check(name, cond):
    checks.append((name, bool(cond)))
    print(("PASS" if cond else "FAIL") + " - " + name)

bootstrap=(root/'src/main/java/com/bossmystrix/hydra/HydraBootstrap.java').read_text()
actions=(root/'src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java').read_text()
entity=(root/'src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java').read_text()
screen=(root/'src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java').read_text()
combat=(root/'src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java').read_text()

check('revision R30', 'HYDRA_PORT_REVISION = "R30"' in bootstrap)
check('FIREBALL action retained', 'DRAGON_FIREBALL(18)' in actions)
check('CANDLES action retained', 'CANDLE_AMBUSH(19)' in actions)
check('PRESSURE action id 20', 'PRESSURE_COMBO(20)' in actions)
check('FIREBALL panel button', '"FIREBALL", HydraControlAction.DRAGON_FIREBALL' in screen)
check('CANDLES panel button', '"CANDLES", HydraControlAction.CANDLE_AMBUSH' in screen)
check('PRESSURE panel button', '"PRESSURE", HydraControlAction.PRESSURE_COMBO' in screen)
check('TARGET adjacent control retained', '"TARGET", HydraControlAction.TARGET_NEXT' in screen)
check('server pressure handler', 'case PRESSURE_COMBO ->' in entity)
check('pressure fires DragonFireball', 'combat.adminForceDragonFireball(serverLevel)' in entity)
check('pressure spawns Candle ambush', 'combat.adminForceCandleAmbush(serverLevel)' in entity)
check('OP permission remains server side', 'operator.hasPermissions(2)' in entity)
check('panel remains no blur', 'void renderBackground' in screen and 'renderBackground(...)' in screen)
check('64 block shockwave retained', 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat)

# basic balance of Java braces in touched files
for name, text in [('actions', actions), ('entity', entity), ('screen', screen)]:
    check(name + ' braces balanced', text.count('{') == text.count('}'))

# Ensure JSON resources still parse.
json_files=list((root/'src').rglob('*.json'))
ok=True
for f in json_files:
    try: json.loads(f.read_text())
    except Exception as e:
        print('JSON ERROR', f, e)
        ok=False
check(f'all {len(json_files)} JSON resources parse', ok)

failed=[n for n,c in checks if not c]
if failed:
    raise SystemExit('FAILED: ' + ', '.join(failed))
print(f'PASS: R30 operator pressure panel contract validated ({len(checks)} checks).')
