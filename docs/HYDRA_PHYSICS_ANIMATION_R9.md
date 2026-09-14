# Hydra R9 — detached-head physics and animation partitions

## Detached head

The source MythicMob uses an `ARMOR_STAND`, summons it at a Hydra neck modelpart and runs `throw{v=4;vy=4}`. A standalone Fabric entity therefore needs actual world movement; merely storing `deltaMovement` is not enough for this custom no-AI prop.

R9 owns the ballistic server tick:

```text
spawn at cut anchor
    ↓
initial outward + upward velocity
    ↓
gravity 0.08
    ↓
Entity.move(SELF, velocity)
    ↓
world collision / onGround
    ↓
LAND + recoil
    ↓
every 10 grounded ticks: LAND + recoil
    ↓
70 grounded ticks: discard
```

The entity is transient (`noSave`) and has a leak guard for pathological void/custom-dimension cases.

## Why the R8 hitbox was separated from the rendered head

`lr_hydra_head.bbmodel` is not authored at standalone world origin. Its top-level root `neck_3_head_4` uses origin `[0,26,58]` because it was extracted from the full Hydra armature.

R9 subtracts that root origin from every standalone-head bone pivot and cube origin. The generated `hydra_head.geo.json` therefore has:

```json
{"name":"neck_3_head_4","pivot":[0,0,0]}
```

The shape/hierarchy is unchanged; only the standalone coordinate frame is normalized. The entity position, F3+B hitbox origin, tear particles and rendered cut point now share the same origin.

## Hydra animation continuity

The 83 animated runtime bones are owned by seven non-overlapping controllers:

```text
body   25
head1  10
head2  10
head3  10
head4  10
head5  10
tail    8
-------
       83 unique bones
```

Each controller is persistent and always returns a fallback animation. One-shot triggers replace only that partition. This avoids the visible sequence `attack → STOP/bind pose → passive` that caused R8 animation jerks.

Examples:

```text
head3 passive → head_3_bite → head3 passive
body idle     → stomp_left  → body idle
body+heads+tail fallbacks → leap slices → respective fallbacks
```

## Runtime diagnostics

Use:

```mcfunction
/bossmystrix debug severed spawn
/bossmystrix debug severed
/bossmystrix debug watch on
```

A healthy test head should show increasing/decreasing Y and non-zero vertical velocity while airborne, `onGround=true` after collision, `groundTicks` increasing, and then disappear at 70 grounded ticks.

If old test entities are present:

```mcfunction
/bossmystrix hydra clearpieces
```
