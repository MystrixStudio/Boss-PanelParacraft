# LittleRoom Submarine — native Fabric transport port

This feature is intentionally independent from the Hydra/Boss implementation. Its common code
lives under `com.bossmystrix.submarine` and its client code under
`com.bossmystrix.submarine.client`.

## IDs

- Entity: `bossmystrix:submarine`
- Capsule item: `bossmystrix:submarine_capsule`
- Capsule projectile: `bossmystrix:submarine_capsule_projectile`

## Usage

Give the deployment item with:

```mcfunction
/give @s bossmystrix:submarine_capsule
```

The capsule is throwable and deploys the submarine on impact. The original source debug broadcast
`WATER` is preserved on capsule impact.

Direct spawn for testing:

```mcfunction
/summon bossmystrix:submarine ~ ~ ~
```

Enter by interacting with the submarine from above its origin/upper hatch area.

## Controls

- Forward / reverse: normal forward/back keys.
- Steer: left/right keys. Steering is yaw-only; there is no lateral strafe.
- Ascend: hold jump while looking upward (pitch < -5 degrees).
- Descend: hold jump while looking downward (pitch > +5 degrees).
- Exit: sneak. The custom exit sequence begins immediately and requests dismount after the
  source pack's 7-tick delay when the custom input reaches the server; vanilla rider dismount
  behavior can still complete earlier depending on the client/server riding path.

## Source behavior represented

- Persistent, silent, invulnerable, collidable transport.
- 2.5 x 2.5 block native entity hitbox corresponding to the source 40x40x40 ModelEngine helper.
- Every-tick overlap push as the native equivalent of the source bounding-box throw workaround.
- Initial +0.025 Y impulse for 20 ticks only on a newly spawned submarine.
- The entity remains a vanilla `Dolphin` (matching MythicMobs `Type: DOLPHIN`) with base `MovementSpeed: 0.025`; ModelEngine-style front input is fed into Dolphin `travel(...)` with `side=0` so native aquatic acceleration/drag/collision are preserved.
- Moving steering: +/-2 degrees per tick; stationary steering: +/-1 degree per tick.
- Reverse steering inversion.
- Vertical movement: +/-0.025 while jump is held and camera pitch passes +/-5 degrees.
- Sonar every 120 ticks while occupied.
- Rider oxygen +40 every 10 ticks, capped at max air.
- ModelEngine `step=1` represented by a 1-block native step height.
- Drone loop trigger while moving and four bubble particles at the exact `blades` bone pivot `[1, 31, 35]`.
- Hatch open/shut sound timing and randomized 0.9-1.2 pitch.
- Enter, exit, turn, ascend, descend and blade animations. R5 routes locomotion through one 8-tick GeckoLib cross-fade controller instead of independent controllers that snapped on `STOP`. Four generated turn+vertical poses preserve ModelEngine priority semantics (`turn p=20` over `ascend/descend p=15`, while `p_seat` remains vertically keyed).
- Active occupied appearance: red `interior_layer` and `yoke`, plus lit `lights`, matching the
  source ModelEngine mount-mode tint/brightness intent with a dedicated GeckoLib UV atlas.
- Outside water, once grounded, drops a submarine capsule and removes itself.
- Throwable 3D capsule with source start offsets (`sfo=1`, `syo=1.5`), `@forward{f=5;y=10}` target, `v=15` blocks/second, 15-tick lifetime and source impact debug message.

## Visual source parity

The supplied Blockbench project contains 129 cube elements, of which 128 are textured/renderable
and one is the untextured helper hitbox. The generated GeckoLib geometry contains all 128
renderable cubes. All 12 authored animations are exported unchanged:

`spawn`, `idle`, `idle_land`, `walk_land`, `walk`, `turn_left`, `turn_right`, `descend`,
`ascend`, `enter`, `exit`, `blades_spin`.

R5 appends four deterministic runtime blend poses (`turn_left_ascend`, `turn_left_descend`,
`turn_right_ascend`, `turn_right_descend`). They are generated from the authored tracks and do not
replace or edit LittleRoom keyframes.

The original 256x256 submarine texture and embedded 16x16 capsule texture are decoded from the
user-supplied `.bbmodel`. The source capsule JSON and all four source OGG files are carried into
the mod resources.

## Scope isolation

The only integration points outside the submarine packages are the calls to
`SubmarineBootstrap.init()` and `SubmarineClientBootstrap.init()` from the existing mod entrypoints,
plus shared namespace resource registration. No Hydra combat/controller/entity behavior is changed
by this port.


## R5 deep-ocean presentation

- Depth darkness is render-level and follows the **mounted player/submarine state**, not the active camera.
  F5 perspective changes therefore do not disable it.
- The effect begins 8 blocks below sea level and smoothly reaches full strength at 42 blocks.
- `FogRenderer.setupColor` is mixed at `TAIL`: biome fog hue is progressively darkened to a cold navy
  and the clear/background color is updated as well. `setupFog` progressively reduces visibility to
  approximately 12 blocks at maximum depth.
- This does **not** replace `HydraPostFxManager` or the Hydra post-chain. Hydra screen effects can still
  run after the world render.
- While the local rider is mounted, two temporary client-only vanilla `LIGHT` beams are projected from
  the source `lights` area toward the source `g_flashlight` direction (~18 degrees downward). The cone
  is 13 blocks long, fades from light level 15 toward 10, widens with distance, and remains waterlogged
  in water cells.
- Synthetic light states are never sent to the server or saved. Original client block states are tracked
  and restored as the beam moves/dismounts; an incoming server/chunk block update always takes priority.
