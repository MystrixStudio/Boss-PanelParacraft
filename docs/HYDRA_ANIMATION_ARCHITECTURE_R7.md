# Hydra animation architecture — R7

## Root cause fixed

The source ModelEngine setup runs two 4-second base states continuously:

- `idle`: 25 body/leg bones
- `passive`: 58 neck/head/tail bones

The two sets are disjoint and together cover the 83 authored animated bones. R6 translated the
passive set into multiple always-running GeckoLib controllers. Although the JSON keyframes were
correct, that architecture made the final neck pose sensitive to controller processing/reset
semantics and the model could visibly return toward the long straight bind chains.

R7 generates `animation.hydra.layer.base_idle_passive`, a single 83-bone 4-second loop containing
the exact JSON bone tracks of both source animations. It is always controller #1.

Higher-priority controllers then mirror the source ModelEngine priorities:

- base: `idle + passive`
- p2: `spot_player`, head 1 bite/flamethrower
- p3: head 2 bite
- p4: head 3 bite
- p5: head 4 bite/flamethrower
- p6: head 5 bite
- p7: turn, stomp, head break
- p8: tail swipe
- p9: leap turn
- p10: death

Controllers are registered broad-to-specific, so a higher priority attack only replaces bones
actually authored by that animation. When it ends, the permanent 83-bone base is already present.
No synthetic Y-offset or hand-authored neck correction is used.

## Pose semantic validation

`tools/hydra/validate_base_pose_semantics.py` reconstructs the t=0 hierarchical model pose from
the emitted GeckoLib geometry and base animation. Current head pivot heights are:

- H1: 137.834 model units = 8.615 blocks
- H2: 176.484 model units = 11.030 blocks
- H3: 127.191 model units = 7.949 blocks
- H4: 221.838 model units = 13.865 blocks
- H5: 117.453 model units = 7.341 blocks

This proves the authored/passive asset data describes elevated heads. If the runtime ever shows a
head near the bind line again, `/bossmystrix debug anim` plus the startup asset preflight can now
distinguish a runtime controller fault from bad exported keyframes.

## Severed-head recoil

The original YAML triggers `state{land;cd=10}` and `LR_HYDRA_recoil{cd=10}` on `~onTimer:1
?onground`. R7 therefore does not treat landing as a one-shot: while the detached head remains on
the ground it increments a synced landing-event serial every 10 ticks, retriggers `land`, and the
client applies the radius-12 recoil for every serial edge until the entity is removed after 70
grounded ticks.

## Why overlay `transitionTicks` is zero

ModelEngine's `li`/`lo` are layer transitions: the state blends against whatever lower-priority
state is already posing the bone. GeckoLib's ordinary non-additive controller reset is different:
when that controller stops, its transition target is the model default/bind transform. On this Hydra
that is dangerous because a neck's bind chain is long and almost straight.

For R7, `base` is therefore permanently active and every higher-priority controller uses a zero
Gecko transition. The LittleRoom one-shot animations already carry the authored neutral first/last
keyframes, and when an overlay becomes inactive the next render pass exposes the exact base
`idle + passive` pose rather than a bind-pose reset.
