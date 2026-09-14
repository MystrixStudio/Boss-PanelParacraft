#!/usr/bin/env python3
"""Generate server-side multipart Hydra hurtbox centers from GeckoLib assets.

The original ModelEngine rig contains non-rendered OBB helper bones:
  ob_torso
  ob_head_head_1..5
  ob_neck_{7,5,2}_head_1..5
  ob_tail_2..7

R13 maps those helpers into lightweight renderless Entity hurtboxes so vanilla ray/entity
collision (and F3+B) can interact with the visual Hydra parts. ob_torso is subdivided into
three compact AABBs because vanilla EntityDimensions cannot represent a rotated 3.5x8.4375
horizontal rectangle.
"""
from __future__ import annotations
import json, math, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
GEO = ROOT / 'src/main/resources/assets/bossmystrix/geo/entity/hydra.geo.json'
ANIM = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json'
OUT = ROOT / 'src/main/java/com/bossmystrix/hydra/generated/GeneratedMultipartHitboxes.java'
BBMODEL = ROOT / 'reference/hydra/lr_hydra.bbmodel'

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
    if not channel: return []
    if isinstance(channel, list):
        return [(0.0, tuple(float(x) for x in channel), 'linear')]
    out=[]
    for k,v in channel.items():
        raw, interp=unwrap(v)
        out.append((float(k), tuple(float(x) for x in raw), interp or 'linear'))
    return sorted(out, key=lambda q:q[0])

def sample_track(channel,t):
    tr=track(channel)
    if not tr: return None
    if t <= tr[0][0]: return tr[0][1]
    if t >= tr[-1][0]: return tr[-1][1]
    for i in range(len(tr)-1):
        t1,v1,interp=tr[i]; t2,v2,_=tr[i+1]
        if t1 <= t <= t2:
            u=0.0 if t2==t1 else (t-t1)/(t2-t1)
            if interp == 'step': return v1
            if interp == 'catmullrom':
                v0=tr[max(0,i-1)][1]; v3=tr[min(len(tr)-1,i+2)][1]
                return tuple(catmull(v0[k],v1[k],v2[k],v3[k],u) for k in range(3))
            return tuple(v1[k]+(v2[k]-v1[k])*u for k in range(3))
    return tr[-1][1]

def channel_value(anim,bone,channel,t):
    data=(anim.get('bones') or {}).get(bone,{}).get(channel)
    return sample_track(data,t)

def composite_channel(overlay,bone,channel,overlay_t,base_t):
    v=channel_value(overlay,bone,channel,overlay_t) if overlay else None
    if v is not None: return v
    return channel_value(BASE,bone,channel,base_t)

def baked_pivot(name):
    p=[float(x) for x in bones[name].get('pivot',[0,0,0])]
    return (-p[0]/16.0,p[1]/16.0,p[2]/16.0)

def baked_base_rot(name):
    r=[float(x) for x in bones[name].get('rotation',[0,0,0])]
    return (math.radians(-r[0]),math.radians(-r[1]),math.radians(r[2]))

def baked_anim_rot(v):
    if v is None: return (0.,0.,0.)
    return (math.radians(-v[0]),math.radians(-v[1]),math.radians(v[2]))

def render_pos(v):
    if v is None: return (0.,0.,0.)
    return (-v[0]/16.0,v[1]/16.0,v[2]/16.0)

def chain(name):
    out=[]
    while name:
        if name not in bones: raise KeyError(name)
        out.append(name); name=parents.get(name)
    return list(reversed(out))

def full_bone_transform(M,name,overlay,overlay_t,base_t):
    p=baked_pivot(name)
    pos=render_pos(composite_channel(overlay,name,'position',overlay_t,base_t))
    br=baked_base_rot(name)
    ar=baked_anim_rot(composite_channel(overlay,name,'rotation',overlay_t,base_t))
    r=(br[0]+ar[0],br[1]+ar[1],br[2]+ar[2])
    M=mul(M,trans(pos)); M=mul(M,trans(p)); M=mul(M,rz(r[2])); M=mul(M,ry(r[1])); M=mul(M,rx(r[0])); M=mul(M,trans((-p[0],-p[1],-p[2])))
    return M

def sample(anim_name,bone_name,overlay_t,base_t):
    overlay=anims[f'animation.hydra.{anim_name}'] if anim_name else None
    nodes=chain(bone_name)
    M=ident()
    for name in nodes[:-1]:
        M=full_bone_transform(M,name,overlay,overlay_t,base_t)
    target=nodes[-1]
    pos=render_pos(composite_channel(overlay,target,'position',overlay_t,base_t))
    M=mul(M,trans(pos))
    p=baked_pivot(target)
    v=[p[0],p[1],p[2],1.]
    return tuple(sum(M[row][i]*v[i] for i in range(4)) for row in range(3))

