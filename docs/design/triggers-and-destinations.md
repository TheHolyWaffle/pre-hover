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
- **Transition**: detected after a trigger by any of these: a teleport animation or graphic on
  the local player, `GameState.LOADING`, a plane change, or a jump of more than 2 tiles in
  `WorldPoint` within one tick.
- **Arrival**: the first tick after the transition on which the player is standing still on a
  tile (`LOGGED_IN`). Built as two moments: *arrived* (the tick the transition moves the player;
  switch to the live object) and *landed* (standing still with no animation playing; record the
  landing tile). In between the landing follows forced movement while the transition's animation
  plays (agility shortcuts) and the POH's settle a tick after the load. A teleport moves the
  player on the tick its animation ends; a step while it plays is the walk before it.
- **Departure**: the tile the player stood on when the transition moved them, learned per trigger.
  Predicting from it keeps the box still while the player walks up (see projection.md).
- **Destination**: a cluster of landing tiles, i.e. where arrivals end up. It's many-to-one:
  several triggers can lead to the same destination (ring of dueling and the Ferox portal both
  land at Ferox). Targets belong to a **destination**, not a trigger, so they work for every way
  of getting there.

## Learning

- Per trigger key, count the destinations it led to. Predict the most common one. If a trigger
  leads to different places with no dialog step, don't predict until one destination clearly
  dominates (≥ 80% of the time).
- Per destination, keep a histogram of landing tiles: `WorldPoint → count`.
- Merge a new landing tile into an existing destination when it's on the same plane and within
  ~10 tiles of that destination's tiles. Otherwise create a new destination.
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
Destination { id, name, plane, landingTiles: {WorldPoint: count}, triggers: {TriggerKey: count} }
Target      { destinationId, name, objects: [ObjectSnapshot], option, colour, enabled, source: MANUAL|LEARNED }
ObjectSnapshot { objectId, worldPoint, orientation, hull: [[dx, dy, dz]...] }
```

Keep the payload small (hull points, not full models) and cap how many destinations are stored.
