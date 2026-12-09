# Observations from live sessions

Measured in live dev-client sessions. Add new findings here with the date. Verify again if
RuneLite or the game changes.

## 2026-12-09

**Teleport to House** (standard spellbook, from the Farming Guild)

| Tick | Event |
| --- | --- |
| +0 | click "Cast Teleport to House"; animation 714 and spot animation 111 start |
| +0…+2 | old scene fully visible while casting |
| +3 | the house loading interface (black screen with a house picture) covers the viewport. Game state is still `LOGGED_IN`. |
| +4 | `GameState.LOADING` for **59 ms**, then `LOGGED_IN`; the player is inside the POH |
| +5 | the player is repositioned once more: plane 0 → 1 and one tile over (the "settle") |

- **Aiming window: ~4 ticks (≈2.4 s)** from the click. That's 3 ticks with the old scene visible
  and 1 tick of black loading interface.
- During the 59 ms of `GameState.LOADING`, **no overlay layer rendered at all**. It's too short to
  matter. The real "blank screen" is the loading **interface**, during which `render()` is called
  on every layer. But the interface covers `UNDER_WIDGETS` and `ABOVE_SCENE`, so only
  `ABOVE_WIDGETS` and `ALWAYS_ON_TOP` are **visible**. Pre-Hover must draw on one of those two.
- The arrival tile has to be taken **after the settle**, not on the first tick after the load.
- The black screen is interface **`InterfaceID.POH_LOADING` (71)**. It opens at cast +3 ticks,
  together with a reload of the whole interface tree, and closes one tick after arrival. It's a
  reliable "transition in progress" signal for the POH.
- Two entries into the same house had completely different world coordinates ((10715,8541) and
  (12635,8925)), but the **same template tile after the settle: (1922,7051, plane 2)**. That
  confirms that keying POH targets on the template works.
- A repeat run of Teleport to House: loading 4 ticks after the click, 39 ms long, settle +1
  tick. Same as the first.

**Farming cape(t) teleport, used while already in the Farming Guild**

- Landings seen across 9 casts: (1248,3726), (1248,3725), (1249,3724), (1249,3726). That's a
  random landing area of at least 2×3 tiles.
- **A teleport can land on the tile the player cast from.** Two casts in a row didn't move the
  player at all. Tile-change detection can't see those: treat the end of a click-triggered
  teleport animation (with a spot animation) as an arrival, moved or not.
- From the POH it's a normal load: 3 ticks from the click to `LOADING`, 130 ms long.
- Landing counts from 23 logged arrivals. These undercount same-tile landings, because the
  detector missed them before the fix:

  | y \ x | 1247 | 1248 | 1249 |
  | --- | --- | --- | --- |
  | 3726 | 1 | 6 | 1 |
  | 3725 | 5 | 1 | 2 |
  | 3724 | 0 | 3 | 4 |

  8 of 9 tiles have been hit. (1247,3724) never has, which happens about 7% of the time with a
  uniform 3×3. **Hypothesis:** that tile is blocked. Check the collision flags. If so, the
  landing prior should exclude blocked tiles, as [landing-area.md](landing-area.md) proposes.
- Spam-casting: one arrival every 4 ticks (3-tick cast + 1). The move happens on the same tick the
  animation ends, so a same-tile landing must be resolved then (or when the next cast starts),
  not a tick later.
- Same scene, so no `LOADING`. The move is 1–2 tiles and happens on the tick the animation ends,
  3 ticks after the click. A distance threshold alone can't detect it: tie it to the
  click-triggered animation.
