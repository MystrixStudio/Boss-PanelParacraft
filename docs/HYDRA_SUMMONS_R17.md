# Hydra R17 — Tower Skeleton reinforcements

R17 ports the **Tower Skeleton minion** and **Tower Skeleton summon-hole** supplied in `LITTLEROOM_TowerSkeleton_v1_0.zip` into the native Fabric/GeckoLib Hydra encounter.

## Source behavior preserved

The original Tower Skeleton source defines `TOWER_SKELETON_SPAWNER_HOLE` as a 100-tick visual entity which summons one `TOWER_SKELETON_MINION` after a random **30–60 tick** delay. Its boss skill creates **6 holes on a radius-12 ring**. R17 keeps those core semantics but adapts wave size to the Hydra fight.

## Hydra wave rules

- First reinforcement cast: **10 seconds** after Hydra combat has begun.
- Repeat cadence: **24 seconds**.
- Players counted for scaling: alive, non-spectator players within **48 blocks** of the Hydra.
- Spawn ring: randomized **10–14 blocks** from the Hydra.
- Wave size: `clamp(3 + players + phaseBonus, 4, 8)`.
- `phaseBonus = 0` above 75% HP, `1` at/below 75%, `2` at/below 50%.
- Active minion cap: `clamp(6 + players*2 + phaseBonus*2, 8, 16)`.
- If the cap is full, Hydra retries after 4 seconds rather than spawning beyond the cap.
- The Hydra receives a **40-tick global attack lock** when opening a wave so the summon is readable instead of stacking instantly with another major attack.

### Solo example

- >75% Hydra HP: 4 holes / cap 8.
- <=75%: 5 holes / cap 10.
- <=50%: 6 holes / cap 12.

## Minion behavior

The native `HydraSummonMinionEntity` uses the supplied six animations: `spawn`, `idle`, `walk`, `attack_1`, `in_air`, and `land`.

Combat tuning:

- Health: **16**.
- Attack damage: **3.5** raw.
- Movement speed: **0.34**.
- Follow range: **48**.
- Knockback resistance: **0.65**.
- Spawn movement lock: **40 ticks**, matching the original source skill.
- Hard lifetime: **60 seconds**.
- No drops / no persistence.
- Minions automatically disappear when their owning Hydra dies or is removed.

## Summon-hole behavior

`HydraSummonHoleEntity` uses the supplied `tower_skeleton_summon_hole.bbmodel` and its 5-second `spawn` animation. It emits soul particles, stays for 100 ticks, and creates exactly one minion after a random 30–60 tick delay.

The supplied `summoning_chant.ogg` is copied without re-encoding and registered as `bossmystrix:hydra.summon_chant`.

## Assets

The two supplied ModelEngine blueprints are converted by `tools/hydra/convert_tower_skeleton_summons.py` to GeckoLib geometry/animation JSON and packed textures. Minion emissive data is exported as a GeckoLib glowmask. The summon-hole receives a full-atlas glowmask to approximate the source `brightness{b=15;s=15}` behavior.
