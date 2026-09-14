#!/usr/bin/env python3
from pathlib import Path
import json,re,sys
ROOT=Path(__file__).resolve().parents[2]
checks=[]
def ok(name, cond):
    checks.append((name,bool(cond)))
    if not cond: print('FAIL',name)

def read(rel): return (ROOT/rel).read_text(encoding='utf-8')
entity=read('src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java')
action=read('src/main/java/com/bossmystrix/dragon/control/DragonControlAction.java')
panel=read('src/client/java/com/bossmystrix/dragon/client/screen/DragonControlScreen.java')
vfx=read('src/client/java/com/bossmystrix/dragon/client/vfx/ThunderWorldVfxManager.java')
payload=read('src/main/java/com/bossmystrix/dragon/network/ThunderRenderVfxPayload.java')
post=read('src/client/java/com/bossmystrix/dragon/client/vfx/ThunderPostFxManager.java')
shader=read('src/main/resources/assets/bossmystrix/pinwheel/shaders/program/thunder_energy_fx.fsh')
boot=read('src/main/java/com/bossmystrix/dragon/DragonBossBootstrap.java')

# 30 attack controls: exactly ten ground and twenty air.
ground=re.findall(r'THUNDER_GROUND_[A-Z_]+\((\d+)\)',action)
air=re.findall(r'THUNDER_AIR_[A-Z0-9_]+\((\d+)\)',action)
ok('10 explicit ground actions',len(ground)==10)
ok('20 explicit air actions',len(air)==20)
ids=[int(x) for x in ground+air]
ok('attack action ids unique',len(ids)==len(set(ids)))
ok('panel has 10 ground buttons',panel.count('thunderGroundButtons.add(')==10)
ok('panel has 20 air buttons',panel.count('thunderAirButtons.add(')==20)
ok('ground AI selects exactly 10', '1 + random.nextInt(10)' in entity)
ok('air AI selects exactly 20', '11 + random.nextInt(20)' in entity)
ok('simultaneous director present','tickThunderConcurrentAttackDirector' in entity and 'thunderConcurrentEventsThisAction' in entity)

# Height / meteor readability.
ok('Thunder flight band raised to 34','dragonKind == DragonKind.THUNDER ? 34.0 : 40.0' in entity)
ok('Crystal flight band raised to 40','dragonKind == DragonKind.THUNDER ? 34.0 : 40.0' in entity)
ok('sky attacks originate high','62+random.nextDouble()*24' in entity or '58.0 + random.nextDouble() * 24.0' in entity)

# Physical reality platform must carry exact floor-column riders.
ok('reality floor moves actual blocks','level.setBlock(next, block.state, 3)' in entity)
ok('player rides exact lifted column','block.original.getX() != px' in entity and 'player.setPos(player.getX(), player.getY() + direction' in entity)
ok('reality zones are restored','restoreThunderRealityZone' in entity)

# Purple/blue rendering families, no particle sprites in Thunder world VFX.
new_effects=['ARC_LANCE','GROUND_GLYPH','GRAVITY_FIELD','REALITY_RIFT','THUNDER_WEB','ORBITAL_HALO','PRISM_CROSS','VOID_WALL','NOVA_SPHERE','REALITY_WAVE','SKY_PRISON','DIMENSION_SHARD','ENERGY_TORNADO','CATACLYSM_CORE']
for e in new_effects: ok('effect '+e,e in payload and e in vfx)
ok('world VFX explicitly particle-free','ParticleEngine' not in vfx and 'addParticle' not in vfx and 'spawnParticle' not in vfx)
ok('Veil dynamic lights enabled','VeilRenderSystem' in vfx and 'PointLightData' in vfx)
ok('advanced purple/blue post shader','violet' in shader and 'electricBlue' in shader and 'radialWarp' in shader and 'tearWarp' in shader)

# Blockbench fidelity: baked numeric animation and exact rig references.
anim_path=ROOT/'src/main/resources/assets/bossmystrix/animations/entity/thunder_3.animation.json'
anim=json.loads(anim_path.read_text())['animations']
geo_path=next((ROOT/'src/main/resources/assets/bossmystrix').rglob('*thunder*.geo.json'))
geo=json.loads(geo_path.read_text())
bones={b['name'] for g in geo.get('minecraft:geometry',[]) for b in g.get('bones',[]) if 'name' in b}
refs={b for a in anim.values() for b in a.get('bones',{})}
serialized=json.dumps(anim)
ok('24 Thunder animation clips',len(anim)==24)
ok('zero invalid animation bones',not (refs-bones))
for token in ['q.anim_time','q.delta_time','v.delay_fly','math.sin','math.cos','math.atan','math.abs']:
    ok('baked: no '+token,token not in serialized)
ok('60fps bake tool retained',(ROOT/'tools/dragon/bake_thunder_blockbench_fidelity.py').exists())
ok('revision marker','R83_THUNDER_REALITY_CATACLYSM' in boot)

# Lightweight delimiter sanity on touched Java/GLSL.
def balanced(text):
    # strip comments and quoted literals with a tiny state machine
    out=[]; i=0; st='code'
    while i<len(text):
        c=text[i]; n=text[i+1] if i+1<len(text) else ''
        if st=='code':
            if c=='/' and n=='/': st='line'; i+=2; continue
            if c=='/' and n=='*': st='block'; i+=2; continue
            if c=='"': st='str'; i+=1; continue
            if c=="'": st='char'; i+=1; continue
            out.append(c); i+=1; continue
        if st=='line':
            if c=='\n': st='code'; out.append('\n')
            i+=1; continue
        if st=='block':
            if c=='*' and n=='/': st='code'; i+=2
            else: i+=1
            continue
        quote='"' if st=='str' else "'"
        if c=='\\': i+=2
        elif c==quote: st='code'; i+=1
        else: i+=1
    t=''.join(out)
    return st=='code' and t.count('{')==t.count('}') and t.count('(')==t.count(')') and t.count('[')==t.count(']')
for rel in [
 'src/main/java/com/bossmystrix/dragon/entity/AbstractDragonBossEntity.java',
 'src/main/java/com/bossmystrix/dragon/control/DragonControlAction.java',
 'src/main/java/com/bossmystrix/dragon/network/ThunderRenderVfxPayload.java',
 'src/client/java/com/bossmystrix/dragon/client/screen/DragonControlScreen.java',
 'src/client/java/com/bossmystrix/dragon/client/vfx/ThunderWorldVfxManager.java',
 'src/client/java/com/bossmystrix/dragon/client/vfx/ThunderPostFxManager.java']:
    ok('balanced '+Path(rel).name,balanced(read(rel)))
ok('balanced thunder shader',balanced(shader))

failed=[n for n,v in checks if not v]
print(f'R83 static validation: {len(checks)-len(failed)}/{len(checks)} passed')
if failed:
    print('Failed:',*failed,sep='\n - '); sys.exit(1)
