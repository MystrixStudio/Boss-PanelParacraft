# Hydra body hurtboxes (R13)

## Root problem

The owner `EntityType` previously used `.sized(5.3125f, 5.3125f)`. In vanilla, one width controls both X and Z, so that produced a `5.3125 × 5.3125 × 5.3125` AABB. It did not match the original ModelEngine torso helper.

The authoritative `ob_torso` cube in `reference/hydra/lr_hydra.bbmodel` is:

- X: 56 px = 3.5 blocks
- Y: 68 px = 4.25 blocks
- Z: 135 px = 8.4375 blocks

Its cube center is also offset from the `ob_torso` bone pivot, so sampling only the helper pivot would be incorrect.

## R13 reconstruction

Minecraft entity boxes are axis-aligned and cannot have independent X/Z dimensions. R13 therefore splits the original long torso helper into three equal longitudinal sample points. Each point owns a `3.5 × 4.25` proxy box.

At the base pose the generated local centers are approximately:

- front: `(-0.1667, 4.1983, 0.5866)`
- middle: `(-0.1667, 4.1983, 3.3991)`
- rear: `(-0.1667, 4.1983, 6.2116)`

The three-box union preserves the exact 3.5-block torso width and covers about 9.125 blocks longitudinally, only ~8.1% longer than the original 8.4375-block OBB. This is substantially closer than the former square owner AABB, which was ~51.8% too wide on X and ~37.0% too short on Z.

`HydraMath.localToWorld` rotates the three centers with the Hydra yaw, so the chain follows the body direction even though each individual vanilla AABB remains axis-aligned.

## Animation tracking

`generate_multipart_hitboxes.py` now samples arbitrary points inside `ob_torso`, not only helper pivots. Torso proxies follow:

- idle/passive
- turn left/right
- stomp left/right
- tail swipe left body layer
- leap-turn left/right body layers
- head break

Turning uses a resettable server-side animation phase clock so entering a turn does not inherit an unrelated global tick phase.

## Owner AABB

The owner entity is reduced to `3.5 × 2.0`. This is intentionally a low physics/grounding footprint rather than the damageable torso. The animated multipart entities provide the actual body hurt volume.

## Runtime count

Full health: 29 multipart proxies.

- 3 torso
- 20 head/neck
- 6 tail

Severing H1/H3/H5 removes four proxies per severed head.
