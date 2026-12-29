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

**Camera** (Farming Guild, flat ground; the Camera plugin was on with default zoom and pitch limits)

- Camera distance to the focal point: `1.25 · (600 + 3·pitch)` local units, with pitch in 2048ths
  of a turn (`pitch / Perspective.UNIT`). Checked at pitch 128–383; zoom doesn't change it.
- Zoom only changes `client.getScale()` (334–2674 seen).
- Focal height above the ground: `−164.3 + 36 · ln(scale)`, within ±0.5 on every tile, on planes 0
  and 1, at every zoom. Our projection then matches the game's clickboxes exactly.
- The focal point follows the player horizontally by 1/16 of the gap per 20 ms client cycle (the
  gap shrinks ~86% per tick); its height snaps to the new ground on a plane change.

**Farming Guild rope ladder** (`KEBOS_FARMING_GUILD_REDWOOD_LADDER_BOTTOM/TOP`, both at
(1233,3755))

| | Value |
| --- | --- |
| Click to arrival | 2 ticks (3 if clicked mid-step) |
| Landing going up | (1232,3755, plane 1) |
| Landing going down | (1233,3755, plane 0) |
| Target slide after arrival | ~25 px in the first tick, ~30 px in total |

- First clicks after arrival land 60–380 ms after the arrival tick. Aiming at where the ladder was
  at the arrival instant hit only when the click came within ~100 ms; clicks at 140–300 ms landed
  on "Walk here". Aiming at the region the ladder covers throughout 50–300 ms after arrival: 9 of 9
  clicks within 400 ms hit, 14 of 14 within 3 s.
- No single spot works for both a fast click and a click after the camera settles: the ladder
  slides further than it is wide. A player who waits has to follow the live clickbox.
- Clicking the ladder while still walking to it gave one 53 px miss: the focal point was still
  trailing the player when the prediction froze it. Predicting that needs the time until arrival
  (the trigger step).


**Fades** (Mount Karuulm, Farming Guild)

- Entering and leaving the Karuulm Slayer Dungeon uses interface **`InterfaceID.FADE_OVERLAY` (174)**.
  Leaving: it opens on the click tick and darkens the viewport to full black in ~1.1 s. The load comes
  2 ticks after the click. The overlay stays black until 2 ticks after arrival, then closes and opens
  again for a ~1.2 s fade-in. So the scene is hidden for about 2.4 s after arrival.
