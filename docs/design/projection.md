# Projecting a clickbox from a future player position

## Why it works

The OSRS camera orbits a **focal point** a fixed height above the player. When the player moves,
the focal point moves with them, and yaw, pitch and zoom stay the same. So the screen position of
an object depends only on:

- the object's offset from the player (in local units, plus the ground height difference), and
- the current camera yaw, pitch, zoom and viewport.

To see an object as it will look once the player stands on landing tile `L`, keep today's camera
and **shift the object by `focus(now) − focus(L)`**. Then project it normally:
`Perspective.getClickbox(client, worldView, model, orientation, x + dx, y + dy, z + dz)` for a
live model, or `Perspective.localToCanvas` per vertex for a stored snapshot.

## Focal point

- Direction the camera looks: `forward = (-sin(yaw)·cos(pitch), cos(yaw)·cos(pitch), sin(pitch))`
  from `client.getCameraFpYaw()` / `getCameraFpPitch()` (radians). Position:
  `getCameraFpX/Y/Z()`.
- `focus(now) = camera + distance · forward`. `focus(L) = (L.x, L.y, ground(L) − followHeight)`.
- `client.getCameraFocalPoint*` is only valid in free-camera mode, so `distance` and
  `followHeight` are modelled (`FocalPointModel`). Measured (see
  [observations.md](observations.md)): `distance = 1.25 · (600 + 3·pitch/Perspective.UNIT)`,
  independent of zoom, and `followHeight = −164 + 36 · ln(client.getScale())`.
- Zoom changes only `client.getScale()`, never the camera distance.
- The focal point trails the player: horizontally it closes 1/16 of the gap every 20 ms client
  cycle (~86% per tick), unless the gap is over 500 units on an axis, then it jumps. Its height is
  the ground under where the player is drawn, so a plane change moves it up or down at once. Measured off the
  Seers' gap jump (2026-12-15): the camera rose by the roof's 136-unit step the tick the player was drawn on the
  landing, while the focal point still trailed 168 units behind over lower roof.
- **The game holds a low camera up near higher ground.** Its pitch floor is 0.75 pitch units (2048ths of a turn)
  per unit the highest tile corner within 4 tiles of the focal point's tile (a 9×9 of corners) rises above the ground
  under the focal point, between the lowest and highest pitch (128–383). The pitch rises 1/24 of the way to the floor
  every client cycle and falls back 1/80, never below the player's own. Fitted on 1,316 cycles off the Seers' rooftop
  at the lowest pitch (2026-12-15): off by 0.3 pitch units on average. Predictions work from the player's own pitch
  (`getCameraPitchTarget`), follow the floor along the eased focal point, and start from the pitch the game held the
  camera at as the player became free, stored with `freeFocus`: off a gap jump it's still falling back from the roof
  edge the focal point passed. The plugin follows that held pitch every client cycle with the same rule, never from
  the camera's pitch: that's above the player's own while they turn it down too, and while their own pitch hides
  the hold it says nothing. A held pitch read off the camera mid-drag tilted the next wall climb's prediction to
  0.81 rad. So `focus(now)` must come
  from the camera axis, not from the player's position.
- **Keep the aim valid as the camera eases.** After a short transition, a ladder can slide about 25 px in
  the first tick. `FocalPointModel.cameraAfterArrival(now, L, ground, ms)` gives the camera `ms` after
  arrival. The prediction intersects each object's clickbox at the start, halfway through the ease, and
  at the end. If there's no overlap, that object has no safe spot for the landing.
  When the scene becomes visible, the live clickbox moves with the camera. Long teleports that snap
  the camera need one projection per object and landing.
- **Predict from where the transition starts, not from where the player is.** Each trigger learns
  its departure tile (where the player stood when the transition moved them). The camera settles
  there while the transition's animation plays (2+ ticks, so ~2% of the gap is left). So the box
  depends only on that tile and the camera angle, and holds still while the player walks up to the
  ladder, which is what lets the mouse rest on it. Without a known departure tile, Pre-Hover models
  the walk to the walk destination instead; that box drifts a few px per frame.
- **Self-calibrate at runtime** (`FocalPointCalibration`). When the camera hasn't moved for ~15
  frames and the player hasn't moved for ≥ 2 ticks, the camera axis passes over the player.
  Intersect the axis with the player's position to measure the distance factor and the follow
  base. Reject outliers, blend the measurement in gradually, and start over after 5 outliers in
  a row (other camera settings).
- `ground(L)`: `Perspective.getTileHeight` at the tile centre on the landing plane. On flat
  ground it agrees with the footprint heights. Still to check on slopes: the camera may follow
  the highest ground under the footprint (`Perspective.getFootprintTileHeight`).
- Use `LocalPoint.fromWorld(worldView, x, y)` for tiles on another plane. The `WorldPoint`
  overload returns null for those, which breaks ladders and stairs.

## Clickbox per object type

| Type | Renderables | Notes |
| --- | --- | --- |
| `GameObject` | `getRenderable()` | pass `getModelOrientation()` |
| `WallObject` | `getRenderable1()`, `getRenderable2()` | |
| `DecorativeObject` | `getRenderable()`, `getRenderable2()` | first one offset by `getXOffset/getYOffset` |
| `GroundObject` | `getRenderable()` | |

Get the `Model` from the `Renderable` (`instanceof Model` or `getModel()`) and union the shapes
into an `Area`. Checked live: this matches `TileObject.getClickbox()` exactly for game, ground and
most wall objects. Two walls at the Farming Guild (10372, 34479) come out ~5 px off; the right
recipe for those is still open.

## Two cases

**A. Destination is inside the loaded scene** (no `GameState.LOADING`: ladders, stairs, short
teleports, shortcuts, doors). The target's `TileObject` is live, so project its real model with
the shift above. Use the landing plane for `ground(L)`.

**B. Destination is in a scene that isn't loaded** (most teleports). On an earlier visit, store a
**snapshot** relative to the landing area:
- the world location, plane and orientation
- the ground height at each vertex position, relative to the ground at the landing tiles
- the geometry: the model's vertex cloud (`getVerticesX/Y/Z`, rotated by orientation), or its
  convex hull reduced to ~32 points, or `getAABB(orientation)` as a fallback

Don't keep `Model` or `TileObject` references across a scene load. Stored: the 48 extreme vertices
(`Snapshot.extremePoints`); projected with the shift, their convex hull is the object's *hull*, not
its clickbox. The game's clickbox is the union of each visible face's screen box (padded 5 px),
clipped to the projected AABB, so it needs every face. Whole models are too big to store (the Altar
of the Occult has 1,412 vertices and 2,214 faces), so a copy of each target's models is kept in
memory whenever the object is seen, and projected with `Clickbox.of` from a camera moved by the
same shift (`Snapshot.viewedFrom`). Until an object has been seen in this client session, its hull
stands in. The models are kept as soon as the new scene has the objects, but the clickbox replaces
the hull only once no loading screen or fade is up, so the change happens as the scene appears.

Once the player has landed and the real object has spawned, switch to its live clickbox.

## Tracking objects

- Keep a set of `TileObject`s fed by the game, wall, decorative and ground `*Spawned` /
  `*Despawned` events. Clear it on `GameState.LOADING`.
- Scan the whole scene only once, on `startUp` (`clientThread.invoke`). Never scan every tick.
- Count the ticks the player has stood still. Calibration needs it.
