#!/usr/bin/env python3
"""R9 detached-head contract validator.

Checks the two regressions visible in R8 screenshots:
1) standalone head geometry root must be rebased to the physical entity origin;
2) source land animation/removal cadence must remain compatible with the original 70-tick grounded lifetime.
"""
from pathlib import Path
import json, re, sys

ROOT = Path(__file__).resolve().parents[2]
GEO = ROOT / 'src/main/resources/assets/bossmystrix/geo/entity/hydra_head.geo.json'
ANIM = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra_head.animation.json'
JAVA = ROOT / 'src/main/java/com/bossmystrix/hydra/entity/HydraSeveredHeadEntity.java'

errors=[]
geo=json.loads(GEO.read_text())['minecraft:geometry'][0]
root=next((b for b in geo['bones'] if b.get('name')=='neck_3_head_4'), None)
if root is None:
    errors.append('missing root bone neck_3_head_4')
elif any(abs(float(v)) > 1e-8 for v in root.get('pivot', [])) or len(root.get('pivot', [])) != 3:
    errors.append(f'root pivot is not [0,0,0]: {root.get("pivot")}')

anim=json.loads(ANIM.read_text())['animations']
for name in ('animation.hydra_head.idle','animation.hydra_head.walk','animation.hydra_head.land'):
    if name not in anim: errors.append(f'missing animation {name}')
land=anim.get('animation.hydra_head.land',{})
if abs(float(land.get('animation_length',-1))-3.5) > 1e-8:
    errors.append(f'land length expected 3.5 sec / 70 ticks, got {land.get("animation_length")}')

src=JAVA.read_text()
checks={
    'explicit gravity': 'GRAVITY = 0.08' in src,
    'SELF collision move': 'move(MoverType.SELF, velocity)' in src,
    'ground timer 70': 'REMOVE_AFTER_GROUNDED_TICKS = 70' in src,
    'ground pulse 10': 'landedTicks % 10 == 0' in src,
    'leak guard': 'MAX_AIRBORNE_TICKS' in src,
    'root-aligned tears': 'Vec3 tear = position();' in src,
}
for label, ok in checks.items():
    if not ok: errors.append(f'missing runtime contract: {label}')

# Report rough standalone visual bounds for debugging alignment; these are not collision dimensions.
mins=[1e9,1e9,1e9]; maxs=[-1e9,-1e9,-1e9]; cubes=0
for bone in geo['bones']:
    for cube in bone.get('cubes',[]):
        cubes += 1
        o=cube['origin']; size=cube['size']
        for i in range(3):
            mins[i]=min(mins[i], float(o[i])); maxs[i]=max(maxs[i], float(o[i])+float(size[i]))

print(f'detached_root_pivot={None if root is None else root.get("pivot")}')
print(f'visual_cube_bounds_blocks min={[round(x/16,4) for x in mins]} max={[round(x/16,4) for x in maxs]} cubes={cubes}')
print(f'land_animation_length={land.get("animation_length")} sec')
for label, ok in checks.items(): print(f'{label}: {"PASS" if ok else "FAIL"}')
if errors:
    for e in errors: print('ERROR:',e)
    sys.exit(1)
print('PASS: R9 detached-head visual origin, ballistic movement and grounded lifetime contract validated.')
