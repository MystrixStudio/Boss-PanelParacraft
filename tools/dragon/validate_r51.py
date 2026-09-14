#!/usr/bin/env python3
from pathlib import Path
import json, re, sys

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/bossmystrix'
JAVA = ROOT / 'src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java'
COMMANDS = ROOT / 'src/main/java/com/bossmystrix/dragon/command/DragonBossCommands.java'
SCREEN = ROOT / 'src/client/java/com/bossmystrix/dragon/client/screen/DragonControlScreen.java'
SOUNDS_JAVA = ROOT / 'src/main/java/com/bossmystrix/dragon/registry/DragonBossSounds.java'
VFX = ROOT / 'src/client/java/com/bossmystrix/dragon/client/vfx/DragonVeilVfxManager.java'

checks=[]
def check(label, ok, detail=''):
    checks.append((label, bool(ok), detail))

def load_json(path):
    try:
        return json.loads(path.read_text(encoding='utf-8'))
    except Exception as e:
        check(f'JSON parse {path.relative_to(ROOT)}', False, str(e))
        return {}

crystal_anim_path = ASSETS/'animations/entity/crystal_3.animation.json'
thunder_anim_path = ASSETS/'animations/entity/thunder_3.animation.json'
crystal_geo = ASSETS/'geo/entity/crystal_3.geo.json'
thunder_geo = ASSETS/'geo/entity/thunder_3.geo.json'
for p in [crystal_anim_path, thunder_anim_path, crystal_geo, thunder_geo, ASSETS/'sounds.json']:
    check(f'asset exists {p.relative_to(ROOT)}', p.is_file())

crystal = load_json(crystal_anim_path).get('animations', {})
thunder = load_json(thunder_anim_path).get('animations', {})
load_json(crystal_geo); load_json(thunder_geo); sounds_json=load_json(ASSETS/'sounds.json')

required_common = ['look_at_target','walk','fly','idle_ground','ground_cw','ground_ccw','wing_ground','wild_attack_breath_start','wild_attack_breath_hold','wild_attack_breath_stop','wild_attack_projectile_ground','wild_attack_projectile_fly','death','sleep_down','sleep_hold','sleep_up','dive']
for kind, data in [('crystal_3', crystal), ('thunder_3', thunder)]:
    for short in required_common:
        key=f'animation.shapescape_dra.{kind}.{short}'
        check(f'{kind} animation {short}', key in data)

check('crystal crystals_idle', 'animation.shapescape_dra.crystal_3.crystals_idle' in crystal)
check('crystal head_scale', 'animation.shapescape_dra.crystal_3.head_scale' in crystal)
check('crystal special ground', 'animation.shapescape_dra.crystal_3.tamed_attack_special_ground' in crystal)
check('crystal special fly', 'animation.shapescape_dra.crystal_3.tamed_attack_special_fly' in crystal)
check('thunder tail special ground', 'animation.shapescape_dra.thunder_3.tamed_attack_special_ground' in thunder)
check('thunder tail special fly', 'animation.shapescape_dra.thunder_3.tamed_attack_special_fly' in thunder)

# Attack overlays must not animate wing bones, otherwise they would kill the base flight flap.
def no_wings(data, keys):
    for k in keys:
        bones=data[k].get('bones', {})
        if any('wing' in b.lower() for b in bones): return False, f'{k}: {[b for b in bones if "wing" in b.lower()]}'
    return True, ''
for kind, data in [('crystal', crystal), ('thunder', thunder)]:
    prefix=f'animation.shapescape_dra.{kind}_3.'
    keys=[prefix+'wild_attack_breath_start',prefix+'wild_attack_breath_hold',prefix+'wild_attack_breath_stop',prefix+'wild_attack_projectile_ground',prefix+'wild_attack_projectile_fly',prefix+'tamed_attack_special_ground',prefix+'tamed_attack_special_fly']
    ok,detail=no_wings(data,keys)
    check(f'{kind} attack overlays preserve wings', ok, detail)

