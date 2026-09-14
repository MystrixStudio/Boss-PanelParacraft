import hashlib
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
RES=ROOT/'src/main/resources/assets/bossmystrix'
model=(ROOT/'src/client/java/com/bossmystrix/dragon/client/model/CrystalDragonBossModel.java').read_text(encoding='utf-8')
renderer=(ROOT/'src/client/java/com/bossmystrix/dragon/client/render/CrystalDragonBossRenderer.java').read_text(encoding='utf-8')
entity=(ROOT/'src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java').read_text(encoding='utf-8')
panel=(ROOT/'src/client/java/com/bossmystrix/dragon/client/screen/DragonControlScreen.java').read_text(encoding='utf-8')
geo=json.load(open(RES/'geo/entity/crystal_boss_r67.geo.json',encoding='utf-8'))['minecraft:geometry'][0]
orig=json.load(open(RES/'geo/entity/crystal_3.geo.json',encoding='utf-8'))['minecraft:geometry'][0]
anim=json.load(open(RES/'animations/entity/crystal_boss_r67.animation.json',encoding='utf-8'))['animations']
orig_anim=json.load(open(RES/'animations/entity/crystal_3.animation.json',encoding='utf-8'))['animations']
r61_anim=json.load(open(RES/'animations/entity/crystal_boss_r61.animation.json',encoding='utf-8'))['animations']

checks=[]
def check(name, cond, detail=''):
    if not cond:
        raise AssertionError(f'{name}: {detail}')
    checks.append((name, detail))

check('model points R67 geo', 'crystal_boss_r67.geo.json' in model)
check('model points R67 anim', 'crystal_boss_r67.animation.json' in model)
check('model points unique R67 tamed texture', 'crystal_3_tamed_r67.png' in model)
check('GeoModel uses NoCull', 'RenderType.entityCutoutNoCull(texture)' in model)
check('renderer uses NoCull', 'RenderType.entityCutoutNoCull(texture)' in renderer)

canon=['animation.shapescape_dra.crystal_3.sleep_hold','animation.shapescape_dra.crystal_3.sleep_up','animation.shapescape_dra.crystal_3.dive']
for name in canon:
    check(f'{name} exists', name in anim)
    check(f'{name} source-identical', anim[name] == orig_anim[name])
    check(f'{name} selected by entity', name in entity)
check('panel shows canonical sleep', canon[0] in panel)
check('panel shows canonical dive', canon[2] in panel)

for k in ('idle','sprint','walk','fly_idle'):
    check(f'{k} matches deterministic Blockbench bake', anim[k] == r61_anim[k])
check('fly_idle drives 36 authored bones', len(anim['fly_idle'].get('bones',{})) == 36, str(len(anim['fly_idle'].get('bones',{}))))

def count_strings(x):
    if isinstance(x,str): return 1
    if isinstance(x,dict): return sum(count_strings(v) for v in x.values())
    if isinstance(x,list): return sum(count_strings(v) for v in x)
    return 0
check('fly_idle is numeric/deterministic', count_strings(anim['fly_idle']) == 0, str(count_strings(anim['fly_idle'])))

by={b['name']:b for b in geo['bones']}
ob={b['name']:b for b in orig['bones']}
mem=['leftWing0ANIMATE','aaa3','bone3','LeftWingFOLD','rightWing0ANIMATE','aaa2','bone7','RightWingFOLD']
count=0
for name in mem:
    src=ob[name].get('cubes',[])
    dst=by[name].get('cubes',[])
    for i,c in enumerate(src):
        if 0 in c.get('size',[]):
            check(f'{name} source membrane restored', dst[i] == c, f'index {i}')
            count += 1
check('exactly 8 major source membranes restored', count == 8, str(count))

# Compatibility helper bones remain but must be geometry-less identity wrappers.
for helper in ('neck0scale','neck1scale','neck1','tail00'):
    hb=by.get(helper)
    check(f'{helper} compatibility helper exists', hb is not None)
    check(f'{helper} has no cubes', not hb.get('cubes'), str(hb.get('cubes')))

tex=RES/'textures/entity/dragon'
def sha(p): return hashlib.sha256(Path(p).read_bytes()).hexdigest()
check('R67 tamed texture byte-identical to user R66 texture', sha(tex/'crystal_3_tamed_r67.png') == sha(tex/'crystal_3_tamed.png'))
check('R67 glowmask byte-identical to R66 glowmask', sha(tex/'crystal_3_tamed_r67_glowmask.png') == sha(tex/'crystal_3_tamed_glowmask.png'))

# Parse every changed JSON explicitly.
json.load(open(RES/'geo/entity/crystal_boss_r67.geo.json',encoding='utf-8'))
json.load(open(RES/'animations/entity/crystal_boss_r67.animation.json',encoding='utf-8'))
check('R67 JSON resources parse', True)

for name,detail in checks:
    print(f'[PASS] {name}' + (f' :: {detail}' if detail else ''))
print(f'RESULT {len(checks)}/{len(checks)} PASS')
