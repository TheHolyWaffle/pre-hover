# Pre-Hover design

Input for the implementation sessions. The build order below says what's built.

## Goal

During any teleport or transition (spell or jewellery teleport, loading screen, fade to black,
ladder, stairs, agility shortcut, door, portal), draw where a chosen object's clickbox **will**
be on screen once the player arrives. The user aims during the transition and clicks the moment
it's over.

The plugin only draws. It never moves the mouse, injects input or adds menu entries that send
actions to the server (see [agents/hub-restrictions.md](agents/hub-restrictions.md)).

## Decisions

- The marker **must** draw during loading screens and fades. The overlay is on
  `OverlayLayer.ALWAYS_ON_TOP`. That's confirmed visible over the house loading interface (see
  [design/observations.md](design/observations.md)) and over `FADE_OVERLAY` fades. While a fade
  is open after arrival, Pre-Hover holds the prediction until the scene becomes visible and the
  live clickbox can take over.
- Teleports that reset the camera are out of scope for now. Later: detect them per trigger and
  apply a known camera offset.
- The target is the Plugin Hub.

## Topics

| Topic | Doc |
| --- | --- |
| Projecting a clickbox from a future player position, focal point, object tracking | [design/projection.md](design/projection.md) |
| Triggers, destinations, learning, stored data | [design/triggers-and-destinations.md](design/triggers-and-destinations.md) |
| How the player picks which objects to pre-hover | [design/configuration.md](design/configuration.md) |
| Random landing tiles: finding the best screen spot | [design/landing-area.md](design/landing-area.md) |
| Measured timings, layers and landing behaviour from live sessions | [design/observations.md](design/observations.md) |

## Build order

1. Pure projection + focal-point model + calibration, with unit tests. Then a live object in
   case A: prove it on a ladder or stairs with one hardcoded object. Done.
2. Fades on stairs, ladders and shortcuts: check which layers are still visible. Done.
3. Detect triggers, transitions and arrivals, and keep the landing histogram. Done.
4. Geometry snapshots (case B) and the manual shift-right-click flow. Done.
5. The landing-area algorithm. Done.
6. Learn-by-doing, the side panel. Built; live verification pending (scenarios at the end
   of [design/observations.md](design/observations.md)).
7. Suggestions instead of auto-learned targets, Shown/New/Hidden tabs, hide and mute, sets. Built; live verification
   pending.
