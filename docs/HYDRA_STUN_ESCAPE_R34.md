# Hydra shockwave stun / mash escape (R34)

## Trigger

The stun is applied only by the moving 64-block landing shockwave when `damageLandingWave(...)` reaches a player. The existing jump-dodge check runs first; a successful jump therefore avoids both damage and stun.

## Server authority

`HydraStunManager` owns the state by player UUID:

- locked X/Z impact position;
- current SPACE press count;
- required press count (`15`);
- dimension;
- last accepted server game tick.

While active the server pins X/Z every tick and cancels horizontal velocity. Y velocity is preserved while airborne so the R29 shockwave launch remains visible. On the ground, upward jump velocity is rejected.

The client sends `HydraStunMashPayload` only on a physical GLFW SPACE down-edge. The server accepts no more than one mash in a game tick and releases only at 15 accepted presses.

## Client HUD

`HydraStunClientManager` renders the user-provided sprites from:

- `textures/gui/stun_key_base.png`
- `textures/gui/stun_key_space.png`

The HUD is normalized instead of using fixed screen pixels:

- center X = `0.50 * guiWidth`
- center Y = `0.675 * guiHeight`
- width = `0.14 * guiWidth`
- height follows the original 329:98 sprite aspect ratio

This makes its relative placement independent of Minecraft GUI scale and display resolution.

## Screen effect

`hydra_stun.json` selects mode `3` of `bossmystrix_hydra_screen_fx.fsh`. The mode is persistent while the server stun is active and uses rotation/wobble, double vision, RGB separation, desaturation and infected-purple edge pressure. It intentionally does not use a blur convolution so the prompt remains crisp.

## Friendly fire

`HydraFriendlyFire` identifies both current summon families by owner UUID. Boss area scans skip them before applying damage/knockback, and summon `hurt(...)` overrides reject owner-derived damage as a second line of protection (including Hydra-owned projectile/cloud attribution).
