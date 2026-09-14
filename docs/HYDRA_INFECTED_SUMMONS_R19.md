# R19 - Infected Purple Hydra Summons

All Hydra-owned reinforcement visuals now use one corruption language: dark material plus saturated violet energy.

## Assets

- `textures/entity/hydra_summon_minion.png`: full minion recolor to violet while retaining the original UV atlas and shading.
- `textures/entity/hydra_summon_minion_glowmask.png`: only brighter corrupted regions emit.
- `textures/entity/hydra_summon_hole.png`: energy/runes/chains become violet; neutral stone is subtly contaminated purple.
- `textures/entity/hydra_summon_hole_glowmask.png`: luminous purple regions only.

The atlas dimensions and transparency remain unchanged, so the existing GeckoLib geometry/UV mapping is preserved.

## Runtime particles

`HydraSummonHoleEntity` uses `ParticleTypes.DRAGON_BREATH` for both its ambient portal emission and its minion-emergence burst. `HydraSummonMinionEntity` also emits a small `DRAGON_BREATH` aura. During the 40-tick spawn lock the aura is denser; after activation it drops to a low persistent rate.

No summon combat stats were changed by this visual pass.
