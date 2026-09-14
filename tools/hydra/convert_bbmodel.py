#!/usr/bin/env python3
import base64, io, json, math, pathlib, sys
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / 'reference/hydra'
OUT = ROOT / 'src/main/resources/assets/bossmystrix'

MODELS = {
    'lr_hydra': ('entity/hydra', 'hydra'),
    'lr_hydra_head': ('entity/hydra_head', 'hydra_head'),
    'lr_hydra_ground_break': ('entity/hydra_ground_break', 'hydra_ground_break'),
    'lr_hydra_parts': ('entity/hydra_parts', 'hydra_parts'),
}


def load_model(name):
    return json.loads((SRC / f'{name}.bbmodel').read_text(encoding='utf-8-sig'))


def decode_texture(t):
    src = t.get('source', '')
    if src.startswith('data:image'):
        raw = base64.b64decode(src.split(',', 1)[1])
        return Image.open(io.BytesIO(raw)).convert('RGBA')
    p = pathlib.Path(t.get('path', ''))
    if p.exists():
        return Image.open(p).convert('RGBA')
    raise RuntimeError(f"Cannot decode texture {t.get('name')}")


def next_pow2(n):
    p = 1
    while p < n: p <<= 1
    return p


def shelf_pack(images):
    # Deterministic power-of-two shelf packing; models here fit easily in 1024x1024.
    items = sorted(images.items(), key=lambda kv: (-kv[1].height, -kv[1].width, kv[0]))
    target_w = next_pow2(max(max(img.width for _, img in items), int(math.sqrt(sum(img.width*img.height for _, img in items)))))
    target_w = max(256, min(2048, target_w))
    while True:
        x=y=row_h=0; placements={}; max_x=0
        ok=True
        for idx,img in items:
            if x + img.width > target_w:
                y += row_h; x=0; row_h=0
            if y + img.height > 2048:
                ok=False; break
            placements[idx]=(x,y)
            x += img.width; row_h=max(row_h,img.height); max_x=max(max_x,x)
        if ok:
            h=next_pow2(y+row_h)
            if h <= 2048:
                return next_pow2(max_x), h, placements
        target_w *= 2
        if target_w > 2048: raise RuntimeError('Texture atlas exceeds 2048x2048')


def build_atlas(model, model_name, out_texture_path):
    # Determine which texture indices are actually referenced by renderable cube faces.
    used=set()
    for e in model.get('elements', []):
        if e.get('type') != 'cube': continue
        for face in e.get('faces', {}).values():
            idx=face.get('texture')
            if isinstance(idx, int): used.add(idx)
    images={i:decode_texture(model['textures'][i]) for i in sorted(used)}
    if not images:
        images={0:Image.new('RGBA',(16,16),(255,255,255,255))}
    w,h,placements=shelf_pack(images)
    atlas=Image.new('RGBA',(w,h),(0,0,0,0))
    for i,img in images.items(): atlas.alpha_composite(img, placements[i])
    out_texture_path.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out_texture_path)

    # ModelEngine's lr_hydra_e.png is an emissive overlay for lr_hydra.png (index 0).
    if model_name == 'lr_hydra':
        glow=Image.new('RGBA',(w,h),(0,0,0,0))
        emissive_idx=next((i for i,t in enumerate(model['textures']) if t.get('name')=='lr_hydra_e.png'), None)
        if emissive_idx is not None and 0 in placements:
            em=decode_texture(model['textures'][emissive_idx])
            glow.alpha_composite(em, placements[0])
        glow.save(out_texture_path.with_name(out_texture_path.stem + '_glowmask.png'))
    return w,h,placements


def collect_hierarchy(model):
    elements={e['uuid']:e for e in model.get('elements',[])}
    groups=[]
    element_parent={}
    group_by_uuid={}
    def walk(nodes,parent=None):
        for n in nodes:
            if isinstance(n,str):
                if n in elements: element_parent[n]=parent
            elif isinstance(n,dict):
                g=dict(n); g['_parent']=parent
                groups.append(g); group_by_uuid[g['uuid']]=g
                walk(g.get('children',[]),g['uuid'])
    walk(model.get('outliner',[]))
    return elements,groups,element_parent,group_by_uuid


def vec3(v, default=0.0):
    if not v: return [default,default,default]
    return [float(v[0]),float(v[1]),float(v[2])]


def clean_num(x):
    if abs(x-round(x))<1e-9: return int(round(x))
    return round(float(x), 6)


