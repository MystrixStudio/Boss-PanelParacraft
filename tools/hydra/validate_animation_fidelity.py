#!/usr/bin/env python3
"""Verify that the generated GeckoLib animation JSON preserves every Hydra Blockbench keyframe."""
import importlib.util
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / 'tools/hydra'
SRC = ROOT / 'reference/hydra/lr_hydra.bbmodel'
OUT = ROOT / 'src/main/resources/assets/bossmystrix/animations/entity/hydra.animation.json'

spec = importlib.util.spec_from_file_location('conv', TOOLS / 'convert_bbmodel.py')
conv = importlib.util.module_from_spec(spec)
spec.loader.exec_module(conv)


def norm_time(v):
    return str(conv.clean_num(float(v)))


def generated_vector(value):
    if isinstance(value, dict) and 'post' in value:
        return value['post'], value.get('lerp_mode')
    return value, None


def expected_bedrock_vector(channel, point, rotation_offset=None, legacy_directions=False):
    # Independent oracle. bbmodel <5 stores animation X position and X/Y rotation already
    # inverted; modern files store editor-space values. The source Hydra is format 4.10.
    raw = []
    for axis in ('x', 'y', 'z'):
        try:
            raw.append(float(point.get(axis, 0)))
        except Exception:
            raw.append(point.get(axis, 0))
    x, y, z = raw
    if all(isinstance(v, (int, float)) for v in raw):
        if legacy_directions:
            if channel == 'rotation' and rotation_offset is not None:
                return [conv.clean_num(x-rotation_offset[0]), conv.clean_num(y-rotation_offset[1]), conv.clean_num(z-rotation_offset[2])]
            if channel in ('rotation', 'position', 'scale'):
                return [conv.clean_num(x), conv.clean_num(y), conv.clean_num(z)]
        if channel == 'rotation': return [conv.clean_num(-x), conv.clean_num(-y), conv.clean_num(z)]
        if channel == 'position': return [conv.clean_num(-x), conv.clean_num(y), conv.clean_num(z)]
        if channel == 'scale': return [conv.clean_num(x), conv.clean_num(y), conv.clean_num(z)]
    return raw


