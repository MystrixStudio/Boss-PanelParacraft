# Hydra Bite Combat — R33

R33 turns the existing five Blockbench bite animations into physical server-authoritative melee attacks.

## Trigger geometry

The controller samples `GeneratedCombatAnchors.bite(head, 20)` for every living head and converts that local jaw point through `HydraMath.localToWorld(...)`.

A normal AI bite can begin only when the current combat target is:

- within **7.0 horizontal blocks** of a jaw;
- within **4.5 vertical blocks** of that jaw;
- visible from the jaw through a `ClipContext.Block.COLLIDER` raycast;
- assigned to a head whose bite cooldown/lock permits an attack.

The closest eligible jaw wins the selection.

## Damage window

The authored jaw path is sampled at ticks **20 through 26**. Each sample creates a temporary bite AABB centered on the animated jaw:

- horizontal half-size: **3.15 blocks**;
- vertical half-size: **3.0 blocks**;
- damage: **14 raw**;
- outward knockback: **1.25**;
- vertical lift: **0.65**.

A `Set<UUID>` stored in that head timeline guarantees one bite hit maximum per player for the animation. Only `ServerPlayer` entities are eligible, so Hydra-owned summons are never damaged by this melee pass.

A second block-collision raycast runs from the current animated jaw to the candidate player's center before damage is applied. This prevents a large AABB from biting through a wall as the jaw moves.

## Operator panel

`BITE` is exposed as action network id `21`. The server uses the currently selected panel target, or the nearest valid player when no selected target remains valid. The closest living jaw is selected, but the forced action still respects the same **7.0 / 4.5 block physical reach** and terrain raycast. This makes the button useful for testing without turning the bite into a ranged admin-only attack.
