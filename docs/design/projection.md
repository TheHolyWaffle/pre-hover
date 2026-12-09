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
  `followHeight` have to be modelled. Hypothesis to verify: `distance` is proportional to
  `600 + 3·pitch/Perspective.UNIT`, and `followHeight` is roughly linear in
  `ln(client.getScale())`.
- **Self-calibrate at runtime.** When the camera hasn't moved for ~15 frames and the player hasn't
  moved for ≥ 2 ticks, the camera axis passes over the player. Intersect the axis with the
  player's position to measure `distance` and `followHeight`. Reject outliers and blend the
  measurement in gradually. Measure starting values in a dev session and hardcode them as
  defaults.
- `ground(L)`: the camera follows the **highest** ground under the player's footprint (centre
  and corners, i.e. the minimum `Perspective.getTileHeight`, because negative is up). Check this
  against `Perspective.getFootprintTileHeight` on slopes.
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
into an `Area`.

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

Don't keep `Model` or `TileObject` references across a scene load. To draw, project each
snapshot point with the shift and take the convex hull.

Once the player has landed and the real object has spawned, switch to its live clickbox.

## Tracking objects

- Keep a set of `TileObject`s fed by the game, wall, decorative and ground `*Spawned` /
  `*Despawned` events. Clear it on `GameState.LOADING`.
- Scan the whole scene only once, on `startUp` (`clientThread.invoke`). Never scan every tick.
- Count the ticks the player has stood still. Calibration needs it.
