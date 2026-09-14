# Hydra multipart hurtboxes (R10)

R10 reconstructs the original ModelEngine `ob_*` helper rig as server-authoritative invisible
child entities. They exist because the parent Hydra AABB alone cannot represent five moving necks,
five heads, and a long animated tail.

## Runtime parts

A full Hydra owns 26 proxies:

- 4 per head × 5 heads = 20: `ob_neck_7`, `ob_neck_5`, `ob_neck_2`, `ob_head`
- 6 tail proxies: `ob_tail_2..7`

H1/H3/H5 lose all four proxies when severed. H2/H4 never sever in the original pack and keep theirs.

## Damage

`HydraPartEntity.hurt` forwards to `HydraEntity.hurtFromPart`. The original source does not declare
part-specific damage multipliers, so R10 uses 1.0x. The hit position is retained for blood FX and
debug logs. Same-tick duplicate damage from one direct source is rejected to prevent explosions from
multiplying through multiple child proxies.

## Animation following

Centers are generated from the original helper bones using the same GeckoLib-compatible transform
pipeline used by the combat anchors. Runtime tracks:

- passive
- each head bite
- H1/H4 flamethrower
- tail swipe left/right
- leap-turn left/right

## Debug

Enable vanilla hitbox rendering with `F3+B`, then run:

`/bossmystrix debug hitboxes`

A healthy full Hydra reports `26/26`. Each severed H1/H3/H5 reduces expected/active by 4.
With `/bossmystrix debug watch on`, successful proxy hits emit `PART_HIT` messages.
