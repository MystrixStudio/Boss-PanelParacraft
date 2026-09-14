# Hydra operator control panel (R21)

R21 adds a server-authoritative GUI intended for live event direction and attack testing without replacing the Hydra's autonomous combat controller.

## Opening the panel

Requires command permission level **2** or higher:

```mcfunction
/bossmystrix hydra panel
```

Convenience alias:

```mcfunction
/hydra panel
```

The command selects the nearest loaded Hydra in the same dimension within **256 blocks** and sends that concrete entity ID to the operator client.

## Controls

| Button | Server action |
| --- | --- |
| ROAR | Forces the full spotted-roar disruption, including camera shake and main-inventory shuffle. |
| GROUND 3x3 | Spawns the fast stationary slash marker under every alive non-spectator player in the Hydra dimension. |
| SUMMONS | Forces up to 6 infected summon holes while respecting the 16-live-minion cap. |
| LEAP LEFT / RIGHT | Forces the 20-block vertical leap-turn in the selected direction. |
| STOMP LEFT / RIGHT | Forces the authored stomp timeline. |
| TAIL LEFT / RIGHT | Forces the corresponding tail swipe. |
| FLAME H1 / H4 | Forces the selected flamethrower. A missing head 1 is rejected. If no target is selected, the nearest eligible player is selected automatically. |
| TARGET NEXT | Cycles manual targeting through alive non-spectator players in the dimension. |
| PAUSE AI / RESUME AI | Toggles autonomous decision-making and timed automatic pressure. Manual commands still work. |
| HEAL +25% | Restores 25% of maximum HP, without exceeding max HP. |
| KILL SUMMONS | Discards only summon holes/minions owned by the selected Hydra. |
| RESET | Cancels active attack timelines and restores the persistent idle/passive layers. |

The panel also shows the client-tracked Hydra entity ID, HP, AI state and missing-head bitmask. The server sends an action-bar acknowledgement for each accepted/rejected operator action.

## Authority model

The UI is deliberately thin. A click sends only:

- Hydra entity ID
- explicit action ID

The common/server side then validates the request before touching gameplay state:

1. sender has permission level >= 2;
2. entity ID resolves in the sender's current dimension;
3. entity is a live/non-removed `HydraEntity`;
4. action ID maps to a known `HydraControlAction`;
5. `HydraEntity.handleAdminAction` repeats OP + dimension authority checks.

No damage, healing, target changes, spawning, animation triggering or AI state is applied by client code.

## Pause semantics

`PAUSE AI` intentionally does **not** freeze the entity tick. The combat controller still advances already-started timelines, multipart hitboxes and forced actions. What stops is autonomous behavior after those timeline updates:

- timed automatic player-slash waves;
- timed automatic reinforcement waves;
- autonomous target selection;
- new bite/major-attack selection;
- normal turning decisions.

This lets an OP pause the director logic, press manual attack buttons, then resume normal combat.

## Multiple Hydras

The current command opens the nearest Hydra within 256 blocks and the GUI stores its concrete runtime entity ID. Each action packet therefore targets that exact Hydra rather than performing another nearest-entity search.

A future selector screen can be layered on top without changing the action protocol.
