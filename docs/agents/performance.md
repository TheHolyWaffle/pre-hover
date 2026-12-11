# Performance

- Don't scan the entire scene every tick or frame. Use events such as object and npc (de)spawn to track what you care about and maintain your own collection.
- Keep the computations in Overlays, which are run each frame, to a minimum.
- The prediction is redone on every frame the camera moves during a transition, so its cost is frame time.
  `PerformanceBudgetTest` times it at real targets' sizes (an altar-sized model, a 5 by 5 landing area) and
  `ClickboxTest.aDenseModelBecomesFewStrips` guards the clickbox's shortcut. Both run with `./gradlew test`; the
  budgets are skipped when `CI` is set. Keep them passing, and don't raise a budget to make a change fit: make the
  change cheaper.
- What keeps it cheap: `Clickbox.strips` hands `RectangleUnion` a few strips instead of thousands of face boxes;
  `LandingArea.solve` only visits the cells a landing covers; when the camera jumps, a tile's click moments are one
  landing; each target keeps its own cache key, so one with nothing on screen doesn't redo the others.
