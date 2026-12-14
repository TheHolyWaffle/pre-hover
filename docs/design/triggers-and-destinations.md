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
    within 10 ticks. Side-panel clicks (spells, worn items, inventory, prayers) always start a new
    one: a cape teleport right after an unrelated object click is its own trigger.
  - Menu picks by key send no menu event (the Portal Nexus, Magic Mushtree, spirit tree, jewellery box are mostly
    used by key). Built: a key typed while an interface opened since the chain's last click shows an entry for it
    ("1: Varrock", in any colours) adds a `PICK` with the entry's text. In the chatbox's "Select an Option" menu the
    key is the option's place. A mouse click on such an entry adds the same `PICK`, so both ways are one trigger.
    When the client builds a Nexus, jewellery box or standard scroll menu, Pre-Hover records the caption for
    each selection widget. If a custom hotkey selects a row through a client script, Pre-Hover can use the
    selected caption to identify the destination.
  - Using an item on an object or NPC is keyed on the object or NPC, with the item in the option
    (`OBJECT:33176:Use Bottomless compost bucket@…`). It starts a chain like any object click.
- **Transition**: detected after a trigger by any of these: a teleport animation *with* a teleport graphic on
  the local player (an animation alone is picking, composting and the like; a 1-tile step after it is a walk), `GameState.LOADING`, a plane change, or a jump of more than 2 tiles in
  `WorldPoint` within one tick.
- **Arrival**: the first tick after the transition on which the player is standing still on a
  tile (`LOGGED_IN`). Built as two moments: *arrived* (the tick the transition moves the player;
  switch to the live object) and *landed* (standing still with no animation playing; record the
  landing tile). In between the landing follows forced movement while the transition's animation
  plays (agility shortcuts) and the POH's settle a tick after the load. A teleport moves the
  player on the tick its animation ends; a step while it plays is the walk before it.
- **Departure**: the tile the player stood on when the transition moved them, learned per trigger.
  Predicting from it keeps the box still while the player walks up (see projection.md).
- **Destination**: a cluster of landing tiles reached by one trigger (way in). Two triggers into the same place
  (Teleport to House and the Home Portal) are two destinations, each with its own landings and targets: what's
  worth clicking can differ by how you came. Stores from before kept every way in in one destination; loading one
  splits it, copying the targets to each.

## Learning

- Per trigger key, count the destinations it led to. Predict the most common one. If a trigger
  leads to different places with no dialog step, don't predict until one destination clearly
  dominates (≥ 80% of the time).
- Per destination, keep a histogram of landing tiles: `WorldPoint → count`. It decides where a landing belongs.
- Per trigger, also keep its landings per way in: the trigger of the arrival before. The POH's exit portal puts the
  player back where they entered from, so it lands on a different tile after Teleport to House than after the Home
  Portal. A way in's own landings are used once it has 2 and none of their tiles was ever landed on after any other
  way in. A random landing area hits the same tiles whatever came before, so it keeps all its landings.
- Merge a new landing tile into an existing destination of the same trigger when it's on the same plane and within
  ~10 tiles of that destination's tiles. Otherwise create a new destination.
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

## Stored data (JSON in config group `pre-hover`, via the injected `Gson`)

```
Destination { id, name, iconItemId, iconSpriteId, plane, landingTiles: {WorldPoint: count},
              triggers: {TriggerKey: {count, landings: {WorldPoint: count}, landingsAfter: {TriggerKey: {...}}}} }
Destination { ..., firstClickArrivals: {click: [arrival]}, muted }
Target      { id, destinationId, name, objects: [ObjectSnapshot], option, style, sets: [setId],
              state: SUGGESTED|ON|OFF|HIDDEN, source: MANUAL|LEARNED, suggestedMs, suggestedAfter, seen }
TargetSet   { id, name, on }
ObjectSnapshot { objectId, worldPoint, orientation, hull: [[dx, dy, dz]...] }
```

A tile target is an `ObjectSnapshot` with `objectId` -1 (`ObjectSnapshot.TILE`). It's projected as a flat,
bounding-box-only model on the tile's corners, so its hull is the tile's four corners and it goes through the same
landing-area solve as an object.

Keep the payload small (hull points, not full models) and cap how many destinations are stored.