def clean_vec(v): return [clean_num(x) for x in v]


def uses_legacy_keyframe_directions(model):
    """Blockbench project format <5 stores animation X position and X/Y rotation inverted.

    LittleRoom's source files are bbmodel 4.10. Blockbench 5 fixed these stored keyframe
    directions, so 4.x values must be treated as legacy serialized values rather than the
    editor-space values used by modern projects.
    """
    raw = str((model.get('meta') or {}).get('format_version', '0'))
    try:
        major = int(raw.split('.', 1)[0])
    except (TypeError, ValueError):
        major = 0
    return major < 5


def passive_t0_rotation_rebase(model):
    """
    Return the raw Blockbench t=0 passive rotation for every passive bone.

    LittleRoom's ModelEngine source is a Blockbench `free` project, not an already-exported
    Bedrock/GeckoLib project. GeckoLib 4's JSON loader itself converts JSON rotations with
    (-X, -Y, +Z). The previous converter pre-applied the same sign conversion, which cancelled
    it at runtime and left the long neck chains using the wrong rotation convention.

    R8 bakes passive t=0 into the geometry rest pose for the 58 passive bones, and exports every
    animation on those bones as a delta from that rest pose. This has two benefits:
      * GeckoLib's actual internal rotations match the ModelEngine/free-format pose convention.
      * Any controller reset/fallback returns to the authored elevated passive pose rather than
        the straight horizontal bind pose.
    """
    passive = next((a for a in model.get('animations', []) if a.get('name') == 'passive'), None)
    if passive is None:
        return {}

    out = {}
    for animator in passive.get('animators', {}).values():
        if animator.get('type') != 'bone':
            continue
        for kf in animator.get('keyframes', []):
            if kf.get('channel') != 'rotation' or abs(float(kf.get('time', 0))) > 1e-9:
                continue
            point = (kf.get('data_points') or [{}])[-1]
            try:
                out[animator.get('name')] = [float(point.get(axis, 0)) for axis in ('x', 'y', 'z')]
            except (TypeError, ValueError):
                pass
            break
    return out


