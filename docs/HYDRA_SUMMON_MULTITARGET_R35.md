# R35 - Hydra summon multi-target allocation

R35 makes the Hydra's summon ecosystem multi-target in multiplayer without pretending that one
vanilla `Mob` can navigate toward several entities simultaneously.

## Behavior

- Tower Skeleton minions and Candle Warriors share one server-authoritative allocator.
- Every 60 ticks (3 seconds) the Hydra redistributes all of its living summons across valid players.
- Valid players are alive, non-spectator, non-creative players within 96 blocks of the Hydra.
- The allocator balances **load first**. Distance/LOS are only tie-breakers among equally loaded
  players, preventing every summon from collapsing onto the nearest tank.
- A soft cap of 3 summons per player is respected while another player is below that cap.
- If there are more adds than `players * 3`, extras are still assigned and remain evenly distributed.
- Existing targets get a small stability bonus so an already-balanced encounter does not visibly
  retarget every 3 seconds.
- Candle Warriors slightly prefer hidden/non-LOS players (anti-corner pressure).
- Tower Skeleton minions slightly prefer visible players (readable melee routing).
- Both summon families are balanced together, not independently, so one player cannot receive three
  skeletons plus three candles while another player receives none unless geometry/availability
  forces it.

## Examples

- 10 summons / 4 players => approximately `3 / 3 / 2 / 2`.
- 6 summons / 3 players => `2 / 2 / 2`.
- 12 summons / 2 players => `6 / 6` because the 3-per-player cap is soft once all players are full.

The R34 owner-friendly-fire immunity remains unchanged.