java = JAVA.read_text(encoding='utf-8')
check('locomotion controller', '"locomotion"' in java)
check('action overlay controller', '"action"' in java)
check('head-track overlay controller', '"head_track"' in java)
check('ground-wing overlay controller', '"ground_wings"' in java)
check('ground-turn Bedrock overlay controller', '"ground_turn"' in java and 'CRYSTAL_GROUND_CW' in java and 'THUNDER_GROUND_CCW' in java)
check('R50 bad forced fly_up/down removed', 'CRYSTAL_FLY_UP' not in java and 'THUNDER_FLY_DOWN' not in java)
check('action lock prevents head-track collision', 'entityData.get(ACTION_ACTIVE)' in java)
check('client visual turn smoothing', 'updateClientTurnSignal()' in java and 'visualTurnVelocity' in java)
check('sleep default synced state', 'builder.define(BOSS_STATE, DragonBossState.SLEEPING.id())' in java)
check('original movement audio scheduling', 'DragonBossSounds.WING_FLAP_DOWN' in java and 'DragonBossSounds.WING_FLAP_UP' in java and 'DragonBossSounds.STEP' in java)
check('bite action available', 'PendingAction.BITE' in java and 'performBite' in java)
check('special action available', 'PendingAction.SPECIAL' in java and 'performSpecial' in java)

commands=COMMANDS.read_text(encoding='utf-8')
check('remove nearest command', 'Commands.literal("remove")' in commands and 'removeNearest' in commands)
check('remove by entity id', 'IntegerArgumentType.getInteger(ctx, "id")' in commands and 'removeById' in commands)

screen=SCREEN.read_text(encoding='utf-8')
check('panel explicitly disables renderBackground', 'void renderBackground(GuiGraphics' in screen)
check('panel has no backgroundBlur call', 'backgroundBlur' not in screen and 'renderBlurredBackground' not in screen)
check('panel exposes bite/special', '"MORDIDA"' in screen and '"ESPECIAL"' in screen)

sound_java=SOUNDS_JAVA.read_text(encoding='utf-8')
for event in ['dragon.stage3.idle','dragon.stage3.hurt','dragon.stage3.death','dragon.stage3.step','dragon.stage3.wing_flap_up','dragon.stage3.wing_flap_down','dragon.breath_start','dragon.breath_hold','dragon.projectile','dragon.thunder.attack','dragon.thunder.tail_swing']:
    check(f'sound event registered {event}', event in sound_java and event in sounds_json)

# Every bossmystrix:dragon/foo entry referenced from sounds.json must have an OGG.
for event, spec in sounds_json.items():
    if not event.startswith('dragon.') or not isinstance(spec, dict):
        continue
    for item in spec.get('sounds', []):
        name=item.get('name') if isinstance(item,dict) else item
        if isinstance(name,str) and name.startswith('bossmystrix:dragon/'):
            rel=name.split(':',1)[1]+'.ogg'
            check(f'audio asset {rel}', (ASSETS/'sounds'/rel).is_file())

vfx=VFX.read_text(encoding='utf-8')
check('Veil VFX hard active cap', 'MAX_ACTIVE = 10' in vfx)
check('Veil VFX pending cap', 'MAX_PENDING = 16' in vfx)
check('Veil VFX distance LOD', 'MAX_DISTANCE_SQ' in vfx)
check('Veil VFX no post blur', 'renderBlurredBackground' not in vfx and 'backgroundBlur' not in vfx and 'PostPipeline' not in vfx)

failed=[c for c in checks if not c[1]]
for label,ok,detail in checks:
    print(('PASS' if ok else 'FAIL')+': '+label+((' -> '+detail) if detail else ''))
print(f'\nRESULT: {len(checks)-len(failed)}/{len(checks)} checks passed')
if failed:
    sys.exit(1)