def convert_geometry(model, identifier, atlas_w, atlas_h, placements, rotation_rebase=None, model_origin_rebase=None):
    elements, groups, element_parent, group_by_uuid=collect_hierarchy(model)
    rotation_rebase = rotation_rebase or {}
    model_origin_rebase = model_origin_rebase or [0.0, 0.0, 0.0]

    def shift_model_point(v):
        return [v[i] - model_origin_rebase[i] for i in range(3)]

    cubes_by_parent={}
    for uid,p in element_parent.items(): cubes_by_parent.setdefault(p,[]).append(elements[uid])
    bones=[]
    for g in groups:
        if g.get('export') is False: continue
        bone={'name':g['name']}
        parent=g.get('_parent')
        if parent and parent in group_by_uuid: bone['parent']=group_by_uuid[parent]['name']
        origin=vec3(g.get('origin'))
        bone['pivot']=clean_vec(shift_model_point([-origin[0],origin[1],origin[2]]))
        rot=vec3(g.get('rotation'))
        if g['name'] in rotation_rebase:
            # R8 legacy-4.10 rest-pose rebase. Static group rotations are editor-space values,
            # so the normal GeckoLib JSON geometry representation is S(base)=(-X,-Y,+Z).
            # Passive keyframes in bbmodel 4.10 are already serialized with the legacy S()
            # direction. To bake passive t=0 into GeckoLib's initial snapshot, JSON must be:
            #
            #   S(base + S(passiveStored)) == S(base) + passiveStored
            #
            # This matters for bones such as jaws that have a non-zero bind rotation.
            off=rotation_rebase[g['name']]
            base_json=[-rot[0],-rot[1],rot[2]]
            rebased=[base_json[i]+off[i] for i in range(3)]
            if any(abs(x)>1e-9 for x in rebased): bone['rotation']=clean_vec(rebased)
        elif any(abs(x)>1e-9 for x in rot):
            bone['rotation']=clean_vec([-rot[0],-rot[1],rot[2]])
        cube_out=[]
        for c in cubes_by_parent.get(g['uuid'],[]):
            if c.get('visibility') is False or c.get('export') is False: continue
            fr=vec3(c.get('from')); to=vec3(c.get('to'))
            size=[to[i]-fr[i] for i in range(3)]
            co={
                'origin':clean_vec(shift_model_point([-to[0],fr[1],fr[2]])),
                'size':clean_vec(size)
            }
            inflate=float(c.get('inflate',0) or 0)
            if abs(inflate)>1e-9: co['inflate']=clean_num(inflate)
            crot=vec3(c.get('rotation'))
            if any(abs(x)>1e-9 for x in crot):
                corig=vec3(c.get('origin'))
                co['pivot']=clean_vec(shift_model_point([-corig[0],corig[1],corig[2]]))
                co['rotation']=clean_vec([-crot[0],-crot[1],crot[2]])
            uvobj={}
            for direction,face in c.get('faces',{}).items():
                tidx=face.get('texture')
                uv=face.get('uv')
                if not isinstance(tidx,int) or tidx not in placements or not uv: continue
                ox,oy=placements[tidx]
                u1,v1,u2,v2=[float(x) for x in uv]
                entry={'uv':clean_vec([u1+ox,v1+oy]),'uv_size':clean_vec([u2-u1,v2-v1])}
                if face.get('rotation'):
                    entry['uv_rotation']=int(face['rotation'])
                uvobj[direction]=entry
            # Cubes without a texture index are ModelEngine helper volumes (hitboxes/OBBs),
            # not renderable mesh. GeckoLib 4.8.x requires every baked cube to have a UV
            # definition; retaining these helpers as cubes causes UVUnion == null during
            # resource reload. Keep the bone itself for gameplay anchors, but drop the
            # untextured cube from render geometry.
            if not uvobj:
                continue
            co['uv']=uvobj
            cube_out.append(co)
        if cube_out: bone['cubes']=cube_out
        bones.append(bone)
    # Orphan render cubes are not expected in this pack. Do not emit untextured
    # orphan helper volumes: GeckoLib cannot bake a cube with no UV mapping.
    # If a future source model contains a real orphan render cube, the converter should
    # be extended to build its face UVs explicitly instead of silently fabricating them.
    return {
      'format_version':'1.12.0',
      'minecraft:geometry':[{
        'description':{
          'identifier':f'geometry.{identifier}',
          'texture_width':atlas_w,'texture_height':atlas_h,
          'visible_bounds_width':64,
          'visible_bounds_height':32,
          'visible_bounds_offset':[0,8,0]
        },
        'bones':bones
      }]
    }


def validate_geometry_uv(geo, label='geometry'):
    """Fail generation if any emitted GeckoLib cube lacks a non-empty UV definition."""
    bad=[]
    for geometry in geo.get('minecraft:geometry', []):
        for bone in geometry.get('bones', []):
            for idx, cube in enumerate(bone.get('cubes', []) or []):
                uv=cube.get('uv')
                if uv is None or (isinstance(uv, dict) and not uv):
                    bad.append(f"bone={bone.get('name','<unnamed>')} cube={idx}")
    if bad:
        sample='; '.join(bad[:12])
        raise RuntimeError(f"{label}: emitted {len(bad)} cube(s) without UV data: {sample}")


def parse_val(v):
    try: return float(v)
    except Exception: return v


def transform_anim_vec(channel, p, rotation_offset=None, legacy_directions=False):
    x,y,z=(parse_val(p.get('x',0)),parse_val(p.get('y',0)),parse_val(p.get('z',0)))
    if all(isinstance(q,(int,float)) for q in (x,y,z)):
        if legacy_directions:
            # bbmodel <5 serialized keyframes with X position and X/Y rotation already inverted.
            # GeckoLib applies its own Bedrock rotation conversion while baking, therefore the
            # correct JSON for legacy files is the stored vector itself. For rebased passive
            # bones, subtract the stored passive t=0 so GeckoLib adds the residual to the new
            # initial snapshot. Position is emitted raw for the same legacy-direction reason.
            if channel=='rotation' and rotation_offset is not None:
                return [clean_num(x-rotation_offset[0]), clean_num(y-rotation_offset[1]), clean_num(z-rotation_offset[2])]
            if channel in ('rotation','position','scale'):
                return [clean_num(x),clean_num(y),clean_num(z)]

        # Modern/current bbmodel editor-space -> GeckoLib/Bedrock JSON conversion.
        if channel=='rotation': return [clean_num(-x),clean_num(-y),clean_num(z)]
        if channel=='position': return [clean_num(-x),clean_num(y),clean_num(z)]
        if channel=='scale': return [clean_num(x),clean_num(y),clean_num(z)]
    return [x,y,z]


