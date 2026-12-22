# Testing

**Never use screen-capture or computer-use tools on RuneScape, and never send game input** in any
form. Automating game input breaks Jagex's third-party client guidelines and gets the user's
account banned.

- Keep the maths (projection, camera model, landing-area search) in plain classes with no
  `Client` dependency, and cover it with unit tests and recorded fixtures
  (`src/test/resources/fixtures/`). Run them with `./gradlew test` (see
  [build-and-run.md](build-and-run.md) for the JDK).
- Any change to how transitions, arrivals, chains or routes are detected needs a replay fixture cut from a real
  client session that shows the case, with a test replaying it. `Replay` feeds a fixture through `TransitionTracker`
  and `RouteLearner` into a `RouteBook`, as the plugin does: assert on arrivals and landings (`TransitionTrackerTest`)
  or on where they're recorded and what's predicted after each click and tick (`RouteReplayTest`). Synthetic
  tests are fine on top, but the rules are tuned against what the game really does, so a fixed tick or tile limit
  must be justified by recorded data. Keep each fixture to the slice that matters and say in its `note` what it shows.
  Every `transition-*` fixture is also checked against general rules
  (`everyRecordedLandingIsWhereThePlayerFirstComesToRest`), so a rule fitted to one course or teleport fails on the
  recordings of others.
- Any change to when clicks are expected to work again (`FreeTicks`, `Progress`, the walk) needs a `countdown-*` fixture,
  which adds the collision map round the walk. `CountdownReplayTest` holds the estimate after every tick to the tick
  the game really took clicks.
- Any change to how the camera is modelled (`FocalPointModel`: the focal point's trail and height, the pitch the game
  holds a low camera at) needs the same: a `camera-*` fixture of the camera per tick and per client cycle, replayed
  by `CameraReplayTest` against the model's own functions, with thresholds set from what the recording gives.
- The side panel has integration tests (`PreHoverPanelTest`): the real panel, `PanelActions` and `Routes`, with
  the config in memory (Mockito), dialogs and clipboard faked, and both threads run in place. Tests run headless.
  Drive it by component name: tabs `tab:shown`, `tab:suggested`; set chips `set:<id>` (popup `renameSet`,
  `removeSet`); `destination:<id>` with `header` (click folds), `name`, `origin`, `icon` and `menu` (popup `rename`,
  `mute`, `hideDestination`, `reset`, `forget`); `target:<id>` with `enabled` and `targetMenu` (popup `style`, `sets` → `set:<id>` /
  `newSet`, `hide`, `remove`); on Suggested `suggestion`, `add`, `hide`, `dismiss`, `dismissAll`; its folded `hiddenSection` with
  `hidden`, `restore`, `unmute`, `unhide`; `search` (the Shown tab's filter); `guide` with `hideGuide`; style settings `labelText` (`labelTextReset`), `highlightColor`, `sound` (`customSound`), `showLabel`, `labelColor`, `labelPosition`. Add a test for every new panel
  action.
- `PerformanceBudgetTest` holds the per-frame prediction to time budgets (see [performance.md](performance.md)).
- For behaviour in the game, launch the client with `./gradlew run`, give the user a concrete
  scenario to play (e.g. "cast Varrock Teleport 3 times"), and tell them what to look for.
- Don't call a task done until the tests pass and the in-game behaviour is confirmed.
