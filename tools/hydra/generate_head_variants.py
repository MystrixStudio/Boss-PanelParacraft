#!/usr/bin/env python3
import copy, importlib.util, json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / 'tools/hydra'
RES = ROOT / 'src/main/resources/assets/bossmystrix'

spec = importlib.util.spec_from_file_location('conv', TOOLS / 'convert_bbmodel.py')
conv = importlib.util.module_from_spec(spec)
spec.loader.exec_module(conv)

CUTS = {
    1: ('neck_4_head_1', 'neck_5_head_1'),
    3: ('neck_6_head_3', 'neck_7_head_3'),
    5: ('neck_5_head_5', 'neck_6_head_5'),
}

def children_map(bones):
    out = {}
    for b in bones:
        p = b.get('parent')
        if p:
            out.setdefault(p, []).append(b['name'])
    return out

def descendants(root, children):
    found = set()
    stack = [root]
    while stack:
        n = stack.pop()
        if n in found: continue
        found.add(n)
        stack.extend(children.get(n, ()))
    return found


def skeleton_signature(doc):
    bones = doc['minecraft:geometry'][0]['bones']
    return [
        (b.get('name'), b.get('parent'), tuple(b.get('pivot', ())), tuple(b.get('rotation', ())))
        for b in bones
    ]

def validate_skeleton_invariant(base, variant, label):
    """All head-mask resources must share one armature; only their rendered cubes may differ."""
    expected = skeleton_signature(base)
    actual = skeleton_signature(variant)
    if actual != expected:
        for i, (a, b) in enumerate(zip(expected, actual)):
            if a != b:
                raise RuntimeError(f'{label}: skeleton mismatch at bone index {i}: expected={a!r} actual={b!r}')
        raise RuntimeError(f'{label}: skeleton size/order mismatch: expected={len(expected)} actual={len(actual)}')

def shift_cube(cube, delta):
    c = copy.deepcopy(cube)
    dx,dy,dz = delta
    c['origin'] = [conv.clean_num(c['origin'][0]+dx), conv.clean_num(c['origin'][1]+dy), conv.clean_num(c['origin'][2]+dz)]
    if 'pivot' in c:
        c['pivot'] = [conv.clean_num(c['pivot'][0]+dx), conv.clean_num(c['pivot'][1]+dy), conv.clean_num(c['pivot'][2]+dz)]
    return c

