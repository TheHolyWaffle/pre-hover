# Pre-hovering a random landing area

Many teleports land on a random tile inside a small area. We want **one screen point** that hits
the target from as many of those tiles as possible, ideally all of them.

## Setup

- Landing tiles `L_i` with weights `w_i`. Weights come from the destination's histogram, plus a
  small prior for tiles that haven't been seen yet: walkable tiles inside the bounding box of the
  observed tiles (checked against collision flags captured while at the destination). That
  covers spots we haven't landed on yet but plausibly could.
- A target **group**: equivalent objects `o_j`. Any bank booth in the row will do.
- For every pair `(L_i, o_j)`: the projected clickbox polygon `P_ij`, which is `o_j` shifted by
  `focus(now) − focus(L_i)` (see [projection.md](projection.md)).
- Utility `u_ij ∈ (0, 1]`: 1 for the object nearest to `L_i`, and lower for objects that need
  extra walking. For example `1 / (1 + 0.5 · extraTicks)`, where extra ticks are the extra
  path length ÷ 2 for running.

## Score

```
score(p) = Σ_i  w_i · max_j ( [p ∈ P_ij] · u_ij )
```

The share of landings where clicking `p` hits a target (weighted by how good that target is).
Groups make this much better. From each tile, *any* booth counts, so the chance that some point
works from every tile goes up a lot.

## Algorithm

0. **Raster and margin.** Draw every `P_ij` onto one grid of 2 px cells over the union's bounds (coarser when the
   bounds are huge), only within its own bounds, and keep the cells at least `LandingArea.MARGIN` (4 px) inside its
   edge (chamfer distance), so the aim keeps clear of each clickbox's edge. A clickbox too thin to shrink is kept as
   it is. Coverage is still reported against the real shapes.
1. **Exact first.** The cells every landing tile covers with some `P_ij`. If there are any, every landing tile is
   covered. Pick the cell furthest from the region's edge (the "pole of inaccessibility", two-pass chamfer distance
   transform). That gives the most room for calibration error and hand jitter.
2. **Otherwise, best coverage.** On the same grid:
   - add the weighted, utility-scaled coverage per cell
   - optionally subtract a penalty for cells over the player models standing on landing tiles.
     Other players arriving at busy spots can take the left-click.
   - take the cells within ~5% of the best score, and among those pick the one furthest from the
     region's edge
3. Return the point `p*`, its coverage `score(p*) / Σ w_i`, and the "safe region" (cells
   ≥ 95% of the best score) as a shape to draw.

Cost: tens of polygons and a few thousand cells. Recompute only when the camera key changes
(yaw, pitch, zoom, viewport size, calibration) or the data changes. Never every frame.

## Display

- Fill the safe region and mark `p*` with a small crosshair.
- Colour by coverage: green = every landing tile, amber ≥ 70%, red lower.
- Optionally draw faint outlines of each tile's clickbox, or a heatmap of the score.
- **Stability:** while a transition is running, only move `p*` when the camera moves. Keep the
  old point unless a new one scores clearly better (hysteresis), so the aim point doesn't jump.
- After arrival, the real tile is known: switch to the live clickbox for that tile, and drop the
  safe region once the real object has rendered.

## Learning feedback

- After each arrival, record whether `p*` would have hit a target from the actual tile. Show the
  hit rate in the panel.
- If the landing histogram grows a lot, mark the destination's cached result as stale.
