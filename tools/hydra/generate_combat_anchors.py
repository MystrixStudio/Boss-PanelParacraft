#!/usr/bin/env python3
"""Generate server-side Hydra gameplay anchors from the *generated GeckoLib assets*.

R8 deliberately samples the same geometry/animation conventions GeckoLib 4.8.x uses at runtime.
That keeps bites, stomps, tail sweeps, flamethrowers and sever points aligned with the visible model,
including the legacy Blockbench 4.10 keyframe-direction fix performed by convert_bbmodel.py.

Controller composition is approximated deterministically as:
  - base_idle_passive at t=0 supplies channels not owned by the active overlay
  - the active attack overlay replaces each channel it actually animates
This matches GeckoLib's ordered non-additive controller behavior for the relevant attack bones.
"""
from __future__ import annotations
import json, math, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
GEO = ROOT / 'src/main/resources/assets/bossmystrix/geo/entity/hydra.geo.json'
ANIM = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json'
OUT = ROOT / 'src/main/java/com/bossmystrix/hydra/generated/GeneratedCombatAnchors.java'

geo_root = json.loads(GEO.read_text(encoding='utf-8'))['minecraft:geometry'][0]
bones = {b['name']: b for b in geo_root['bones']}
parents = {name: b.get('parent') for name, b in bones.items()}
anims = json.loads(ANIM.read_text(encoding='utf-8'))['animations']
BASE = anims['animation.hydra.layer.base_idle_passive']


def ident():
    return [[1.,0.,0.,0.],[0.,1.,0.,0.],[0.,0.,1.,0.],[0.,0.,0.,1.]]


def mul(a,b):
    return [[sum(a[r][k]*b[k][c] for k in range(4)) for c in range(4)] for r in range(4)]


def trans(v):
    x,y,z=v; q=ident(); q[0][3]=x; q[1][3]=y; q[2][3]=z; return q


def rx(a):
    c,s=math.cos(a),math.sin(a)
    return [[1,0,0,0],[0,c,-s,0],[0,s,c,0],[0,0,0,1]]


def ry(a):
    c,s=math.cos(a),math.sin(a)
    return [[c,0,s,0],[0,1,0,0],[-s,0,c,0],[0,0,0,1]]


def rz(a):
    c,s=math.cos(a),math.sin(a)
    return [[c,-s,0,0],[s,c,0,0],[0,0,1,0],[0,0,0,1]]


def catmull(p0,p1,p2,p3,t):
    return 0.5*((2*p1)+(-p0+p2)*t+(2*p0-5*p1+4*p2-p3)*t*t+(-p0+3*p1-3*p2+p3)*t*t*t)


def unwrap(v):
    if isinstance(v, dict):
        return v.get('post', v.get('pre', v.get('vector', [0,0,0]))), v.get('lerp_mode', v.get('easing','linear'))
    return v, 'linear'


def track(channel):
    if not channel:
        return []
    out=[]
    if isinstance(channel, list):
        return [(0.0, tuple(float(x) for x in channel), 'linear')]
    for k,v in channel.items():
        raw, interp=unwrap(v)
        out.append((float(k), tuple(float(x) for x in raw), interp or 'linear'))
    out.sort(key=lambda q:q[0])
    return out


def sample_track(channel, t):
    tr=track(channel)
    if not tr: return None
    if t <= tr[0][0]: return tr[0][1]
    if t >= tr[-1][0]: return tr[-1][1]
    for i in range(len(tr)-1):
        t1,v1,interp=tr[i]
        t2,v2,_=tr[i+1]
        if t1 <= t <= t2:
            u=0.0 if t2==t1 else (t-t1)/(t2-t1)
            if interp == 'step': return v1
            if interp == 'catmullrom':
                v0=tr[max(0,i-1)][1]; v3=tr[min(len(tr)-1,i+2)][1]
                return tuple(catmull(v0[k],v1[k],v2[k],v3[k],u) for k in range(3))
            return tuple(v1[k]+(v2[k]-v1[k])*u for k in range(3))
    return tr[-1][1]


def channel_value(anim, bone, channel, t):
    data=(anim.get('bones') or {}).get(bone,{}).get(channel)
    return sample_track(data,t)


