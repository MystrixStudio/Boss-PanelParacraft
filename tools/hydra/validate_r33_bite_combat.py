#!/usr/bin/env python3
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[2]
checks=[]

def check(name, cond):
    ok=bool(cond); checks.append((name,ok)); print(('PASS' if ok else 'FAIL')+' - '+name)

def read(rel): return (root/rel).read_text(encoding='utf-8')

def balanced(text):
    bal=0; low=0
    for ch in text:
        if ch=='{': bal+=1
        elif ch=='}': bal-=1
        low=min(low,bal)
    return bal==0 and low>=0

bootstrap=read('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat=read('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
actions=read('src/main/java/com/bossmystrix/hydra/control/HydraControlAction.java')
entity=read('src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java')
screen=read('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
anchors=read('src/main/java/com/bossmystrix/hydra/generated/GeneratedCombatAnchors.java')
minion=read('src/main/java/com/bossmystrix/hydra/entity/HydraSummonMinionEntity.java')
flame=read('src/main/java/com/bossmystrix/hydra/combat/HydraFlameManager.java')

check('revision R33', 'HYDRA_PORT_REVISION = "R33"' in bootstrap)
check('bite action network id 21', 'BITE(21)' in actions)
check('entity routes OP BITE server-side', 'case BITE -> combat.adminForceBite(serverLevel)' in entity)
check('panel exposes BITE button', '"BITE", HydraControlAction.BITE' in screen)
check('panel still explicit no-blur', 'void renderBackground' in screen and 'no-op' in screen.lower())

check('mouth-relative trigger radius 7', 'BITE_TRIGGER_RADIUS = 7.0' in combat)
check('vertical bite trigger 4.5', 'BITE_TRIGGER_VERTICAL = 4.5' in combat)
check('animated jaw hit radius 3.15', 'BITE_HIT_RADIUS = 3.15' in combat)
check('bite damage 14', 'BITE_DAMAGE = 14.0f' in combat)
check('bite knockback + lift configured', 'BITE_KNOCKBACK = 1.25' in combat and 'BITE_LIFT = 0.65' in combat)
check('automatic bite chooses closest eligible head', 'bestDistanceSq = Double.MAX_VALUE' in combat and 'for (Head head : Head.values())' in combat and 'startBite(bestHead, bestMouth)' in combat)
check('rest mouth comes from generated authored anchor', 'GeneratedCombatAnchors.bite(head.index, 20)' in combat)
check('solid terrain blocks bite', 'ClipContext.Block.COLLIDER' in combat and 'biteHasClearPath' in combat)
check('bite active window remains authored ticks 20..26', 't.tick >= 20 && t.tick <= 26' in combat)
check('animated jaw sampled every bite hit tick', 'GeneratedCombatAnchors.bite(head.index, t.tick)' in combat)
check('bite damages players only', 'level.getEntitiesOfClass(ServerPlayer.class, box' in combat)
check('one-hit set exists per head timeline', 'final Set<UUID> hitVictims = new HashSet<>()' in combat and 'timeline.hitVictims.add(player.getUUID())' in combat)
check('bite applies configured damage', 'mobAttack(hydra), BITE_DAMAGE' in combat)
check('bite applies outward knockback and lift', 'away.scale(BITE_KNOCKBACK)' in combat and 'BITE_LIFT' in combat)
check('admin force bite uses selected/nearest target', 'public boolean adminForceBite(ServerLevel level)' in combat and 'nearestAdminTarget(level)' in combat)
check('admin force bite still enforces real mouth reach', 'outside mouth reach' in combat and 'horizontalSq > BITE_TRIGGER_RADIUS * BITE_TRIGGER_RADIUS' in combat)
check('five authored bite animations retained', all(f'animation.hydra.head_{i}_bite' in read('src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json') for i in range(1,6)))
check('generated bite anchors retained', 'public static Vec3 bite(int head, int activeTick)' in anchors)

# Key regressions from recent releases.
check('R31 flamethrower wall collision retained', 'ClipContext.Block.COLLIDER' in flame and 'FLAG_SEE_THROUGH' not in flame)
check('R31 10+ fireball barrage retained', 'DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 10' in combat)
check('R28 64-block shockwave retained', 'LANDING_WAVE_MAX_RADIUS = 64.0' in combat)
check('R29 violent launch retained', 'Math.max(2.10, motion.y + 1.75)' in combat)
check('R32 screen FX payload calls retained', 'HydraScreenFxPayload.impact' in combat and 'HydraScreenFxPayload.corruption' in combat)
check('R18 save visibility retained', 'public void addAdditionalSaveData(CompoundTag tag)' in minion and 'public void readAdditionalSaveData(CompoundTag tag)' in minion)
check('R20 ServerLevel binding retained', 'level() instanceof ServerLevel serverLevel' in minion)

check('combat braces balanced', balanced(combat))
check('entity braces balanced', balanced(entity))
check('screen braces balanced', balanced(screen))
check('action enum braces balanced', balanced(actions))

json_files=list((root/'src').rglob('*.json'))
ok=True
for f in json_files:
    try: json.loads(f.read_text(encoding='utf-8'))
    except Exception as exc:
        print('JSON ERROR', f, exc); ok=False
check(f'all {len(json_files)} JSON resources parse', ok)

failed=[n for n,o in checks if not o]
report=root/'VALIDATION_REPORT_R33.txt'
report.write_text('\n'.join((('PASS' if o else 'FAIL')+' - '+n) for n,o in checks) + '\n', encoding='utf-8')
if failed: raise SystemExit('FAILED: '+', '.join(failed))
print(f'PASS: R33 physical bite combat validated ({len(checks)} checks).')
