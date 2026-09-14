#!/usr/bin/env python3
"""R13 contract checks for multipart hurtboxes reconstructed from ModelEngine ob_* helpers."""
from __future__ import annotations
import json, pathlib, re, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
bb = json.loads((ROOT/'reference/hydra/lr_hydra.bbmodel').read_text(encoding='utf-8'))
geo = json.loads((ROOT/'src/main/resources/assets/bossmystrix/geo/entity/hydra.geo.json').read_text(encoding='utf-8'))['minecraft:geometry'][0]
facade_path = ROOT/'src/main/java/com/bossmystrix/hydra/generated/GeneratedMultipartHitboxes.java'
generated = facade_path.read_text(encoding='utf-8')
data_dir = ROOT/'src/main/java/com/bossmystrix/hydra/generated/multipart'
data_files = sorted(data_dir.glob('GeneratedMultipartData*.java'))
part_type = (ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraPartType.java').read_text(encoding='utf-8')
part_entity = (ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraPartEntity.java').read_text(encoding='utf-8')
controller = (ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraMultipartController.java').read_text(encoding='utf-8')
hydra_entity = (ROOT/'src/main/java/com/bossmystrix/hydra/entity/HydraEntity.java').read_text(encoding='utf-8')
mod_entities = (ROOT/'src/main/java/com/bossmystrix/hydra/registry/ModEntities.java').read_text(encoding='utf-8')

head_tail_helpers=[]
for h in range(1,6):
    head_tail_helpers += [f'ob_neck_7_head_{h}', f'ob_neck_5_head_{h}', f'ob_neck_2_head_{h}', f'ob_head_head_{h}']
head_tail_helpers += [f'ob_tail_{i}' for i in range(2,8)]
expected_helpers = ['ob_torso'] + head_tail_helpers

def outliner_names(nodes, out):
    for n in nodes:
        if isinstance(n, dict):
            out.add(n.get('name',''))
            outliner_names(n.get('children',[]), out)
orig=set(); outliner_names(bb.get('outliner',[]), orig)
geonames={b['name'] for b in geo.get('bones',[])}
missing_orig=[n for n in expected_helpers if n not in orig]
missing_geo=[n for n in expected_helpers if n not in geonames]

# R13: 3 torso segments + 20 head/neck + 6 tail = 29 runtime proxies.
enum_body = part_type.split('{',1)[1].split(';',1)[0]
constants = re.findall(r'\b(?:BODY_(?:FRONT|MIDDLE|REAR)|H[1-5]_(?:NECK_[752]|HEAD)|TAIL_[2-7])\s*\(', enum_body)

# Authoritative ob_torso dimensions from original Blockbench helper cube.
elements={e.get('uuid'):e for e in bb.get('elements',[]) if e.get('uuid')}
def find_node(nodes,name):
    for n in nodes:
        if not isinstance(n,dict): continue
        if n.get('name')==name: return n
        r=find_node(n.get('children',[]),name)
        if r: return r
    return None
torso_node=find_node(bb.get('outliner',[]),'ob_torso')
torso_cubes=[elements[c] for c in torso_node.get('children',[]) if isinstance(c,str) and c in elements] if torso_node else []
torso_size=None
if len(torso_cubes)==1:
    fr,to=torso_cubes[0]['from'],torso_cubes[0]['to']
    torso_size=tuple(round(float(to[i])-float(fr[i]),6) for i in range(3))

checks = {
    '27 source helpers include ob_torso + 26 head/neck/tail helpers': len(expected_helpers) == 27,
    'all source helpers present in original bbmodel': not missing_orig,
    'all source helpers preserved as Gecko bones': not missing_geo,
    'original ob_torso dimensions are 56x68x135 px': torso_size == (56.0,68.0,135.0),
    'HydraPartType has 29 runtime proxies': len(constants) == 29,
    'torso is split into 3 exact-cross-section proxies': all(x in part_type for x in [
        'BODY_FRONT(-1, 0, 3.50f, 4.25f)', 'BODY_MIDDLE(-1, 1, 3.50f, 4.25f)', 'BODY_REAR(-1, 2, 3.50f, 4.25f)']),
    'owner collision box no longer uses old 5.3125 cube': '.sized(5.3125f, 5.3125f)' not in mod_entities and '.sized(3.5f, 2.0f)' in mod_entities,
    'parts are pickable': 'boolean isPickable() { return true; }' in part_entity,
    'parts are attackable': 'boolean isAttackable() { return true; }' in part_entity,
    'projectiles can hit parts': 'boolean canBeHitByProjectile() { return true; }' in part_entity,
    'damage routes to parent': 'parent.hurtFromPart(this, source' in part_entity,
    'controller removes severed head proxies': 'multipart.removeHead(head)' in hydra_entity,
    'body samples included': 'BODY_PASSIVE' in generated and 'BODY_STOMP_LEFT' in generated and 'BODY_LEAP_RIGHT' in generated and 'BODY_HEAD_BREAK' in generated,
    'body controller uses generated ob_torso samples': 'GeneratedMultipartHitboxes.body(type.segment()' in controller,
    'turn body proxies use a resettable phase clock': 'turnAnimationTick' in controller and 'updateTurnClock()' in controller,
    'tail has swipe samples': 'TAIL_LEFT' in generated and 'TAIL_RIGHT' in generated,
    'leap samples included': 'HEAD_1_LEAP_LEFT' in generated and 'TAIL_LEAP_RIGHT' in generated,
    'controller iterates all enum values': 'for (HydraPartType type : HydraPartType.values())' in controller,
    'AoE duplicate guard exists': 'PART_HIT_DEDUP' in hydra_entity,
    'multipart facade stays bytecode-safe sized': facade_path.stat().st_size < 32_000,
    'multipart data split into 36 clip classes': len(data_files) == 36,
    'largest generated clip source remains bounded': bool(data_files) and max(f.stat().st_size for f in data_files) < 32_000,
    'facade references split data package': 'generated.multipart.GeneratedMultipartData' in generated,
}
failed=[k for k,v in checks.items() if not v]
print('R13 MULTIPART HITBOX VALIDATION')
print('================================')
print('source helpers:', len(expected_helpers))
print('runtime proxies:', len(constants))
print('ob_torso px size:', torso_size)
print('facade bytes:', facade_path.stat().st_size)
print('split data classes:', len(data_files))
print('largest split source bytes:', max((f.stat().st_size for f in data_files), default=0))
print('missing original:', missing_orig)
print('missing geometry:', missing_geo)
for k,v in checks.items(): print(('PASS' if v else 'FAIL'), '-', k)
if failed:
    sys.exit(1)