def composite_channel(overlay, bone, channel, t):
    # Later GeckoLib controller owns only channels for which it has keyframes.
    v=channel_value(overlay,bone,channel,t) if overlay else None
    if v is not None: return v
    return channel_value(BASE,bone,channel,0.0)


def baked_pivot(name):
    p=[float(x) for x in bones[name].get('pivot',[0,0,0])]
    # BakedModelFactory: updatePivot(-jsonX, +jsonY, +jsonZ)
    return (-p[0]/16.0,p[1]/16.0,p[2]/16.0)


def baked_base_rot(name):
    r=[float(x) for x in bones[name].get('rotation',[0,0,0])]
    return (math.radians(-r[0]),math.radians(-r[1]),math.radians(r[2]))


def baked_anim_rot(v):
    if v is None: return (0.,0.,0.)
    return (math.radians(-v[0]),math.radians(-v[1]),math.radians(v[2]))


def render_pos(v):
    # AnimationProcessor stores raw Bedrock position values; RenderUtil flips X when translating.
    if v is None: return (0.,0.,0.)
    return (-v[0]/16.0,v[1]/16.0,v[2]/16.0)


def chain(name):
    out=[]
    while name:
        if name not in bones: raise KeyError(f'Unknown generated bone: {name}')
        out.append(name); name=parents.get(name)
    return list(reversed(out))


def full_bone_transform(M, name, overlay, t):
    p=baked_pivot(name)
    pos=render_pos(composite_channel(overlay,name,'position',t))
    br=baked_base_rot(name)
    ar=baked_anim_rot(composite_channel(overlay,name,'rotation',t))
    r=(br[0]+ar[0],br[1]+ar[1],br[2]+ar[2])
    # RenderUtil.prepMatrixForBone: position -> pivot -> Z -> Y -> X -> -pivot
    M=mul(M,trans(pos)); M=mul(M,trans(p)); M=mul(M,rz(r[2])); M=mul(M,ry(r[1])); M=mul(M,rx(r[0])); M=mul(M,trans((-p[0],-p[1],-p[2])))
    return M


def sample(anim_name, bone_name, t):
    overlay=anims[f'animation.hydra.{anim_name}'] if anim_name else None
    nodes=chain(bone_name)
    M=ident()
    for name in nodes[:-1]:
        M=full_bone_transform(M,name,overlay,t)
    # A bone rotates about its own pivot, so its own rotation does not move its pivot. Its animation
    # position does, however, translate the pivot before rotation.
    target=nodes[-1]
    pos=render_pos(composite_channel(overlay,target,'position',t))
    M=mul(M,trans(pos))
    p=baked_pivot(target)
    v=[p[0],p[1],p[2],1.]
    return tuple(sum(M[row][i]*v[i] for i in range(4)) for row in range(3))


def fmt(v):
    v=0.0 if abs(v)<5e-8 else v
    return f'{v:.6f}'


def vec(v): return '{'+','.join(fmt(x) for x in v)+'}'


def array2(name, rows):
    lines=[f'    private static final double[][] {name} = {{']
    lines += ['        '+vec(row)+',' for row in rows]
    lines.append('    };')
    return '\n'.join(lines)


def array3(name, frames):
    lines=[f'    private static final double[][][] {name} = {{']
    for frame in frames: lines.append('        {'+','.join(vec(row) for row in frame)+'},')
    lines.append('    };')
    return '\n'.join(lines)


# Active MythicMobs windows sampled from the same visual transforms GeckoLib receives.
bite={h:[sample(f'head_{h}_bite',f'jaw_head_{h}',tick/20.0) for tick in range(20,27)] for h in range(1,6)}
stomp_right=sample('stomp_right','right_front_finger_2',35/20.0)
stomp_left=sample('stomp_left','left_front_finger_2',35/20.0)
flame1_jaw=[sample('head_1_flamethrower','jaw_head_1',tick/20.0) for tick in range(30,75)]
flame1_target=[sample('head_1_flamethrower','head_1_target',tick/20.0) for tick in range(30,75)]
flame4_jaw=[sample('head_4_flamethrower','jaw_head_4',tick/20.0) for tick in range(20,60)]
flame4_target=[sample('head_4_flamethrower','head_4_target',tick/20.0) for tick in range(20,60)]

tail_bones=[n for n in bones if 'tail' in n]
tail_right=[[sample('tail_swipe_right',n,tick/20.0) for n in tail_bones] for tick in range(20,31)]
tail_left=[[sample('tail_swipe_left',n,tick/20.0) for n in tail_bones] for tick in range(20,31)]