def sample_point(anim_name,bone_name,point,overlay_t,base_t):
    """Transform an arbitrary Blockbench-space point by a helper bone's full parent chain.

    Unlike sample(), this includes the target bone rotation because points away from the pivot
    must rotate with the helper. That distinction matters for ob_torso: its original helper cube
    is deliberately offset from the helper pivot.
    """
    overlay=anims[f'animation.hydra.{anim_name}'] if anim_name else None
    M=ident()
    for name in chain(bone_name):
        M=full_bone_transform(M,name,overlay,overlay_t,base_t)
    # Original .bbmodel X already matches baked_pivot() after the converter's Gecko X mirror is undone.
    v=[point[0]/16.0, point[1]/16.0, point[2]/16.0, 1.]
    return tuple(sum(M[row][i]*v[i] for i in range(4)) for row in range(3))

def find_outliner_node(nodes, target):
    for node in nodes:
        if not isinstance(node, dict):
            continue
        if node.get('name') == target:
            return node
        found=find_outliner_node(node.get('children',[]), target)
        if found is not None:
            return found
    return None

def helper_cube_bounds(helper_name):
    """Read the authoritative ModelEngine helper cube from the original .bbmodel."""
    source=json.loads(BBMODEL.read_text(encoding='utf-8'))
    elements={e.get('uuid'):e for e in source.get('elements',[]) if e.get('uuid')}
    node=find_outliner_node(source.get('outliner',[]), helper_name)
    if node is None:
        raise RuntimeError(f'Missing original helper bone in bbmodel: {helper_name}')
    cubes=[elements[c] for c in node.get('children',[]) if isinstance(c,str) and c in elements]
    if len(cubes) != 1:
        raise RuntimeError(f'Expected exactly one helper cube for {helper_name}, found {len(cubes)}')
    cube=cubes[0]
    lo=tuple(float(x) for x in cube['from']); hi=tuple(float(x) for x in cube['to'])
    return lo,hi

def fmt(v):
    if abs(v)<5e-8: v=0.0
    return f'{v:.6f}'

def vec(v): return '{'+','.join(fmt(x) for x in v)+'}'

def data_class_java(class_name, frames):
    lines=[
        'package com.bossmystrix.hydra.generated.multipart;',
        '',
        '/** AUTO-GENERATED multipart hurtbox samples. Do not edit by hand. */',
        f'public final class {class_name} {{',
        '    public static final double[][][] FRAMES = {'
    ]
    for frame in frames:
        lines.append('        {'+','.join(vec(v) for v in frame)+'},')
    lines.extend([
        '    };',
        f'    private {class_name}() {{}}',
        '}',
        ''
    ])
    return '\n'.join(lines)

HEAD_BONES={h:[f'ob_neck_7_head_{h}',f'ob_neck_5_head_{h}',f'ob_neck_2_head_{h}',f'ob_head_head_{h}'] for h in range(1,6)}
TAIL_BONES=[f'ob_tail_{i}' for i in range(2,8)]
BODY_BONE='ob_torso'
for n in sum(HEAD_BONES.values(),[]) + TAIL_BONES + [BODY_BONE]:
    if n not in bones: raise RuntimeError(f'Missing original ModelEngine helper bone in generated geometry: {n}')

# ob_torso is 56x68x135 px. A vanilla entity box cannot be rectangular in X/Z or rotate,
# so R13 subdivides its long Z axis into three compact, yaw-following proxy boxes.
# Using three centers keeps the union close to the original 8.4375-block length without the
# gross 5.3125x5.3125 square approximation previously used by the owner entity.
body_lo,body_hi=helper_cube_bounds(BODY_BONE)
body_size=tuple(body_hi[i]-body_lo[i] for i in range(3))
if tuple(round(x,6) for x in body_size) != (56.0,68.0,135.0):
    raise RuntimeError(f'Unexpected ob_torso dimensions: {body_size}')
BODY_POINTS=[]
for fraction in (1/6,3/6,5/6):
    BODY_POINTS.append((
        (body_lo[0]+body_hi[0])*0.5,
        (body_lo[1]+body_hi[1])*0.5,
        body_lo[2] + body_size[2]*fraction,
    ))

