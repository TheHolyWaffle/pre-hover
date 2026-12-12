# Pre-hovering a random landing area

Many teleports land on a random tile inside a small area. We want **one screen point** that hits
the target from as many of those tiles as possible, ideally all of them.

## Setup

- Landing tiles `L_i` with weights `w_i`. A destination that has only ever landed on one tile lands there. Once it
  has landed on two or more, it lands on a random tile of an area, and OSRS picks each tile with the same chance: how
  often one was hit so far is coincidence. So every tile inside the bounding box of the observed tiles that a
  landing can walk to gets the same weight, seen or not. With 5 or more landings, a tile that has had 80% of them is a fixed
  landing and the only tile: a random area spreads its landings out, so the rest were misread arrivals (one two
  tiles from the house's tile once made it a 3×3 area). A tile landed on once, more than 3 tiles from every other
  while those have 5 or more landings, is a misread arrival and is left out, so it can't stretch the box. Two or three landings already give most of the area. A
  bounding box rather than a convex hull, since random landing areas are squares. On each arrival the box (plus 2 tiles) is surveyed: ground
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

- Before arrival with landings spread out: the target as seen from every landing, stacked translucent in the
  highlight colour: each landing's own clickbox filled and smoothed at a quarter of the colour's alpha (so overlaps
  build up), as strong as the landing is likely, fading towards the area's edge (`EDGE_FADE`: a tenth as strong at
  the furthest) so the stack is most solid in the middle. Drawn into an image once per recompute. A raster of
  overlap counts drawn scaled up was cheaper to build but looked blurry (2026-12-11). Solid on top, the **least-travel** spot: per screen point, the
  weighted mean distance the mouse has to move to be on a target once landed (0 from landings where it already is,
  a less good target counted `DETOUR_PX` further), and the points within 2 px of the least. It sits in the middle of
  the stack, between copies as readily as on one, and stays one compact area for thin or tall objects whose copies
  barely overlap. Tried and dropped on 2026-12-11: the sweet spot as its own region coloured by coverage (amber/red
  read as "wrong"), the target at its average position (didn't read as where to point), and the cells about as good
  as the best for hitting (fell apart into dots and slivers wherever copies barely overlap).
- For a fixed landing, the part of the clickbox shared by the projected views through the camera's ease.
  Once the scene is visible after arrival, draw the live clickbox.
- Each target's name beside what's drawn (`Show labels`, `Label color`, `Label position`; each overridable per
  target). Where the label would leave the view it's moved in, with an arrow towards the target; a label that fits
  stays put without one, even when its object is partly off screen. An object wholly off screen, or behind the camera,
  still gets a place to point at: its projected bounding box, or behind the camera a spot far beyond the view's edge
  in its direction.
- That limit is geometric, not a matter of a better search: the camera snaps onto whichever tile is landed on, so a
  flat 2x2 patch from a 5x5 area lies under any one screen point for at most 4 of 25 tiles (16%). The search reaches
  that from 3 landings on (`LandingAreaTest`, `RandomAreaSim`).
- **Stability:** while a transition is running, only move `p*` when the camera moves. Built: a pick keeps to the same
  landings until the best spot's landings outweigh them twice over, and its region and colour are those landings',
  whatever else its aim happens to hit; where the camera leaves no spot hitting from all of them, the least
  landed-on is dropped, which only grows the region. Several spots about as good, each for a different few
  landings, would otherwise take turns while the camera turns (seen with the Farming cape's 9 tiles around the guild
  shelves: hops of ~45 px).
- After arrival, the real tile is known: switch to the live clickbox for that tile, and drop the
  safe region once the real object has rendered.

## Learning feedback

- After each arrival, record whether `p*` would have hit a target from the actual tile. Show the
  hit rate in the panel.
- If the landing histogram grows a lot, mark the destination's cached result as stale.