def convert_animations(model, identifier, rotation_rebase=None):
    rotation_rebase = rotation_rebase or {}
    legacy_directions = uses_legacy_keyframe_directions(model)
    out={'format_version':'1.8.0','animations':{}}
    for anim in model.get('animations',[]):
        name=f'animation.{identifier}.{anim["name"]}'
        a={'animation_length':clean_num(float(anim.get('length',0) or 0))}
        loop=anim.get('loop')
        if loop=='loop': a['loop']=True
        elif loop=='hold': a['loop']='hold_on_last_frame'
        bones={}
        for _, animator in anim.get('animators',{}).items():
            if animator.get('type')!='bone': continue
            b={}
            by_channel={}
            for kf in animator.get('keyframes',[]): by_channel.setdefault(kf.get('channel'),[]).append(kf)
            for ch,kfs in by_channel.items():
                if ch not in ('rotation','position','scale'): continue
                kfs=sorted(kfs,key=lambda k:float(k.get('time',0)))
                channel_data={}
                for kf in kfs:
                    points=kf.get('data_points') or [{}]
                    p=points[-1]
                    v=transform_anim_vec(
                        ch, p,
                        rotation_rebase.get(animator.get('name')) if ch == 'rotation' else None,
                        legacy_directions=legacy_directions
                    )
                    t=clean_num(float(kf.get('time',0)))
                    interp=kf.get('interpolation','linear')
                    key=str(t)
                    if interp in ('catmullrom','bezier'):
                        # GeckoLib/Bedrock understands catmullrom. Bezier is sampled as linear here; current pack uses catmullrom.
                        if interp=='catmullrom': channel_data[key]={'post':v,'lerp_mode':'catmullrom'}
                        else: channel_data[key]=v
                    else: channel_data[key]=v
                b[ch]=channel_data
            if b: bones[animator.get('name')]=b
        if bones: a['bones']=bones
        out['animations'][name]=a
    return out


def main():
    for src_name,(asset_rel,identifier) in MODELS.items():
        model=load_model(src_name)
        tex_path=OUT/'textures'/f'{asset_rel}.png'
        aw,ah,placements=build_atlas(model,src_name,tex_path)
        rotation_rebase = passive_t0_rotation_rebase(model) if src_name == 'lr_hydra' else {}
        if src_name == 'lr_hydra' and len(rotation_rebase) != 58:
            raise RuntimeError(f'Expected 58 passive rotation bones for Hydra rest-pose rebase, got {len(rotation_rebase)}')

        # ModelEngine spawns the detached-head blueprint at the cut modelpart. The source head
        # blueprint keeps world/model coordinates from the full Hydra, so its root pivot is
        # [0,26,58] instead of [0,0,0]. GeckoLib does not automatically normalize that root;
        # without rebasing, the visual head renders several blocks away from its physical entity
        # (the exact floating hitbox bug seen in R8). Recenter all geometry pivots/cubes around
        # the root cut pivot while leaving animation deltas untouched.
        model_origin_rebase = None
        if src_name == 'lr_hydra_head':
            top_groups = [n for n in model.get('outliner', []) if isinstance(n, dict) and n.get('export') is not False]
            if not top_groups:
                raise RuntimeError('Detached head has no exported root group to rebase')
            root_origin = vec3(top_groups[0].get('origin'))
            model_origin_rebase = [-root_origin[0], root_origin[1], root_origin[2]]
            print('lr_hydra_head: rebasing GeckoLib model origin by', model_origin_rebase, 'from root', top_groups[0].get('name'))

        geo=convert_geometry(model,identifier,aw,ah,placements,rotation_rebase,model_origin_rebase)
        validate_geometry_uv(geo, src_name)
        anim=convert_animations(model,identifier,rotation_rebase)
        gp=OUT/'geo'/f'{asset_rel}.geo.json'; gp.parent.mkdir(parents=True,exist_ok=True)
        ap=OUT/'animations'/f'{asset_rel}.animation.json'; ap.parent.mkdir(parents=True,exist_ok=True)
        gp.write_text(json.dumps(geo,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
        ap.write_text(json.dumps(anim,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
        print(f'{src_name}: atlas {aw}x{ah}, bones={len(geo["minecraft:geometry"][0]["bones"])}, animations={len(anim["animations"])}')

if __name__=='__main__': main()