# 4 second passive loop = 80 ticks.
PASSIVE_TICKS=80
head_passive={h:[[sample(None,b,0.0,t/20.0) for b in HEAD_BONES[h]] for t in range(PASSIVE_TICKS)] for h in range(1,6)}
tail_passive=[[sample(None,b,0.0,t/20.0) for b in TAIL_BONES] for t in range(PASSIVE_TICKS)]
body_passive=[[sample_point(None,BODY_BONE,p,0.0,t/20.0) for p in BODY_POINTS] for t in range(PASSIVE_TICKS)]

def body_clip(anim_name):
    key=f'animation.hydra.{anim_name}'
    length=float(anims[key].get('animation_length',4.0))
    ticks=round(length*20)
    return [[sample_point(anim_name,BODY_BONE,p,t/20.0,t/20.0) for p in BODY_POINTS] for t in range(ticks+1)]

# Body controller clips that materially move the torso. Tail-right only animates the tail partition.
# Turn clips loop in GeckoLib; exclude the duplicated end frame so the server period is exactly 60 ticks.
body_turn_left=body_clip('turn_left')[:-1]
body_turn_right=body_clip('turn_right')[:-1]
body_stomp_left=body_clip('stomp_left')
body_stomp_right=body_clip('stomp_right')
body_tail_left=body_clip('layer.tail_swipe_left_body')
body_leap_left=body_clip('layer.leap_turn_left_body')
body_leap_right=body_clip('layer.leap_turn_right_body')
body_head_break=body_clip('head_break')

# Active head overlays. Use exact source animation duration; fallback channels continue the passive loop.
head_bite={}
head_flame={}
for h in range(1,6):
    an=f'head_{h}_bite'; length=float(anims[f'animation.hydra.{an}'].get('animation_length',2.5))
    ticks=round(length*20)
    head_bite[h]=[[sample(an,b,t/20.0,t/20.0) for b in HEAD_BONES[h]] for t in range(ticks+1)]
for h in (1,4):
    an=f'head_{h}_flamethrower'; length=float(anims[f'animation.hydra.{an}'].get('animation_length',5.0))
    ticks=round(length*20)
    head_flame[h]=[[sample(an,b,t/20.0,t/20.0) for b in HEAD_BONES[h]] for t in range(ticks+1)]

# Tail swipe helpers; the source clips are 2.25 sec = 45 ticks.
tail_left=[[sample('tail_swipe_left',b,t/20.0,t/20.0) for b in TAIL_BONES] for t in range(46)]
tail_right=[[sample('tail_swipe_right',b,t/20.0,t/20.0) for b in TAIL_BONES] for t in range(46)]

# Leap-turn clips animate the whole rig; helper bones inherit their transforms.
leap_left_head={h:[[sample('leap_turn_left',b,t/20.0,t/20.0) for b in HEAD_BONES[h]] for t in range(61)] for h in range(1,6)}
leap_right_head={h:[[sample('leap_turn_right',b,t/20.0,t/20.0) for b in HEAD_BONES[h]] for t in range(61)] for h in range(1,6)}
leap_left_tail=[[sample('leap_turn_left',b,t/20.0,t/20.0) for b in TAIL_BONES] for t in range(61)]
leap_right_tail=[[sample('leap_turn_right',b,t/20.0,t/20.0) for b in TAIL_BONES] for t in range(61)]

# Java methods have a 64 KiB bytecode limit. R10 emitted every numeric sample into a
# single class, making its static initializer (<clinit>) too large for javac. R13 emits
# one data holder class per animation clip and keeps the public facade tiny.
DATA_DIR = ROOT / 'src/main/java/com/bossmystrix/hydra/generated/multipart'
DATA_DIR.mkdir(parents=True, exist_ok=True)
for stale in DATA_DIR.glob('GeneratedMultipartData*.java'):
    stale.unlink()

clips=[]
def add_clip(symbol, frames):
    class_name='GeneratedMultipartData' + ''.join(part.title() for part in symbol.lower().split('_'))
    clips.append((symbol,class_name,frames))
    (DATA_DIR/f'{class_name}.java').write_text(data_class_java(class_name,frames),encoding='utf-8')

add_clip('BODY_PASSIVE',body_passive)
add_clip('BODY_TURN_LEFT',body_turn_left)
add_clip('BODY_TURN_RIGHT',body_turn_right)
add_clip('BODY_STOMP_LEFT',body_stomp_left)
add_clip('BODY_STOMP_RIGHT',body_stomp_right)
add_clip('BODY_TAIL_LEFT',body_tail_left)
add_clip('BODY_LEAP_LEFT',body_leap_left)
add_clip('BODY_LEAP_RIGHT',body_leap_right)
add_clip('BODY_HEAD_BREAK',body_head_break)
for h in range(1,6):
    add_clip(f'HEAD_{h}_PASSIVE',head_passive[h])
    add_clip(f'HEAD_{h}_BITE',head_bite[h])
