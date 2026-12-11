# Pre-hovering a random landing area

Many teleports land on a random tile inside a small area. We want **one screen point** that hits
the target from as many of those tiles as possible, ideally all of them.

## Setup

- Landing tiles `L_i` with weights `w_i`. Weights come from the destination's histogram, plus a
  small prior for tiles that haven't been seen yet: tiles inside the bounding box of the observed
  tiles that a landing can walk to. That covers spots we haven't landed on yet but plausibly
  could, so two or three landings already give the whole area. A bounding box rather than a convex
  hull, since random landing areas are squares. On each arrival the box (plus 2 tiles) is surveyed: ground
  heights, and a flood fill over the collision flags from the landings marks blocked, walled-off
  and unreachable tiles. Both are stored with the destination, so it's never worked out again
  while predicting.
- A target **group**: equivalent objects `o_j`. Any bank booth in the row will do. Different targets at one
  destination (an altar and a portal) are not equivalent: each is solved, and drawn, on its own.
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
   - take the cells within ~5% of the best score, and among those pick the one furthest from the
     region's edge
3. Return the point `p*` and its coverage `score(p*) / Σ w_i`. The "safe region" to draw is built
   from the clickboxes themselves (no raster, no margin), so its edges are smooth: for every
   landing the shown aim hits, the union of its candidates at least as good as the one hit there,
   intersected. Clicking anywhere in it does at least as well as the aim.

Cost: tens of polygons and a few thousand cells. Recompute only when the camera key changes
(yaw, pitch, zoom, viewport size, calibration) or the data changes. Never every frame.

## Display

- Fill the safe region. A small crosshair on `p*` is optional (`Show crosshair`, off by default).
- With more than one target drawn, put each target's name above its region (`Label color`, white
  with a black shadow by default).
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
