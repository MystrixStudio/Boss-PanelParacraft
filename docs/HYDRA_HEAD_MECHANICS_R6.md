# Hydra head mechanics — R6

R6 treats each neck/head chain as an independent animation and combat subsystem while sharing the
original MythicMobs lock variables where the source does so.

## Persistent visual ownership

| Partition | Authored passive bones | Persistent fallback |
|---|---:|---|
| Head 1 | 10 | `animation.hydra.layer.passive_head_1` |
| Head 2 | 10 | `animation.hydra.layer.passive_head_2` |
| Head 3 | 10 | `animation.hydra.layer.passive_head_3` |
| Head 4 | 10 | `animation.hydra.layer.passive_head_4` |
| Head 5 | 10 | `animation.hydra.layer.passive_head_5` |
| Tail | 8 | `animation.hydra.layer.passive_tail` |

These are generated as exact subsets of the original `animation.hydra.passive`; no manual pose or
vertical correction is applied.

## Combat behavior

| Head | Zone | Bite CD | Shared lock | Extra mechanic | Severable |
|---|---|---:|---|---|---|
| 1 | center | 5s | center 40t | flamethrower, flame lock | yes |
| 2 | center | 5s | center 40t | — | no |
| 3 | left | 3s | left 40t | — | yes |
| 4 | center | 5s | center 40t | flamethrower, flame lock | no |
| 5 | right | 3s | right 40t | — | yes |

Center priority follows the source signal ordering: 1 → 2 → 4.

## Bite timeline

- tick 0: trigger this head's bite animation
- tick 10: original grunt, volume 4, pitch 0.9..1.1
- tick 15: original bite sound, volume 2, pitch 0.9..1.1
- ticks 20..26: damage follows the generated animated jaw anchor
- attack timeline ends after the authored action window and the same head controller returns to its
  exact original passive partition

## Flamethrower

Only Head 1 and Head 4 own flamethrower timelines. Their cooldowns and cross-cooldowns are tracked
independently and the flame lock prevents the conflicting center-head behavior defined by the source.

## Dismemberment

Only heads 1, 3 and 5 can be removed by the source mechanic. Before switching the geometry mask R6:

1. cancels that head's active server timeline;
2. stops its one-shot animation;
3. updates the stable 170-bone visual mask;
4. runs the body-only `head_break` animation;
5. leaves every surviving head's passive controller running;
6. spawns the separate original severed-head model from the authored cut anchor;
7. emits the original purple blood and stump tears;
8. applies the original cut recoil;
9. applies one radius-12 recoil when the detached head lands.

## Debug

```mcfunction
/bossmystrix debug heads
/bossmystrix debug anim
/bossmystrix debug watch on
/bossmystrix debug sound bite
/bossmystrix debug sound grunt
/bossmystrix debug sound roar
/bossmystrix debug sound flame
/bossmystrix debug sound dismember
/bossmystrix debug sound land
```
