# Triggers, destinations and the data model

## Concepts

- **Trigger**: the click that starts a transition. Key it on the last client click that sent
  something to the server before the transition started:
  `(MenuAction, option, target ID, location for objects)`.
  - Object: object ID + world location. The same ladder ID exists in many places.
  - Item: item ID + option ("Rub", "Break", "Teleport").
  - Spell: widget component ID.
  - Dialog or menu picks after the first click (jewellery "Rub" → "Ferox Enclave", spirit tree,
    fairy ring code): the key is the *chain* of clicks since the first one, so
    `Rub ring of dueling → Ferox Enclave` differs from `Rub ring of dueling → Castle Wars`.
    Built: clicks in a menu that an earlier click opened (and dialog picks) continue the chain
    within 10 ticks, or later while an interface that opened in reply to the chain is still open (reading a fairy
    ring or a warning). A chain goes stale 30 ticks after its last click or after the player last got closer to its
    object (a long walk up to it keeps it), unless such an interface is still open. Side-panel clicks (spells, worn items, inventory, prayers) always start a new
    one: a cape teleport right after an unrelated object click is its own trigger.
  - Menu picks by key send no menu event (the Portal Nexus, Magic Mushtree, spirit tree, jewellery box are mostly
    used by key). Built: a key typed while an interface opened since the chain's last click shows an entry for it
    ("1: Varrock", in any colours) adds a `PICK` with the entry's text. In the chatbox's "Select an Option" menu the
    key is the option's place. A mouse click on such an entry adds the same `PICK`, so both ways are one trigger.
    When the client builds a Nexus, jewellery box or standard scroll menu, Pre-Hover records the caption for
    each selection widget. If a custom hotkey selects a row through a client script, Pre-Hover can use the
    selected caption to identify the destination.
  - An arrival without a pick where one was recorded before is filed under the picked way in only when a menu was
    up, so the pick may have gone unseen. Likewise a pick seen later renames the way in recorded without it only if a
    menu was up for those arrivals; otherwise both stay. With no menu the pick was optional (Teleport to House's warning, "Cast
    teleport anyway"), and the clicks without it become a way in of the same destination, so both predict it.
  - Using an item on an object or NPC is keyed on the object or NPC, with the item in the option
    (`OBJECT:33176:Use Bottomless compost bucket@…`). It starts a chain like any object click.
- **Transition**: detected after a trigger by any of these: a teleport animation *with* a teleport graphic on
  the local player (an animation alone is picking, composting and the like; a 1-tile step after it is a walk), `GameState.LOADING`, a plane change, or a jump of more than 2 tiles in
  `WorldPoint` within one tick, or a 2-tile move that running can't make because the collision map blocks the way (a
  hop over a boulder), or a blocked 1-tile step while the click's animation plays (onto a stile). The same step before
  the animation is walking into the object clicked (into a fairy ring, before its teleport), so it isn't one; a second
  one on the next tick is (rocks that play no animation), from the tile before the first. A
  `LOADING` on a step a walk can make isn't one either: the map reloads as the player walks on. A walk clicked in the same tick as an object click still lets that click's move through: the
  game does both, the object first.
