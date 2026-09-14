#!/usr/bin/env python3
"""Generate GeckoLib support layers from the original Hydra animations.

R7 runtime uses one permanent 83-bone base clip made from the authored 25-bone `idle` and
58-bone `passive` animations. Both source clips are four seconds long and disjoint, so merging
them preserves their exact timing while guaranteeing the entire base pose is applied by ONE
GeckoLib controller. The older per-partition slices remain generated for diagnostics/reference,
but combat now overlays the original p=2..10 animations directly in controller priority order.
"""
from __future__ import annotations
import json, pathlib, copy

ROOT = pathlib.Path(__file__).resolve().parents[2]
PATH = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json'
root = json.loads(PATH.read_text(encoding='utf-8'))
anims = root['animations']

HEAD_BONES = {
    h: {name for name in anims['animation.hydra.passive']['bones'] if name.endswith(f'_head_{h}')}
    for h in range(1, 6)
}
TAIL_BONES = {f'tail_{i}' for i in range(1, 9)}
BODY_BONES = set(anims['animation.hydra.idle']['bones'])

# Sanity: passive must partition cleanly into 5x10 head bones + 8 tail bones.
passive_bones = set(anims['animation.hydra.passive']['bones'])
assert set().union(*HEAD_BONES.values(), TAIL_BONES) == passive_bones, (
    'passive partition mismatch', passive_bones - set().union(*HEAD_BONES.values(), TAIL_BONES))

def subset(source: str, target: str, allowed: set[str], loop=None):
    src = anims[source]
    out = {k: copy.deepcopy(v) for k, v in src.items() if k != 'bones'}
    out['bones'] = {k: copy.deepcopy(v) for k, v in src.get('bones', {}).items() if k in allowed}
    if loop is not None:
        if loop: out['loop'] = True
        else: out.pop('loop', None)
    anims[target] = out
    return len(out['bones'])


# Permanent base layer: ModelEngine actually keeps idle (body/legs) and passive (necks/heads/tail)
# active together. Both authored clips are 4 seconds long and touch disjoint bones, so merge them
# into ONE GeckoLib animation. This is deliberately preferable to five separate always-running
# head controllers: a single base controller guarantees the whole 83-bone authored pose is applied
# before any higher-priority overlay.
idle_src = anims['animation.hydra.idle']
passive_src = anims['animation.hydra.passive']
assert idle_src.get('animation_length') == passive_src.get('animation_length') == 4, 'base clips must remain 4s'
assert set(idle_src.get('bones', {})).isdisjoint(set(passive_src.get('bones', {}))), 'idle/passive bones must be disjoint'
base_bones = copy.deepcopy(idle_src.get('bones', {}))
base_bones.update(copy.deepcopy(passive_src.get('bones', {})))
anims['animation.hydra.layer.base_idle_passive'] = {
    'animation_length': 4,
    'loop': True,
    'bones': base_bones,
}
assert len(base_bones) == 83, f'expected full authored base rig (83 bones), got {len(base_bones)}'

# Permanent ModelEngine p=1 base layers.
for h in range(1, 6):
    subset('animation.hydra.passive', f'animation.hydra.layer.passive_head_{h}', HEAD_BONES[h], True)
subset('animation.hydra.passive', 'animation.hydra.layer.passive_tail', TAIL_BONES, True)

# p=2 spot_player split so each persistent controller can run its own slice.
for h in range(1, 6):
    subset('animation.hydra.spot_player', f'animation.hydra.layer.spot_head_{h}', HEAD_BONES[h], False)
subset('animation.hydra.spot_player', 'animation.hydra.layer.spot_tail', TAIL_BONES, False)

# p=8 tail-left includes torso in source; split its torso contribution from tail contribution.
subset('animation.hydra.tail_swipe_left', 'animation.hydra.layer.tail_swipe_left_body', BODY_BONES, False)
subset('animation.hydra.tail_swipe_left', 'animation.hydra.layer.tail_swipe_left_tail', TAIL_BONES, False)
subset('animation.hydra.tail_swipe_right', 'animation.hydra.layer.tail_swipe_right_tail', TAIL_BONES, False)

# p=9 leap and death own the full authored rig. Split across persistent controllers.
for base in ('leap_turn_left', 'leap_turn_right', 'death'):
    src = f'animation.hydra.{base}'
    subset(src, f'animation.hydra.layer.{base}_body', BODY_BONES, False)
    for h in range(1, 6):
        subset(src, f'animation.hydra.layer.{base}_head_{h}', HEAD_BONES[h], False)
    subset(src, f'animation.hydra.layer.{base}_tail', TAIL_BONES, False)

# Validate no layer writes outside its partition.
checks = []
for h in range(1, 6):
    checks += [
        (f'animation.hydra.layer.passive_head_{h}', HEAD_BONES[h]),
        (f'animation.hydra.layer.spot_head_{h}', HEAD_BONES[h]),
    ]
    for base in ('leap_turn_left','leap_turn_right','death'):
        checks.append((f'animation.hydra.layer.{base}_head_{h}', HEAD_BONES[h]))
checks += [
    ('animation.hydra.layer.passive_tail', TAIL_BONES),
    ('animation.hydra.layer.spot_tail', TAIL_BONES),
    ('animation.hydra.layer.tail_swipe_left_tail', TAIL_BONES),
    ('animation.hydra.layer.tail_swipe_right_tail', TAIL_BONES),
    ('animation.hydra.layer.tail_swipe_left_body', BODY_BONES),
]
for base in ('leap_turn_left','leap_turn_right','death'):
    checks += [
        (f'animation.hydra.layer.{base}_body', BODY_BONES),
        (f'animation.hydra.layer.{base}_tail', TAIL_BONES),
    ]
for name, allowed in checks:
    actual=set(anims[name].get('bones',{}))
    assert actual <= allowed, f'{name} writes outside partition: {actual-allowed}'
    assert actual, f'{name} has no bones'

PATH.write_text(json.dumps(root, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(f'generated layered animations in {PATH.relative_to(ROOT)}')
print('body bones', len(BODY_BONES), 'tail bones', len(TAIL_BONES), 'head bones', {h:len(v) for h,v in HEAD_BONES.items()})
print('base_idle_passive bones', len(anims['animation.hydra.layer.base_idle_passive']['bones']))
print('total animations', len(anims))
