# Hydra animation architecture (R5)

The LittleRoom Hydra is not a single-animation-at-a-time rig. The original ModelEngine configuration
uses a persistent `passive` state at priority 1 while default `idle` animates torso/legs. Attack and
body states are priority overlays. Porting all states into one GeckoLib controller is therefore
incorrect: starting a body action would stop `passive`, returning the long neck hierarchy to bind
pose.

R5 maps that behavior to concurrent GeckoLib controllers. `idle_base` owns the source `idle`
animation (25 body/leg bones), while `passive_p1` continuously owns the source `passive` animation
(58 head/neck/tail bones). The remaining controllers are registered in increasing source priority so
the more specific/later controller wins when two authored animations touch the same bone.

```
idle_base    persistent  body/legs
passive_p1   persistent  all necks/heads/tail
spot_p2      overlay
head1 p2     bite/flame
head2 p3     bite
head3 p4     bite
head4 p5     bite/flame
head5 p6     bite
turn/body p7 overlay
tail_p8      overlay
leap_p9      full authored override
death_p10    terminal full authored override
```

## Dismemberment

All `hydra_heads_0..7.geo.json` resources use the same 170-bone hierarchy. A severed mask removes
only render cubes from the distal cut subtree and replaces the correct proximal neck bone cubes with
the original `neck_end` stump mesh. Bones are never deleted, reparented or repivoted at runtime.

This mirrors ModelEngine `changepart`/`partvis`: visibility/mesh changes while the armature stays
stable. It also means `passive` can keep animating the surviving heads without GeckoLib changing its
bone universe during an active animation.

Before severing a head, its bite/flamethrower timeline and trigger controller are stopped. The
`head_break` source animation itself is body/legs-only (25 bones), so the persistent `passive_p1`
layer is intentionally allowed to continue driving the surviving head chains while the body reacts.

## Validation

Run:

```powershell
python tools/hydra/convert_bbmodel.py
python tools/hydra/generate_head_variants.py
python tools/hydra/generate_combat_anchors.py
python tools/hydra/validate_animation_fidelity.py
```

The fidelity validator checks all 23 animations and all 3963 source bone keyframes, including
channel, timestamp, transformed vector and Catmull-Rom interpolation. The head-variant generator
fails if any mask changes the base armature.

In game:

```mcfunction
/bossmystrix debug watch on
/bossmystrix debug anim
/bossmystrix debug anim reset
```

`anim reset` is a development recovery operation: it clears transient overlays but intentionally
keeps `idle_base` and `passive_p1`; it also refuses to reset the death animation through the entity
method.