- During the fade, `UNDER_WIDGETS` and `ABOVE_SCENE` are covered (gone once it's dark). `ABOVE_WIDGETS`
  and `ALWAYS_ON_TOP` stay visible the whole time. Pre-Hover's layer is fine. It must keep drawing
  while the fade is open after arrival, because the marker is all the player sees then.
- The Farming Guild rope ladder, the Mount Karuulm rock climbs and the Karuulm elevator have no fade.
- The rock climbs are forced movement: one click moves the player in hops of 8, 2, 3 and 4 tiles over
  several ticks, so a jump isn't the landing yet. The arrival is the first tick standing still.
- The Karuulm elevator ("Activate Elevator") loads a scene but moves the player only 2 tiles. Then the
  game walks the player on and into the dungeon with no further click.
- Fairy ring in the POH: "Use code" and "Confirm" are two widget clicks. The trigger is the pair.

**Learned ladder route** (Farming Guild rope ladder, learned after 3 first clicks each way)

- With the box predicted from the departure tile, it holds still from the click to arrival: at most
  1–2 px between frames, including walk-ups of 1–2 tiles (3–4 ticks from click to arrival). Predicting
  from the player's walk instead moved it up to 3 px per frame, and the player noticed the drift.
- Fast clicks 196–378 ms after arrival all landed inside the box and on the ladder (15 of 15).
- At the top of the ladder the player stands one tile from it. Clicking it sets
  `getLocalDestinationLocation()` on the ladder's tile although the player doesn't walk, so the
  destination is only a walk while the player actually moves.
- Players click the ladder again within ~300 ms of arriving. A new click must end the previous
  route's after-arrival display right away, or the next box shows up late.

**Snapshots, Teleport to House** (target: Digsite Pendant, and a pool added with shift-right-click)

- Drawn from the snapshot during the cast and the house loading screen, then one tick after
  arrival: IoU 0.91–0.93, < 1 px from the live clickbox. Clicks 38–178 ms after arrival hit.
- The first attempts were off by ~35 px vertically: the ground survey read heights on the template
  plane (2), but the house's instance floor is on plane 1. Instance tiles must use today's plane.
- On the arrival tick the camera is still on the pre-settle tile (47 px off), so the pre-arrival
  box must stay until the player has landed.
- 2026-12-11: with `Aim for: Fast click`, the box during the loading screen matched the settled camera, not a fast
  click: snapshots assumed the camera snaps onto the landing. After the settle (one tile, e.g. (+1, -1)) the camera
  eases like after a short move. Each destination now stores the last load's stand-in offset (`standIn`) and aims
  snapshots over the same 50–300 ms ease. Not verified live yet. Arriving through the spirit tree portal the stand-in
  is 9 tiles off, so the camera snaps and nothing changes there.
- 2026-12-11: a false landing two tiles from the house's one landing tile made it a 3×3 random area: amber/red
  slivers. Its walk came 2 ticks after a drink animation ended and was taken for a teleport's move. A move now only
  counts as a teleport's if it comes on the tick its animation ends or the next. Also, a click in the tick after a
  load no longer lands the arrival on the stand-in tile: the load's own move (plane change or jump) is still
  followed, a step a walk could make ends it where the load put the player.
- A template tile can map to several instance copies; pick the copy nearest the player, and take
  a snapshot's origin from where the player stands.
- `GameState.LOADING` briefly has no local player; drawing a snapshot doesn't need one.

**Landing area, Farming cape(t)** (target: the Farming Guild shelves, 8 tiles north of the landings)

- Measured frame by frame 50–300 ms after arrival, the window fast clicks land in: when the predicted
  coverage was 0.9+, the aim point was on the shelves in every frame and every click hit (5 of 5, 4–463 ms
  after arrival). Casts predicted at 0.45 coverage missed when the player landed outside the covered
  column.
- 0.45 is honest: only the x = 1247 column (19 of 43 landings) can share a click spot with the shelves
  once the camera snaps 8 tiles. Coverage depends on where the player casts from: short in-guild
  teleports (1–2 tiles) let the camera slide, longer ones snap.
- Teleports start wherever the player stands, so the learned departure tile only applies to objects
  and NPCs, which the player walks up to.
- Scoring on game ticks misleads here: tick 0 still has the old camera, tick 1 the slid one. Score in
  the 50–300 ms window instead.
- Per landing tile (after the fixes): from tiles the aim covers, the crosshair stayed on the shelves
  for the whole 50–300 ms window in 6 of 9 casts (one 78%, two mostly off). From tiles it doesn't
  cover, never (8 of 8 off). The model tells good tiles from bad, but the aim sits too close to the
  edge of the covered region. **Open:** keep a few px of margin inside each candidate shape when
  solving, so camera-model error and hand jitter don't push the click off.

**Aim margin** (built 2026-12-09, **not verified live yet**)

- `LandingArea` now shrinks each candidate clickbox by `MARGIN` = 4 px (its outline, stroked 8 px wide, is
  subtracted) before the exact intersection and the coverage search. A candidate that shrinks to nothing (a small or
  distant object) is used as it is. Coverage is still scored on the real shapes, and the hold-still hysteresis
  compares aims on the shrunk ones.
- Effect: where two landings' clickboxes overlap only in a sliver, the aim no longer sits in it. It covers fewer
  tiles on paper but stays at least 4 px inside every clickbox it aims at. Unit tests with small fixtures cover a
  3 px sliver, slanted boxes shifted per tile, and 6 px boxes.
- To check live: the per-tile result above (crosshair on the shelves for the whole 50–300 ms window from covered
  tiles) should go from 6 of 9 to (nearly) all, and the coverage shown may drop a little.

**POH altar never drawn** (reported 2026-12-09; fix built, **not verified live yet**)

- The Digsite pendant and the pool drew, the Altar of the Occult didn't. Its stored target had no snapshot and the
  live lookup never found it: it was stored under ID 31858, which nothing in the scene has.
- The altar is a multiloc. The Examine menu entry (which shift-right-click "Pre-hover" hangs off) carries the ID of
  the form it currently shows; `GameObject.getId()` and every other click carry the base ID. RuneLite's Object
  Indicators plugin handles the same thing by also matching the base object's impostor IDs.
- Fix: object lookups also match a multiloc's impostor IDs, and every new target (manual or learned) stores the
  base ID. A target stored under a form ID is rewritten to the base ID when it's next snapshotted. The existing
  altar target keeps working without re-adding it; it gets its snapshot on the next arrival in the house, so the
  first Teleport to House after the fix draws it only after arrival, the ones after that during the cast too.
- The shift-right-click entries are now added when the menu opens, not as each Examine entry is added (which runs
  every frame while hovering). `RoutesMenuTest` covers them on a mocked scene. Still to check live: they show right
  above Examine, and "Pre-hover off" shows on the altar after the next arrival in the house.

## 2026-12-14

**Nothing before the move reveals a random landing tile** (Farming cape(t), 26 casts, 7 tiles)

- Recorded from each click to its arrival: var/varp and client var changes (plus a full diff), every client script
  with its arguments, graphics objects, sounds and area sounds, chat and hint arrows.
- No signal predicted the tile: the best did 32% against 23% for always guessing the commonest tile, the
  expected maximum over ~450 noisy signals. The only one carrying a tile, area sound 200, plays at the departure tile.
  Numbers equal to the landing's x, y or packed coord came up 15 times, against 17.2 for the area's other tiles.
- The server picks the tile and the client first learns it with the move. The best pre-arrival aim is the
  landing-area solve; don't look for an earlier signal again unless the game changes.

## 2026-12-15

**When clicks work again after a transition** (Seers' rooftop, 13 transitions, ~170 spam clicks)

- A click made before GameTick T runs on the server tick GameTick T reports, so a walk shows its first step at T;
  39 of 41 clicks made at rest did. The other 2, both clicked more than 500 ms after the previous GameTick, came a
  tick later.
- Clicks during a transition are dropped, not queued: of a spam of clicks, the first that moved the player was the
  first made after the GameTick on which the transition's animation ended (the same tick as the XP drop). Every one
  before it was ignored, including clicks 540 ms into the tick before.
- How long that takes differs per obstacle: landing + 1 (Edge jumps), + 2 (wall climb, on the tick of its second
  plane change), + 3 (gap jumps, after their slide). A tightrope plays no animation; it frees the player on the
  tick of its last step, onto walkable ground, while the player is still drawn on the way.
- Off the tightrope the camera is still about 340 local units short of the landing then: the player is drawn
  ~275 behind their tile (steady through the crossing) and the camera follows ~64 behind that, as the focal-point
  ease predicts at walking speed. It settles about 3 ticks later; a click on the live box at once worked.
- At the lowest pitch the game raised the camera on landing by higher roof (to 1308/8 off the gap jump down to the
  tightrope roof), and falls back over ~10 ticks: predictions 10–14 px off until modelled (see projection.md).

## 2026-12-22

**How well the free tick can be expected** (62 recorded sessions, 1,053 transitions with a known free tick)

Each session was replayed in order, each estimate using only what came before it; "early" is an outline that reached
the highlight before clicks worked, and waited there.

- Ticks from the animation to the free tick, same number every time or nearly: wall climb 4 (107 of 107), gap down 4
  (94 of 96), roof edge 2 (82 of 82), roof gap 2 (80 of 80), gap jump 3 (68 of 68), Teleport to House 5 (76 of 76), rope
  ladder 1 (101 of 101), Troll Stronghold rocks 6 (44 of 44), Farming cape 4 (14 of 17). Fairy ring CIS took 6 or 7.
  A tightrope has no animation: 7 after the arrival (91 of 91), and constant from the tile the walk ended on.
- The walk: a breadth-first search over the collision map gave the exact ticks to the start at the click for 417 of 470
  walks (47 of the others a tick short: clicked more than about 485 ms into the tick) and on 2,712 of 2,779 ticks
  under way. A straight-line distance did much worse. All recordings were made running: walking and running out of
  energy are only unit-tested.
- Estimates exact on 97% of all ticks (8,004 of 8,221) and 99% of the last 3 (2,579 of 2,616). After 2 uses 90%, 3 to 5
  92%, 6 or more 98%. Right after the click about 1 in 10 was a tick early, put right by the next tick.

| Way in | Transitions | With a countdown | Exact, last 3 ticks |
| --- | --- | --- | --- |
| Wall climb, walked up to | 108 | 106 | 318 of 318 |
| Rope ladder | 101 | 97 | 281 of 291 |
| Troll Stronghold rocks | 98 | 89 | 258 of 264 |
| Roof gap down | 96 | 94 | 279 of 282 |
| Tightrope | 92 | 89 | 267 of 267 |
| Teleport to House | 87 | 75 | 221 of 223 |
| Other teleports | 83 | 64 | 188 of 192 |
| Gap jump | 83 | 80 | 231 of 238 |
| Roof edge | 82 | 80 | 240 of 240 |
| Roof gap | 81 | 78 | 234 of 234 |
| Fairy ring | 25 | 11 | 33 of 33 |
| Ladder | 14 | 5 | 10 of 15 |

- Wrong by more: the rocks clicked again on the way (3 of 94, 4 ticks late), and one lap with a lag spike (7).

**A teleport takes clicks from the tick it lands** (10 landings clicked in the tick after)

- 7 with the Achievement diary cape (6 spam-clicked within the scene, one with a scene load), one Farming cape
  and 2 casts of Teleport to House onto the tile the player stood on, then into the portal. Each click took effect on
  the very next tick, one tick before "Free" started until now. The cape and house ones had no other click near.
- The same for other teleports is inferred: Camelot, Varrock, the Ardougne cloak and Explorer's ring give the same
  signals, but weren't clicked that early. Not for the house itself (never clicked that early, and it moves the player
  a tick after its load), nor for the ectophial, whose refill starts an animation the tick after landing (3 of 3).
- Before, a teleport that changed plane was free on landing by the ladder's rule, others a tick later: Camelot, cast
  from the ground and from roofs, had two timings and often no countdown. Now it has one.

## 2026-12-29

**A fairy ring lets go a tick after landing** (POH Spiritual Fairy Tree to Zanaris 4 times and AJP 7 times, spam-clicking
the ground on landing)

- The arrival animation (3266) plays to 4 ticks after landing; the countdown and the glow waited for its end. A
  click made in the tick after landing moved the player on the next (+2) on 6 of the 7 trips clicked then; clicks in
  the landing tick itself never moved them a tick later (3 of 3). So clicks work from +1. The seventh, right after a
  slow scene load, had clicks 100–420 ms into +1 that only moved the player at +3.
- The walk flag is set on the tick of the click, even one the game ignores, and cleared once the player is on it.
  Some clicks made while held set no flag.
- Every recorded session since 2026-12-14 (63, 1,102 arrivals) replayed with "a click and a walkable step after a still
  tick, on again the tick after" but without the flag: it fired on 5 fairy ring landings and 4 farming or birdhouse
  actions a click cut short (all real), and on 6 steps off the Troll Stronghold rocks' last rock, forced, with a walk
  clicked right before. The tracker's forced-step rule already tells those apart; the flag is a guard on top.
- How often that's shown without trying: 2 of the 29 ring landings recorded before this day were walked off
  mid-animation. One is enough, for every ring.

## Live scenarios still to run

Steps 6 and 7 (side panel, suggestions, sets) and the aim margin are built and unit-tested but not yet confirmed in
the game. `PreHoverPanelTest` and `RoutesMenuTest` cover scenarios 4–14 from the panel and menu down to the stored
config; in the game they still need a look at the real dialogs, chat and Swing thread.

Since then the landing area is solved on a raster and, while walking to a transition, the aim is redone only once
the player has moved a quarter tile or 100 ms have passed. Scenario 1 checks the first; scenario 3's 2-tile walk
checks that the box still follows smoothly enough.

1. **Farming cape(t) teleports from several tiles**: cast from at least 4 different tiles inside the Farming Guild
   and from outside it (e.g. the POH), about 5 casts each, clicking the shelves as fast as possible after arriving.
   Look for: the crosshair sits well inside the shelves' box, not on its edge; fast clicks hit from every tile the
   green region claims to cover.
2. **Teleport to House with the Digsite pendant target**: 5 casts, clicking the pendant right after the loading
   screen. Look for: the box stays put through the cast and the loading screen, and clicks hit. Then the same
   with the Altar of the Occult target: from the second cast on it should draw during the cast.
3. **Ladders**: the Farming Guild rope ladder, up and down, 5 times each, clicking it again right after arriving,
   once from the tile next to it and once after a 2-tile walk.
4. **Panel, rename**: open the Pre-Hover side panel, rename a destination (press Enter), then rename another and
   click elsewhere instead of Enter. Both names should survive a plugin toggle and a client restart. An empty name
   should snap back to the old one.
5. **Panel, untick and re-tick a target**: untick the shelves target and cast the cape: nothing is drawn. Re-tick it
   and cast again: it's back. The tick state should survive a client restart.
6. **Panel, delete a target** from its "⋯" menu, and check it no longer draws.
7. **Suggestion**: with `Learn targets` on Suggest, arrive somewhere new 3 times and click the same object first each
   time. Look for: one chat line on the third, nothing drawn on the next arrival, the chat line once more on that
   arrival, an orange dot on the side panel button, and the panel opening on New with the suggestion. Add it there: it
   draws from the next arrival. Shift-right-click → Pre-hover on another suggestion should do the same.
8. **Reset landings** on a destination: its arrivals count drops to 0 and its targets stay; the next arrivals start
   a new histogram.
9. **Forget** a destination (confirm the dialog): it and its targets are gone from the panel and stay gone after a
   restart. The next arrival there learns it again under a new name.
10. **Plugin off and on** from the plugin list: the panel's sidebar button disappears and comes back, with
    everything still there.
11. **Hide and dismiss**: Hide a suggestion (or a target): it's under Hidden and keeps not being suggested however
    often it's clicked first. Restore brings it back on. Dismiss another: it's gone, and 3 more first clicks suggest it
    again.
12. **Mute and hide a place**: turn "Suggest objects here" off on a ladder destination: no more suggestions there; it's
    under Hidden. Hide another place with targets: nothing draws on arrival there, and "Show here again" brings it back.
13. **Sets**: make a set from a target's "⋯" menu, turn the chip off: that target stops drawing, others don't. Turn it
    on again, then delete the set: the target stays and draws.
14. **Same names**: the two "Magic Mushtree > Mushroom Meadow" rows say which Mushtree they start from.
15. **Countdown**: set `Countdown` to Outline and number and do each of these three times, as the first two only time it:
    a Seers' lap from the walk back to the wall, a rope ladder, Teleport to House. Look for: the number falls by one a
    tick until clicks work, with the outline closing in from 3; the outline arrives as the glow starts, without waiting
    or being cut off; clicking as it lands works. Then the same lap walking instead of running, once with low energy.
16. **Teleports glow on landing**: cast Camelot from the ground and from a roof, Varrock, the Farming cape and
    the Ardougne cloak, 3 times each, and click the target the moment it glows. Look for: the first click always works, and the glow comes with the
    landing. Then Teleport to House, clicking the ground as early as possible: does a click before the glow work?