for h in (1,4):
    add_clip(f'HEAD_{h}_FLAME',head_flame[h])
for h in range(1,6):
    add_clip(f'HEAD_{h}_LEAP_LEFT',leap_left_head[h])
    add_clip(f'HEAD_{h}_LEAP_RIGHT',leap_right_head[h])
add_clip('TAIL_PASSIVE',tail_passive)
add_clip('TAIL_LEAP_LEFT',leap_left_tail)
add_clip('TAIL_LEAP_RIGHT',leap_right_tail)
add_clip('TAIL_LEFT',tail_left)
add_clip('TAIL_RIGHT',tail_right)

imports='\n'.join(f'import com.bossmystrix.hydra.generated.multipart.{class_name};' for _,class_name,_ in clips)
aliases='\n'.join(f'    private static final double[][][] {symbol} = {class_name}.FRAMES;' for symbol,class_name,_ in clips)

java=f'''package com.bossmystrix.hydra.generated;

{imports}
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** AUTO-GENERATED from the original ModelEngine ob_* helper bones. R13 multipart hurtbox facade. */
public final class GeneratedMultipartHitboxes {{
    public static final int BODY_PASSIVE_MOTION = 0;
    public static final int BODY_TURN_LEFT_MOTION = 1;
    public static final int BODY_TURN_RIGHT_MOTION = 2;
    public static final int BODY_STOMP_LEFT_MOTION = 3;
    public static final int BODY_STOMP_RIGHT_MOTION = 4;
    public static final int BODY_TAIL_LEFT_MOTION = 5;
    public static final int BODY_LEAP_LEFT_MOTION = 6;
    public static final int BODY_LEAP_RIGHT_MOTION = 7;
    public static final int BODY_HEAD_BREAK_MOTION = 8;
    public static final int MOTION_PASSIVE = 0;
    public static final int MOTION_BITE = 1;
    public static final int MOTION_FLAME = 2;
    public static final int MOTION_LEAP_LEFT = 3;
    public static final int MOTION_LEAP_RIGHT = 4;
    public static final int TAIL_PASSIVE_MOTION = 0;
    public static final int TAIL_LEFT_MOTION = 1;
    public static final int TAIL_RIGHT_MOTION = 2;
    public static final int TAIL_LEAP_LEFT_MOTION = 3;
    public static final int TAIL_LEAP_RIGHT_MOTION = 4;

{aliases}

    /** segment: 0=front, 1=middle, 2=rear thirds of the original ob_torso helper. */
    public static Vec3 body(int segment, int passiveTick, int motion, int actionTick) {{
        segment = Mth.clamp(segment, 0, 2);
        double[][][] frames = switch (motion) {{
            case BODY_TURN_LEFT_MOTION -> BODY_TURN_LEFT;
            case BODY_TURN_RIGHT_MOTION -> BODY_TURN_RIGHT;
            case BODY_STOMP_LEFT_MOTION -> BODY_STOMP_LEFT;
            case BODY_STOMP_RIGHT_MOTION -> BODY_STOMP_RIGHT;
            case BODY_TAIL_LEFT_MOTION -> BODY_TAIL_LEFT;
            case BODY_LEAP_LEFT_MOTION -> BODY_LEAP_LEFT;
            case BODY_LEAP_RIGHT_MOTION -> BODY_LEAP_RIGHT;
            case BODY_HEAD_BREAK_MOTION -> BODY_HEAD_BREAK;
            default -> null;
        }};
        if (frames != null) {{
            // Turn is a looping controller state without a combat action timer; use the global tick phase.
            int frame = (motion == BODY_TURN_LEFT_MOTION || motion == BODY_TURN_RIGHT_MOTION)
                ? Math.floorMod(passiveTick, frames.length)
                : Mth.clamp(actionTick, 0, frames.length - 1);
            return v(frames[frame][segment]);
        }}
        return v(BODY_PASSIVE[Math.floorMod(passiveTick, {PASSIVE_TICKS})][segment]);
    }}

    /** segment: 0=neck7, 1=neck5, 2=neck2, 3=head. */
    public static Vec3 head(int head, int segment, int passiveTick, int motion, int actionTick) {{
        segment = Mth.clamp(segment, 0, 3);
        int p = Math.floorMod(passiveTick, {PASSIVE_TICKS});
        if (motion == MOTION_BITE) {{
            double[][][] frames = switch (head) {{
                case 1 -> HEAD_1_BITE; case 2 -> HEAD_2_BITE; case 3 -> HEAD_3_BITE;
                case 4 -> HEAD_4_BITE; case 5 -> HEAD_5_BITE; default -> null;
            }};
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }}
        if (motion == MOTION_FLAME) {{
            double[][][] frames = head == 1 ? HEAD_1_FLAME : head == 4 ? HEAD_4_FLAME : null;
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }}
        if (motion == MOTION_LEAP_LEFT || motion == MOTION_LEAP_RIGHT) {{
            double[][][] frames = switch (head) {{
                case 1 -> motion == MOTION_LEAP_LEFT ? HEAD_1_LEAP_LEFT : HEAD_1_LEAP_RIGHT;
                case 2 -> motion == MOTION_LEAP_LEFT ? HEAD_2_LEAP_LEFT : HEAD_2_LEAP_RIGHT;
                case 3 -> motion == MOTION_LEAP_LEFT ? HEAD_3_LEAP_LEFT : HEAD_3_LEAP_RIGHT;
                case 4 -> motion == MOTION_LEAP_LEFT ? HEAD_4_LEAP_LEFT : HEAD_4_LEAP_RIGHT;
                case 5 -> motion == MOTION_LEAP_LEFT ? HEAD_5_LEAP_LEFT : HEAD_5_LEAP_RIGHT;
                default -> null;
            }};
            if (frames != null) return v(frames[Mth.clamp(actionTick, 0, frames.length - 1)][segment]);
        }}
        double[][][] passive = switch (head) {{
            case 1 -> HEAD_1_PASSIVE; case 2 -> HEAD_2_PASSIVE; case 3 -> HEAD_3_PASSIVE;
            case 4 -> HEAD_4_PASSIVE; case 5 -> HEAD_5_PASSIVE; default -> HEAD_1_PASSIVE;
        }};
        return v(passive[p][segment]);
    }}

    /** segment: 0..5 maps ob_tail_2..ob_tail_7. */
    public static Vec3 tail(int segment, int passiveTick, int motion, int actionTick) {{
        segment = Mth.clamp(segment, 0, 5);
        if (motion == TAIL_LEFT_MOTION)
            return v(TAIL_LEFT[Mth.clamp(actionTick, 0, TAIL_LEFT.length - 1)][segment]);
        if (motion == TAIL_RIGHT_MOTION)
            return v(TAIL_RIGHT[Mth.clamp(actionTick, 0, TAIL_RIGHT.length - 1)][segment]);
        if (motion == TAIL_LEAP_LEFT_MOTION)
            return v(TAIL_LEAP_LEFT[Mth.clamp(actionTick, 0, TAIL_LEAP_LEFT.length - 1)][segment]);
        if (motion == TAIL_LEAP_RIGHT_MOTION)
            return v(TAIL_LEAP_RIGHT[Mth.clamp(actionTick, 0, TAIL_LEAP_RIGHT.length - 1)][segment]);
        return v(TAIL_PASSIVE[Math.floorMod(passiveTick, {PASSIVE_TICKS})][segment]);
    }}

    public static String headBoneName(int head, int segment) {{
        return switch (Mth.clamp(segment,0,3)) {{
            case 0 -> "ob_neck_7_head_" + head; case 1 -> "ob_neck_5_head_" + head;
            case 2 -> "ob_neck_2_head_" + head; default -> "ob_head_head_" + head;
        }};
    }}
    public static String tailBoneName(int segment) {{ return "ob_tail_" + (Mth.clamp(segment,0,5) + 2); }}

    private static Vec3 v(double[] a) {{ return new Vec3(a[0],a[1],a[2]); }}
    private GeneratedMultipartHitboxes() {{}}
}}
'''
OUT.parent.mkdir(parents=True,exist_ok=True)
OUT.write_text(java,encoding='utf-8')
print(f'generated facade {OUT.relative_to(ROOT)} size={OUT.stat().st_size} bytes')
print(f'generated {len(clips)} split data classes in {DATA_DIR.relative_to(ROOT)}')
print('largest data source:', max((q.stat().st_size,q.name) for q in DATA_DIR.glob('GeneratedMultipartData*.java')))
print('body helper px size:', body_size, 'segment points:', BODY_POINTS)
print('body passive frame0:', body_passive[0])
print('head passive frame0:', {h: head_passive[h][0][3] for h in range(1,6)})
print('tail passive frame0:', tail_passive[0])