# Head-break does not animate necks; ModelEngine leaves passive underneath. R8's geometry rest pose
# is passive t=0 for rotation, and BASE@0 supplies the corresponding passive position offsets.
cuts={1:sample(None,'neck_4_head_1',0.0),5:sample(None,'neck_5_head_5',0.0),3:sample(None,'neck_6_head_3',0.0)}

parts=[array2(f'BITE_{h}',bite[h]) for h in range(1,6)]
parts += [array2('FLAME_1_JAW',flame1_jaw),array2('FLAME_1_TARGET',flame1_target),array2('FLAME_4_JAW',flame4_jaw),array2('FLAME_4_TARGET',flame4_target),array3('TAIL_RIGHT',tail_right),array3('TAIL_LEFT',tail_left)]

java=f'''package com.bossmystrix.hydra.generated;\n\nimport net.minecraft.world.phys.Vec3;\n\n/** AUTO-GENERATED by tools/hydra/generate_combat_anchors.py from the generated GeckoLib R8 pose. */\npublic final class GeneratedCombatAnchors {{\n{chr(10).join(parts)}\n\n    private static final String[] TAIL_BONES = {{{','.join(json.dumps(n) for n in tail_bones)}}};\n\n    public static Vec3 bite(int head, int activeTick) {{\n        int i = Math.max(0, Math.min(6, activeTick - 20));\n        return switch (head) {{\n            case 1 -> v(BITE_1[i]); case 2 -> v(BITE_2[i]); case 3 -> v(BITE_3[i]);\n            case 4 -> v(BITE_4[i]); case 5 -> v(BITE_5[i]); default -> Vec3.ZERO;\n        }};\n    }}\n\n    public static Vec3 stompFoot(boolean left) {{ return v(left ? new double[]{{{','.join(fmt(x) for x in stomp_left)}}} : new double[]{{{','.join(fmt(x) for x in stomp_right)}}}); }}\n\n    public static Vec3 flameJaw(int head, int attackTick) {{\n        if (head == 1) return v(FLAME_1_JAW[Math.max(0, Math.min(44, attackTick-30))]);\n        return v(FLAME_4_JAW[Math.max(0, Math.min(39, attackTick-20))]);\n    }}\n    public static Vec3 flameTarget(int head, int attackTick) {{\n        if (head == 1) return v(FLAME_1_TARGET[Math.max(0, Math.min(44, attackTick-30))]);\n        return v(FLAME_4_TARGET[Math.max(0, Math.min(39, attackTick-20))]);\n    }}\n\n    public static Vec3[] tail(boolean left, int attackTick) {{\n        int i = Math.max(0, Math.min(10, attackTick-20));\n        double[][] frame = left ? TAIL_LEFT[i] : TAIL_RIGHT[i];\n        Vec3[] out = new Vec3[frame.length];\n        for (int j=0;j<frame.length;j++) out[j]=v(frame[j]);\n        return out;\n    }}\n\n    public static String[] tailBoneNames() {{ return TAIL_BONES.clone(); }}\n\n    public static Vec3 cut(int head) {{\n        return switch (head) {{\n            case 1 -> new Vec3({fmt(cuts[1][0])},{fmt(cuts[1][1])},{fmt(cuts[1][2])});\n            case 3 -> new Vec3({fmt(cuts[3][0])},{fmt(cuts[3][1])},{fmt(cuts[3][2])});\n            case 5 -> new Vec3({fmt(cuts[5][0])},{fmt(cuts[5][1])},{fmt(cuts[5][2])});\n            default -> Vec3.ZERO;\n        }};\n    }}\n\n    private static Vec3 v(double[] a) {{ return new Vec3(a[0],a[1],a[2]); }}\n    private GeneratedCombatAnchors() {{}}\n}}\n'''
OUT.parent.mkdir(parents=True,exist_ok=True)
OUT.write_text(java,encoding='utf-8')
print(f'generated {OUT.relative_to(ROOT)} from GeckoLib assets; tail bones={len(tail_bones)}, size={OUT.stat().st_size} bytes')
print('stomp R',stomp_right,'stomp L',stomp_left)
print('cut',cuts)
print('bite t20', {h:bite[h][0] for h in bite})
