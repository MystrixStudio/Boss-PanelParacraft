#!/usr/bin/env python3
import importlib.util, json, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
CONVERTER = ROOT / 'tools' / 'hydra' / 'convert_bbmodel.py'
spec = importlib.util.spec_from_file_location('bossmystrix_bbmodel_converter', CONVERTER)
bb = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bb)

source = ROOT / 'reference' / 'bomb' / 'bomba.geo.bbmodel'
model = json.loads(source.read_text(encoding='utf-8-sig'))

# Blockbench 5 stores group properties in a top-level groups[] table and keeps only uuid/children
# nodes in outliner[]. Normalize that modern representation into the embedded-group structure used
# by the source-faithful BossMystrix converter.
groups_by_uuid = {g.get('uuid'): g for g in model.get('groups', []) if g.get('uuid')}
def expand_group(node):
    if isinstance(node, str):
        return node
    if not isinstance(node, dict):
        return node
    base = dict(groups_by_uuid.get(node.get('uuid'), {}))
    base.update({k: v for k, v in node.items() if k != 'children'})
    base['children'] = [expand_group(child) for child in node.get('children', [])]
    return base
model['outliner'] = [expand_group(node) for node in model.get('outliner', [])]
out = ROOT / 'src' / 'main' / 'resources' / 'assets' / 'bossmystrix'
tex = out / 'textures' / 'entity' / 'bomb' / 'bomb.png'
aw, ah, placements = bb.build_atlas(model, 'bomba', tex)
geo = bb.convert_geometry(model, 'bomb', aw, ah, placements)
bb.validate_geometry_uv(geo, 'bomb')
anim = bb.convert_animations(model, 'bomb')

# Preserve the authored Blockbench/Bedrock animation ids exactly. The generic converter prefixes
# the source name because the old Hydra source uses short names; this bomb source already contains
# fully-qualified animation.mystrix_bomba.* names.
renamed = {}
for generated_name, body in anim['animations'].items():
    prefix = 'animation.bomb.'
    original = generated_name[len(prefix):] if generated_name.startswith(prefix) else generated_name
    renamed[original] = body
anim['animations'] = renamed

gp = out / 'geo' / 'entity' / 'bomb.geo.json'
ap = out / 'animations' / 'entity' / 'bomb.animation.json'
gp.parent.mkdir(parents=True, exist_ok=True)
ap.parent.mkdir(parents=True, exist_ok=True)
gp.write_text(json.dumps(geo, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
ap.write_text(json.dumps(anim, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
print(f'bomb: atlas={aw}x{ah} bones={len(geo["minecraft:geometry"][0]["bones"])} animations={list(anim["animations"].keys())}')