def main():
    src = json.loads(SRC.read_text(encoding='utf-8-sig'))
    out = json.loads(OUT.read_text(encoding='utf-8'))['animations']
    rotation_rebase = conv.passive_t0_rotation_rebase(src)
    legacy_directions = conv.uses_legacy_keyframe_directions(src)
    if len(rotation_rebase) != 58:
        raise SystemExit(f'Expected 58 passive rebase bones, got {len(rotation_rebase)}')
    errors = []
    checked = 0

    expected_names = {f'animation.hydra.{a["name"]}' for a in src.get('animations', [])}
    actual_names = set(out)
    missing = expected_names - actual_names
    if missing:
        errors.append(f'animation-name mismatch missing={sorted(missing)}')
    layer_names = {name for name in actual_names if name.startswith("animation.hydra.layer.")}
    unexpected = actual_names - expected_names - layer_names
    if unexpected:
        errors.append(f'unexpected generated animations={sorted(unexpected)}')

    for anim in src.get('animations', []):
        name = f'animation.hydra.{anim["name"]}'
        generated = out.get(name)
        if generated is None:
            continue
        if abs(float(generated.get('animation_length', 0)) - float(anim.get('length', 0))) > 1e-6:
            errors.append(f'{name}: length source={anim.get("length")} generated={generated.get("animation_length")}')
        source_loop = anim.get('loop')
        expected_loop = True if source_loop == 'loop' else ('hold_on_last_frame' if source_loop == 'hold' else None)
        actual_loop = generated.get('loop')
        if expected_loop != actual_loop:
            errors.append(f'{name}: loop source={source_loop!r} generated={actual_loop!r}')

        gbones = generated.get('bones', {})
        for animator in anim.get('animators', {}).values():
            if animator.get('type') != 'bone':
                continue
            bone_name = animator.get('name')
            source_keyframes = [k for k in animator.get('keyframes', []) if k.get('channel') in ('rotation','position','scale')]
            if not source_keyframes:
                continue
            if bone_name not in gbones:
                errors.append(f'{name}: missing generated bone animator {bone_name}')
                continue
            for kf in source_keyframes:
                channel = kf['channel']
                key = norm_time(kf.get('time', 0))
                channel_map = gbones[bone_name].get(channel, {})
                if key not in channel_map:
                    errors.append(f'{name}/{bone_name}/{channel}: missing time {key}')
                    continue
                points = kf.get('data_points') or [{}]
                expected = expected_bedrock_vector(channel, points[-1], rotation_rebase.get(bone_name) if channel == 'rotation' else None, legacy_directions=legacy_directions)
                actual, lerp = generated_vector(channel_map[key])
                checked += 1
                if actual != expected:
                    errors.append(f'{name}/{bone_name}/{channel}@{key}: vector expected={expected} actual={actual}')
                interp = kf.get('interpolation', 'linear')
                if interp == 'catmullrom' and lerp != 'catmullrom':
                    errors.append(f'{name}/{bone_name}/{channel}@{key}: lost catmullrom interpolation')
                if interp != 'catmullrom' and lerp == 'catmullrom':
                    errors.append(f'{name}/{bone_name}/{channel}@{key}: unexpected catmullrom interpolation')

    # Validate the animation layering contract extracted from the original ModelEngine pack.
    # These checks catch the exact class of regression that made the necks snap to bind pose:
    # idle owns torso/legs, passive owns all head/neck/tail chains, and head_break is body-only.
    source_by_name = {a.get('name'): a for a in src.get('animations', [])}

    def animated_bones(anim_name):
        anim = source_by_name.get(anim_name, {})
        return {
            animator.get('name')
            for animator in anim.get('animators', {}).values()
            if animator.get('type') == 'bone' and any(
                k.get('channel') in ('rotation', 'position', 'scale')
                for k in animator.get('keyframes', [])
            )
        }

    idle_bones = animated_bones('idle')
    passive_bones = animated_bones('passive')
    break_bones = animated_bones('head_break')
    death_bones = animated_bones('death')
    leap_left_bones = animated_bones('leap_turn_left')
    leap_right_bones = animated_bones('leap_turn_right')

    if len(idle_bones) != 25:
        errors.append(f'layer-contract: idle expected 25 body/leg bones, got {len(idle_bones)}')
    if len(passive_bones) != 58:
        errors.append(f'layer-contract: passive expected 58 neck/head/tail bones, got {len(passive_bones)}')
    if idle_bones & passive_bones:
        errors.append(f'layer-contract: idle/passive unexpectedly overlap: {sorted(idle_bones & passive_bones)}')
    if len(break_bones) != 25 or any(name and (name.startswith('neck_') or name.startswith('head_')) for name in break_bones):
        errors.append('layer-contract: head_break must remain body/legs-only; neck/head bones were found or count changed')
    if len(death_bones) != 83:
        errors.append(f'layer-contract: death expected full 83-bone authored set, got {len(death_bones)}')
    if len(leap_left_bones) != 83 or len(leap_right_bones) != 83:
        errors.append(f'layer-contract: leap turns expected full 83-bone authored set, got left={len(leap_left_bones)} right={len(leap_right_bones)}')

    # R7 adds one full 83-bone base layer on top of the 36 diagnostic/compatibility slices.
    # Runtime uses base_idle_passive as the permanent pose source and p=2..10 as overlays.
    if len(layer_names) != 37:
        errors.append(f'layer-contract: expected 37 generated layers (36 slices + base), got {len(layer_names)}')
    base_generated = out.get('animation.hydra.layer.base_idle_passive', {}).get('bones', {})
    if len(base_generated) != 83:
        errors.append(f'layer-contract: base_idle_passive expected 83 bones, got {len(base_generated)}')
    for h in range(1, 6):
        expected = {name for name in passive_bones if name.endswith(f'_head_{h}')}
        generated_layer = set(out.get(f'animation.hydra.layer.passive_head_{h}', {}).get('bones', {}))
        if generated_layer != expected:
            errors.append(f'layer-contract: passive_head_{h} mismatch expected={len(expected)} actual={len(generated_layer)}')
    tail_expected = {f'tail_{i}' for i in range(1, 9)}
    tail_generated = set(out.get('animation.hydra.layer.passive_tail', {}).get('bones', {}))
    if tail_generated != tail_expected:
        errors.append(f'layer-contract: passive_tail mismatch expected={sorted(tail_expected)} actual={sorted(tail_generated)}')

    print('layer_contract='
          f'idle:{len(idle_bones)} passive:{len(passive_bones)} '
          f'head_break:{len(break_bones)} death:{len(death_bones)} '
          f'leapL:{len(leap_left_bones)} leapR:{len(leap_right_bones)}')

    print(f'animations={len(actual_names)} keyframes_checked={checked} errors={len(errors)}')
    if errors:
        for error in errors[:100]:
            print('ERROR:', error)
        raise SystemExit(1)
    print(f'PASS: generated GeckoLib Hydra animation data preserves all source keyframes; legacy_directions={legacy_directions} and R8 rest-pose rebase are validated.')


if __name__ == '__main__':
    main()
