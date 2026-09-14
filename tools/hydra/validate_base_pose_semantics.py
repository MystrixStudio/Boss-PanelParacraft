#!/usr/bin/env python3
"""Validate the Hydra rest pose using GeckoLib 4.8.x's *actual* loader/render semantics.

R7's validator accidentally evaluated the exported JSON values directly. GeckoLib 4 does not:
- geometry bone rotations are baked as (-X, -Y, +Z)
- animation rotations are baked as (-X, -Y, +Z)
- geometry pivot X is negated while baking
- render order for a bone is translate->pivot->Z->Y->X->unpivot

That double-conversion bug let the old validator report high heads even though Minecraft rendered the
neck chains low. R8 reproduces the exact GeckoLib 1.21.1 math and requires all five heads to be elevated.
"""
from __future__ import annotations
import json, math, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
GEO = ROOT / 'src/main/resources/assets/bossmystrix/geo/entity/hydra_heads_0.geo.json'
ANIM = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json'


def mm(a, b):
    return [[sum(a[r][k] * b[k][c] for k in range(4)) for c in range(4)] for r in range(4)]


def trans(v):
    return [[1.,0.,0.,v[0]],[0.,1.,0.,v[1]],[0.,0.,1.,v[2]],[0.,0.,0.,1.]]


def rx(a):
    c,s=math.cos(a),math.sin(a)
    return [[1,0,0,0],[0,c,-s,0],[0,s,c,0],[0,0,0,1]]


def ry(a):
    c,s=math.cos(a),math.sin(a)
    return [[c,0,s,0],[0,1,0,0],[-s,0,c,0],[0,0,0,1]]


def rz(a):
    c,s=math.cos(a),math.sin(a)
    return [[c,-s,0,0],[s,c,0,0],[0,0,1,0],[0,0,0,1]]


def first_value(channel):
    if not channel:
        return [0.,0.,0.]
    item=channel.get('0')
    if item is None:
        item=channel[min(channel, key=lambda k: float(k))]
    if isinstance(item,dict):
        item=item.get('post', item.get('pre'))
    return [float(v) for v in item]


geo=json.loads(GEO.read_text(encoding='utf-8'))['minecraft:geometry'][0]
bones={b['name']:b for b in geo['bones']}
parent={name:b.get('parent') for name,b in bones.items()}
anims=json.loads(ANIM.read_text(encoding='utf-8'))['animations']
base=anims['animation.hydra.layer.base_idle_passive']['bones']
passive=anims['animation.hydra.passive']['bones']
assert len(base)==83, len(base)
assert len(passive)==58, len(passive)

# R8 bakes passive t=0 into the initial geometry rotation. The passive animation must therefore
# start at exactly zero on every one of its 58 rotation channels.
non_zero=[]
for name,data in passive.items():
    r=first_value(data.get('rotation',{}))
    if any(abs(v)>1e-5 for v in r):
        non_zero.append((name,r))
assert not non_zero, f'passive t=0 residual must be zero after rest-pose rebase: {non_zero[:8]}'


def baked_pivot(b):
    # BakedModelFactory.constructBone: updatePivot(-jsonX, jsonY, jsonZ)
    p=[float(x) for x in b.get('pivot',[0,0,0])]
    return [-p[0]/16.0,p[1]/16.0,p[2]/16.0]


def baked_base_rotation(b):
    # BakedModelFactory.constructBone: radians(-jsonX, -jsonY, jsonZ)
    r=[float(x) for x in b.get('rotation',[0,0,0])]
    return [math.radians(-r[0]), math.radians(-r[1]), math.radians(r[2])]


def baked_anim_rotation(name):
    # BakedAnimationsAdapter.buildKeyframeStack applies the same rotation conversion.
    r=first_value(base.get(name,{}).get('rotation',{}))
    return [math.radians(-r[0]), math.radians(-r[1]), math.radians(r[2])]


def chain(name):
    out=[]
    while name:
        out.append(name)
        name=parent.get(name)
    return list(reversed(out))


def head_pivot_world(name):
    # A bone rotates around its own pivot, so its pivot's world position only needs ancestor
    # prepMatrixForBone transforms. RenderUtil applies Z, then Y, then X rotations.
    M=[[1.,0.,0.,0.],[0.,1.,0.,0.],[0.,0.,1.,0.],[0.,0.,0.,1.]]
    nodes=chain(name)
    for n in nodes[:-1]:
        b=bones[n]
        p=baked_pivot(b)
        br=baked_base_rotation(b); ar=baked_anim_rotation(n)
        r=[br[i]+ar[i] for i in range(3)]
        M=mm(M,trans(p)); M=mm(M,rz(r[2])); M=mm(M,ry(r[1])); M=mm(M,rx(r[0])); M=mm(M,trans([-p[0],-p[1],-p[2]]))
    p=baked_pivot(bones[name])
    v=[p[0],p[1],p[2],1.]
    return [sum(M[row][i]*v[i] for i in range(4)) for row in range(3)]


positions={h:head_pivot_world(f'head_head_{h}') for h in range(1,6)}
print('R8 GeckoLib-runtime-equivalent base pose t=0 head pivots:')
for h,p in positions.items():
    print(f'  H{h}: x={p[0]:7.3f} y={p[1]:7.3f} z={p[2]:7.3f} blocks')

# Source/video semantics: every head is elevated, inner heads are substantially high, and H4 is
# the tallest at this exact passive frame. These thresholds are intentionally tolerant but strong
# enough to catch the R7 double-sign bug (which produced Y around -1.8..+4.9 blocks).
for h,p in positions.items():
    assert p[1] > 6.5, f'H{h} is still too low under actual GeckoLib math: y={p[1]:.3f}'
assert positions[2][1] > 9.0, positions[2]
assert positions[4][1] > 12.0, positions[4]
assert max(p[1] for p in positions.values()) - min(p[1] for p in positions.values()) > 4.0
print('PASS: actual GeckoLib loader/render math keeps all five passive heads elevated.')