- **Arrival**: the first tick after the transition on which the player is standing still on a
  tile (`LOGGED_IN`). Built as two moments: *arrived* (the tick the transition moves the player;
  until it has landed the prediction made before stays, since the live object is still on its way there. Once the
  player stands on the landing tile, drawn there, until the live clickbox covers 90% of it (not before: a
  tightrope's live box slides over it on the way) (the prediction is the part clickable throughout the camera's catch-up, so the
  highlight then grows into the live box instead of jumping); then the live object. A climb's plane change comes ticks before the landing, while the camera hasn't followed, and a
  tightrope walks the player on for ticks. Turning, tilting or zooming the camera meanwhile aims again for the new
  camera as before the transition, from its departure tile; with that out of the scene (a teleport), from where the
  player is drawn, on the landing's plane only, else the live object shows) and *landed* (standing still with no animation playing; record the
  landing tile, once the player is also drawn on it). In between the landing follows forced movement: moves while the
  transition's animation plays and moves walking can't make (a balance), however long, and the step off a
  balance's end: 1 tile on in the same direction before the player comes to rest (rocks still draw them a tile
  behind for a tick). A click while on a balance doesn't end the
  arrival (the game finishes the balance first), and a walk click only does with a move walking can make (never a
  plane change, a climb's next floor, nor more than 2 tiles, a jump's slide). An object clicked twice in a tick queues the second click; it only starts a crossing back
  once the animation has ended, and not on the tick it ends (a wall's second floor comes then). A jump over more than
  2 tiles is the object's transition only within 3 tiles of it: a lag spike (ticks 1.3–2.5 s apart) moves a running
  player 4–8 tiles a tick. A walk clicked as a forced move starts doesn't drop the object clicked: the
  game moves the player over it first (onto a tightrope). Not a move that starts while
  the last still plays: running is drawn up to 4 tiles behind as well. Also the POH's settle a tick after the load. A teleport moves the
  player on the tick its animation ends; a step while it plays is the walk before it. An animation counts for a
  click when it starts within 5 ticks of the click or of the player reaching its object.
- **Free**: the game ignores clicks while a transition holds the player and takes them again from the GameTick
  on which, after the arrival tick, no animation plays and the tick's move (if any) isn't a forced step (a step
  walking can't make, or more than 2 tiles on one plane). Not before the step off a balance's end either, and when that comes after a still
  tick (climbing down the Troll Stronghold rocks) the game holds the player through the step off too: clicks reaching
  it on the still tick or the step off's did nothing, from the tick after they work. An arrival by a change of plane
  with no animation started on its tick frees the player on that tick, though the climb's animation plays on (a rope
  ladder: clicks right after it climbed again every time); one that starts a landing animation then (a jump down, a
  wall) holds them. A teleport by spell, cape, jewellery or other item (its animation with a teleport graphic, over by
  then) frees the player on the tick it lands: every click made in the tick after worked at once (observations.md,
  2026-12-22). Except into the house, which moves the player again a tick later, and with the ectophial, which the
  player refills: those stay with the rule above. An animation that plays on after landing holds the player unless a
  click has shown it doesn't: a fairy ring's arrival animation (3266) plays to 4 ticks after landing, yet clicks work
  from a tick after (observations.md, 2026-12-29). A click shows it when it walks a player still held off: they stood
  still last tick and now take a step a walk can make, not a forced one (the step off the Troll Stronghold rocks'
  last rock, after a still tick, is one a walk could make too), towards the walk flag
  (`client.getLocalDestinationLocation()`), with a click since the landing, and not on the scene load's own move a tick
  after it. The next tick bears it out: still standing, or on towards the flag. Then the free tick is the tick before
  that step, and the animation playing is stored as one that lets go (`freeingAnimations`), for every way in. None are built in: until a
  click comes early enough to show it, the free tick stays at the animation's end. Without the
  flag nothing counts.
  A climb's last change of plane counts as free once its animation has ended, and a tightrope's last step onto walkable ground does even while the player is still drawn on
  the way. Always measured per tick at runtime, never taken from what's stored but for the animations that let go: how long a transition holds the player
  differs per obstacle (1 to 3 ticks after landing on the Seers' rooftop). See observations.md, 2026-12-15. What's
  stored only feeds the countdown's estimate, see "Expecting the free tick". Where the camera looks then,
  from the player's tile in local units, is stored per destination (`freeFocus`), but not for a teleport that frees the
  player as it lands, before the camera has followed: after a balance it's still catching
  up (about 340 short off the Seers' tightrope). Earlier clicks don't work, so a target is aimed at the part of its
  clickbox that holds from that camera until the camera settles, for quick and slow clicks alike; where none does,
  where it is from that camera, as a quick click finds it.
- **Departure**: the tile the player stood on when the transition moved them, learned per trigger.
  Predicting from it keeps the box still while the player walks up (see projection.md).
- **Destination**: a cluster of landing tiles reached by one trigger (way in). Two triggers into the same place
  (Teleport to House and the Home Portal) are two destinations, each with its own landings and targets: what's
  worth clicking can differ by how you came. Stores from before kept every way in in one destination; loading one
  splits it, copying the targets to each, except the same clicks with and without an optional pick (see above).
- A fairy ring (or the POH's Spiritual Fairy Tree) dialling a code is one way in, "Fairy ring BIQ" on that ring,
  whether the code was picked in the travel log ("Use code B I Q", then Confirm) or is the ring's last destination
  ("Ring-last-destination (BIQ)"). The last destination names its code, so dialling another code since makes it
  that code's route. Of several codes picked in the travel log the last is the one dialled. A ring click that names
  no code (a code dialled by hand, Ring-configure going straight to the last destination) is filed with the code
  route of that ring that lands in the same place, as a way in of its own, so it predicts there too. While the
  ring's dialog is open and no code is picked yet, it predicts nothing: any code may follow. Stores from before
  joined these destinations on load, keeping the targets.

## Learning

- Per trigger key, count the destinations it led to. Predict the most common one. If a trigger
  leads to different places with no dialog step, don't predict until one destination clearly
  dominates (≥ 80% of the time).
- Per destination, keep a histogram of landing tiles: `WorldPoint → count`. It decides where a landing belongs.
- Per trigger, also keep its landings per way in: the trigger of the arrival before. The POH's exit portal puts the
  player back where they entered from, so it lands on a different tile after Teleport to House than after the Home
  Portal. A way in's own landings are used once it has 2 and none of their tiles was ever landed on after any other
  way in. A random landing area hits the same tiles whatever came before, so it keeps all its landings.
- Likewise per start, the tile the player stood on when the object clicked moved them: a gap's jump lands in line
  with where it starts. When 2 starts or more each landed on one tile moved the same way, the landing is that move
  from the start nearest the player within the span the starts cover (the gap's row in line with them). Otherwise the
  start nearest the player picks (the only one that near, in straight-line distance), by the same rule as per way in;
  else the landings per way in.
- Merge a new landing tile into an existing destination of the same trigger when it's on the same plane and within
  ~10 tiles of that destination's tiles. Otherwise create a new destination.
- An object crossed either way (a shortcut, a door) is one trigger with two destinations: a landing within a tile of
  where that trigger last departed for a destination, on the same plane, is the crossing back (a ladder lands next to
  where it starts, a plane up), and goes to another one. Before the
  crossing, the destination whose departure is nearest the player is predicted.
- A short hop (landing in the loaded scene, on the same plane, within a tick of the click) draws its targets' live
  clickboxes from the click on: there's no time to aim ahead, and the live box follows the camera all the way there.
  "Within a tick" counts the ticks from the click (or the last step) to the arrival plus the ticks the transition
  moved the player on after it (`moveTicks`, learned per trigger): a tightrope arrives a tick after its click but
  walks the player on for 7 more, so it's aimed ahead.
- The same object clicked twice in one tick before it moved the player (a shortcut crossed there and back) starts the
  next chain once the first crossing arrives. It's dropped if the player doesn't move again within 2 ticks.
- "Reset landings" clears a destination's landings and trigger stats but keeps its trigger, its targets and its
  place (`anchor`, the most-landed tile), so the next landing there by that trigger finds it again.
- Instances have different world coordinates on every entry. Convert tiles with
  `WorldPoint.fromLocalInstance(client, localPoint)`. That gives the template tile, which stays
  the same across entries, so key destinations and target snapshots on it.
- **The POH is in v1.** Teleport to House is one of the most common teleports, and the pool,
  jewellery box and portal nexus are classic first clicks. You arrive on a fixed tile next to the
  exit portal, so the landing isn't random. If the player rebuilds rooms, the snapshot's object
  won't be at its template tile any more: drop that target and let the player re-mark or
  re-learn it.
- Other instances (raids, minigames): out of v1.
- Observed: Teleport to House showed `LOADING` → `LOGGED_IN` within the same second. The loading
  screen alone is far too short to aim in, so the marker must appear from the trigger click or
  cast animation onwards, not from `LOADING`.

## Expecting the free tick

For the countdown (`FreeTicks`, `Progress`). An estimate only: nothing glows or sounds because of it.

- Per trigger, how many ticks after each of three moments the game took clicks again: the **start** (the player stands
  where the transition starts, the tick before the click at the earliest), its **animation** starting, and the
  **arrival**. Each is a histogram (`ticks → count`, 8 at most). Each trip that takes another number of ticks
  takes one off, so a wrong timing wears out in a few trips whatever caused it, and a route whose timing changed is
  learned again (`countdown-troll-rocks-hangs.json`). Timings later than a free tick that came while an animation known to
  let go played on are dropped at once: they were taken from that animation's end, before a click showed it lets go. A number counts once it was timed twice and it holds 80% of the
  counts; from the start, a tick more counts as the same, as the server gets a click made late in a
  tick on the next one. Counted whether or not the countdown is on, so it works as soon as it's turned on. When the
  client hangs it may skip ticks, and the count comes out too low (climbs down the Troll Stronghold rocks, 3.6 s each:
  6 ticks, but 2 and 5 across gaps of over a second, 2026-12-22). So a count across a gap of a second or more only adds
  to one that's there already, or is the first.
- The estimate counts from the latest moment reached, so a late click or a lag spike puts it right as soon as the
  animation, or else the arrival, is seen. A moment that should have come by now comes next tick at the earliest;
  more than 2 ticks behind, there's no estimate any more.
- The start is the tile the *walk* ended on, the last 8 per trigger, not the departure: a forced first step (onto a
  tightrope, into a fairy ring) is part of the transition. Its walk is redone every tick, from where the player is to
  the nearest start: a breadth-first search over the scene's collision map (`Walkable.steps`) by the game's rules, 2
  tiles a tick running, 1 walking. When the energy won't last there's no estimate, as there's no telling where the
  player slows down. Once the player stands still for 2 ticks the walk is over.
- Clicking the same thing again goes on with the count, unless the game dropped the earlier click because a transition
  was playing or still held the player: then the count starts at the new one. A click on the free tick itself may just
  have worked; it did when the player set off.
- Spells and items start where they're clicked, and a menu's last pick starts the count again. While a menu or dialog
  is still open there's no estimate. NPCs move about, so those count from the animation or the arrival only.
- No estimate for a transition over within a tick of its click.

## Stored data (JSON in config group `pre-hover`, via the injected `Gson`)

```
Destination { id, name, iconItemId, iconSpriteId, plane, landingTiles: {WorldPoint: count},
              triggers: {TriggerKey: {count, landings: {WorldPoint: count}, landingsAfter: {TriggerKey: {...}}, landingsFrom: {WorldPoint: {...}},
                         freeTicks: {counts: {START|ANIMATION|ARRIVAL: {ticks: count}}, starts: [WorldPoint]}}} }
Destination { ..., firstClickArrivals: {click: [arrival]}, muted, standIn: [dx, dy], freeFocus: [dx, dy] }
Target      { id, destinationId, name, objects: [ObjectSnapshot], option, style, sets: [setId],
              state: SUGGESTED|ON|OFF|HIDDEN, source: MANUAL|LEARNED, suggestedMs, suggestedAfter, seen }
TargetSet   { id, name, on }
RouteBook   { destinations, targets, sets, nextId, freeingAnimations: [animationId] }
ObjectSnapshot { objectId, worldPoint, orientation, hull: [[dx, dy, dz]...] }
```

A tile target is an `ObjectSnapshot` with `objectId` -1 (`ObjectSnapshot.TILE`). It's projected as a flat,
bounding-box-only model on the tile's corners, so its hull is the tile's four corners and it goes through the same
landing-area solve as an object.

Keep the payload small (hull points, not full models) and cap how many destinations are stored. RuneLite's profile sync
rejects a value over 256 KiB (measured: 262,046 characters synced, 263,265 didn't), and a profile reloaded from the
server then brings back an old copy, losing routes. So pictures (`icon`) aren't stored but drawn again when seen, the
ground and walkability survey is stored only for destinations with targets (surveyed again when one lands there or
gets a target), fights (NPC Attack, spells on NPCs) aren't learned as routes, and past 160,000 characters the least
landed on destinations without targets are dropped, then the countdown timings of the least landed on others, and only
then places without targets the player hid or muted, as landing there again doesn't bring that choice back. The place
landed on last always stays: it has the fewest landings when it's new, and can still get a target.
Only the stored copy is trimmed like that; the routes in memory keep everything up to 200 destinations, and past that
drop places in the same order, one with targets only when there's no other.
Routes that read fine but would be stored differently now (an older version's) are stored again as soon as they're loaded, so an update shrinks an oversized store by itself; a
store that can't be read isn't stored again on load. Countdown timings that can't be read are dropped on their own, so
they don't take the routes with them. RuneLite keeps the plugin running through a profile switch, so `ProfileChanged`
loads the new profile's routes: the old ones would be stored over them at the next landing. RuneLite has the new
profile on a while before that event (it posts each setting that differs first), so routes are only stored while the
profile they were loaded from is on.