def main():
    geo_path = RES / 'geo/entity/hydra.geo.json'
    geo = json.loads(geo_path.read_text(encoding='utf-8'))
    geometry = geo['minecraft:geometry'][0]
    bones = geometry['bones']

    # Extend main atlas vertically and place the original neck_end texture in the lower half.
    main_tex_path = RES / 'textures/entity/hydra.png'
    main = Image.open(main_tex_path).convert('RGBA')
    glow_path = RES / 'textures/entity/hydra_glowmask.png'
    glow = Image.open(glow_path).convert('RGBA')

    parts_model = conv.load_model('lr_hydra_parts')
    neck_end = conv.decode_texture(parts_model['textures'][0])

    atlas = Image.new('RGBA', (1024, 1024), (0,0,0,0))
    atlas.paste(main, (0,0), main)
    atlas.paste(neck_end, (0,512), neck_end)
    atlas.save(main_tex_path)

    glow_atlas = Image.new('RGBA', (1024,1024), (0,0,0,0))
    glow_atlas.paste(glow, (0,0), glow)
    glow_atlas.save(glow_path)

    geometry['description']['texture_width'] = 1024
    geometry['description']['texture_height'] = 1024

    # Convert neck_end cubes straight into coordinates/UVs of the expanded Hydra atlas.
    parts_elements = {e['uuid']:e for e in parts_model.get('elements',[]) if e.get('type','cube') == 'cube'}
    parts_group = next(g for g in parts_model['outliner'] if isinstance(g,dict) and g.get('name') == 'neck_end')
    _o=conv.vec3(parts_group.get('origin',[0,0,0])); source_pivot=conv.clean_vec([-_o[0],_o[1],_o[2]])
    # parts texture 0 (neck_end) -> lower atlas; texture 1 (neck) -> existing main neck texture region.
    placements = {0:(0,512), 1:(768,0)}
    stump_cubes = []
    for child in parts_group.get('children',[]):
        if isinstance(child,str) and child in parts_elements:
            c = parts_elements[child]
            fr=conv.vec3(c.get('from')); to=conv.vec3(c.get('to'))
            co={'origin':conv.clean_vec([-to[0],fr[1],fr[2]]),'size':conv.clean_vec([to[i]-fr[i] for i in range(3)])}
            inflate=float(c.get('inflate',0) or 0)
            if abs(inflate)>1e-9: co['inflate']=conv.clean_num(inflate)
            crot=conv.vec3(c.get('rotation'))
            if any(abs(x)>1e-9 for x in crot):
                corig=conv.vec3(c.get('origin'))
                co['pivot']=conv.clean_vec([-corig[0],corig[1],corig[2]])
                co['rotation']=conv.clean_vec([-crot[0],-crot[1],crot[2]])
            uvobj={}
            for direction,face in c.get('faces',{}).items():
                tidx=face.get('texture'); uv=face.get('uv')
                if not isinstance(tidx,int) or tidx not in placements or not uv: continue
                ox,oy=placements[tidx]; u1,v1,u2,v2=[float(x) for x in uv]
                entry={'uv':conv.clean_vec([u1+ox,v1+oy]),'uv_size':conv.clean_vec([u2-u1,v2-v1])}
                if face.get('rotation'): entry['uv_rotation']=int(face['rotation'])
                uvobj[direction]=entry
            if uvobj: co['uv']=uvobj
            stump_cubes.append(co)

    by_name = {b['name']:b for b in bones}
    children = children_map(bones)

    for mask in range(8):
        variant = copy.deepcopy(geo)
        vg = variant['minecraft:geometry'][0]
        vbones = vg['bones']
        vby = {b['name']:b for b in vbones}
        remove = set()

        for bit, head in enumerate((1,3,5)):
            if not (mask & (1 << bit)):
                continue
            cut_root, target = CUTS[head]
            remove |= descendants(cut_root, children)
            target_bone = vby[target]
            target_pivot = target_bone['pivot']
            delta = [target_pivot[i] - source_pivot[i] for i in range(3)]
            target_bone['cubes'] = [shift_cube(c, delta) for c in stump_cubes]

        # IMPORTANT: never remove bones from a live GeckoLib entity variant.  The original
        # ModelEngine changepart/partvis operation changes visibility/mesh, not the armature.
        # GeckoLib animation controllers keep per-bone snapshots; swapping to a model with a
        # different hierarchy while an animation is running can leave the remaining necks in
        # stale transforms. Keep every bone, parent and pivot identical across all 8 masks and
        # only strip the render cubes from the severed distal subtree.
        for bone in vbones:
            if bone['name'] in remove:
                bone.pop('cubes', None)

        out = RES / f'geo/entity/hydra_heads_{mask}.geo.json'
        conv.validate_geometry_uv(variant, out.name)
        validate_skeleton_invariant(geo, variant, out.name)
        out.write_text(json.dumps(variant,indent=2,ensure_ascii=False)+'\n', encoding='utf-8')
        visible_cubes = sum(len(b.get('cubes', []) or []) for b in vbones)
        print(out.name, 'bones=', len(vg['bones']), 'visible_cubes=', visible_cubes)

    # Keep base resource equivalent to mask 0 for tools/users that expect hydra.geo.json.
    conv.validate_geometry_uv(geo, geo_path.name)
    geo_path.write_text(json.dumps(geo,indent=2,ensure_ascii=False)+'\n', encoding='utf-8')

if __name__ == '__main__':
    main()
