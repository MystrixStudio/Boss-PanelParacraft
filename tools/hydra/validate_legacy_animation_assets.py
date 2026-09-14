#!/usr/bin/env python3
"""Validate all four LittleRoom 4.10 bbmodel animation resources against generated GeckoLib JSON."""
import importlib.util, json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
TOOLS=ROOT/'tools/hydra'
spec=importlib.util.spec_from_file_location('conv',TOOLS/'convert_bbmodel.py')
conv=importlib.util.module_from_spec(spec); spec.loader.exec_module(conv)

MODELS={
 'lr_hydra':('entity/hydra','hydra'),
 'lr_hydra_head':('entity/hydra_head','hydra_head'),
 'lr_hydra_ground_break':('entity/hydra_ground_break','hydra_ground_break'),
 'lr_hydra_parts':('entity/hydra_parts','hydra_parts'),
}

def un(v): return v.get('post',v.get('pre')) if isinstance(v,dict) else v

def main():
 total=bad=0
 for src,(rel,ident) in MODELS.items():
  model=json.loads((ROOT/f'reference/hydra/{src}.bbmodel').read_text(encoding='utf-8-sig'))
  if not conv.uses_legacy_keyframe_directions(model):
   raise SystemExit(f'{src}: expected legacy <5 source, got {model.get("meta",{}).get("format_version")}')
  generated=json.loads((ROOT/f'src/main/resources/assets/bossmystrix/animations/{rel}.animation.json').read_text())['animations']
  rebase=conv.passive_t0_rotation_rebase(model) if src=='lr_hydra' else {}
  checked=errors=0
  for anim in model.get('animations',[]):
   ga=generated.get(f'animation.{ident}.{anim["name"]}')
   if ga is None:
    errors+=1; continue
   for animator in anim.get('animators',{}).values():
    if animator.get('type')!='bone': continue
    for kf in animator.get('keyframes',[]):
     ch=kf.get('channel')
     if ch not in ('rotation','position','scale'): continue
     key=str(conv.clean_num(float(kf.get('time',0))))
     actual=un(ga.get('bones',{}).get(animator.get('name'),{}).get(ch,{}).get(key))
     expected=conv.transform_anim_vec(ch,(kf.get('data_points') or [{}])[-1],rebase.get(animator.get('name')) if ch=='rotation' else None,legacy_directions=True)
     checked+=1
     if actual!=expected: errors+=1
  total+=checked; bad+=errors
  print(f'{src}: format={model.get("meta",{}).get("format_version")} checked={checked} errors={errors}')
 if bad: raise SystemExit(f'FAIL: total={total} errors={bad}')
 print(f'PASS: all legacy animation assets match generated GeckoLib JSON; total_keyframes={total}')

if __name__=='__main__': main()
