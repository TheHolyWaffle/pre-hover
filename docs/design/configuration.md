# Configuring which objects to pre-hover

Goal: zero typing, no IDs. Most users should never open the panel.

## 1. Learn by doing: suggestions (default)

Learning captures; the player decides. After an arrival, the first object option the player clicks within ~10 ticks
counts for that destination. It must be an object, not walking, an NPC or an item.

- Each destination keeps its last 20 arrivals' first clicks. When the same object option is the first click after 3 of
  them, it becomes a `SUGGESTED` target. A suggestion is never drawn.
  - The window is a recency check, not a share: replaying the dev sessions showed a share rule (e.g. 60% of the last 5)
    drops real targets at hubs like the POH, where the Nexus, a pendant and the exit portal are all regular first clicks.
  - Clicks on an object that's already a target, in any state, don't count. A deleted target needs 3 fresh ones.
- One chat line when it's made, while the player is at the object: "you usually click *X* first here. Add it under
  Suggested in the Pre-Hover side panel." The panel is the main way to take suggestions up; shift-right-click → Pre-hover works
  too. It's said once per suggestion: going back and forth (house portal in, exit portal out) makes one at each end.
  Setting: `Suggestions in chat`.
- A suggestion left alone for 10 more arrivals there, or 14 days, is dropped quietly, with its counts. It can come back.
- Target states: `SUGGESTED` → `ON` ⇄ `OFF`, and `HIDDEN`. Hidden targets are kept, so learning never suggests them
  again; restoring one turns it on. Dismissing a suggestion forgets it instead: the same clicks can suggest it again.
- A destination can be muted ("Suggest objects here" off): no suggestions there, its objects still draw.
- A destination can be hidden (its "⋯" → Hide): nothing is drawn or suggested there, its suggestions leave Suggested and the
  side panel button's dot, and shift-right-click offers nothing there. Arrivals are still learned, so it's recognised.
  It's listed in the Hidden section with "Show here again".
- Setting `Learn targets`: `Off` / `Suggest` (default) / `Show right away`, which skips the suggestion and draws the
  target at once with a chat line.

## 2. Shift-right-click on an object (manual)

These entries are client-only, like Object Markers, and never sent to the server. Each object's go just above its
Examine, with its other entries. They're added after every other plugin's (`onMenuOpened` at priority -1): Menu
Entry Swapper inserts at the indexes the menu had when it opened, so its `Swap left-click` entries would otherwise
land among another object's.

- `Pre-hover` (when you're at a known destination): adds the object as a target for that
  destination.
- `Pre-hover all <name>`: adds every object with the same ID within ~15 tiles as **one** target
  group. Use it for rows of bank booths or several altars. See
  [landing-area.md](landing-area.md) for why groups matter.
- `Pre-hover` on the ground (below Walk here): adds the tile under the cursor as a target. The menu just says
  "Tile"; the target is named by its coordinates ("Tile 3213, 3424") so the panel tells several tiles at one
  destination apart. It draws the tile's outline, with its label off (Style turns it on), and its picture is the
  tile as the game draws it, with the scenery on it: decorations, walls and fences, and one-tile objects (not
  players, NPCs or bigger objects), redrawn when what stands on it changes. Tiles are never learned: walking isn't
  an object click.
- `Pre-hover off`: turns the target off, as unticking it in the side panel does. Its entry then reads `Pre-hover`
  again, which turns it back on with its style.
- On a suggestion: `Pre-hover` takes it up (on) and `Pre-hover: hide` hides it. On a hidden target, `Pre-hover`
  restores it.
- Where several ways in land at the same place, the entries are for the one the player came by. Each entry names it
  in grey after the object, by its name after the last pick to keep the menu narrow: "Pre-hover Redwood
  birdhouse (via Mushroom Meadow)", "Pre-hover Altar of the Occult (via Teleport to House)". While a transition has
  arrived but not landed yet (a teleport's animation winding down), they're for that one; on a first arrival by it
  there's nothing to link to until it lands.
- If you're not at a known destination but a transition ended less than 5 minutes ago, link the
  object to that transition's destination. Otherwise don't show the entries.

Adding a target also takes its geometry snapshot (case B in [projection.md](projection.md)).

## 3. Side panel (NavigationButton)

The panel is narrow (~225 px), so every row keeps one control beside its name and moves the rest into a "⋯" menu.

- Two tabs: **Shown** (targets that are on or off) and **Suggested (n)** (suggestions). Below the suggestions, a
  **Hidden (n)** section, folded whenever the panel or the tab opens (kept open across refreshes), holds hidden targets and muted and hidden
  destinations. The suggestions and the open Hidden section each start with a one-line note on what they hold;
  Hidden's says its objects are never drawn and never suggested again. Every button and menu entry whose effect isn't obvious from its name says it in a tooltip,
  above all how Hide (never suggested again) differs from Dismiss and Delete (can be suggested again).
- Destinations listed by name, with the item or spell of their way in, or a picture of the object that starts the
  route. Object pictures are learned when the route is used. Auto-named from the clicks
  that led there: the thing clicked, its option when that says more ("Ardougne cloak 4 (Farm Teleport)"), and any menu
  pick ("Portal Nexus > Catherby"; the RuneScape font has no arrows). The way in shows as the name's tooltip.
- Two destinations with the same name (one Mushtree pick from two Mushtrees) get a small "from *place*" line: the name
  of the destination landed on most near the object their way in starts at, after its last pick. One named by a pick
  wins, since that names the place ("House on the Hill" over "Digsite Pendant (Fossil Island)").
- A search box tops Shown (while it has anything). Each word typed must fit in one word of a destination's name, origin
  or way in, or of an object's name: at its start, anywhere in it, or with its letters in order but others between
  ("frm gld" finds Farming Guild), best in that order. A matching destination shows all its objects; otherwise only its
  matching ones show. Results go best match first, then most arrived at, with the matched letters of their names in
  orange. Folding is off while searching.
- Shown lists destinations by how often they've been arrived at, most first.
- The destination arrived at last this session has an orange border titled "Last used", so it's clear which way in was used.
- A click on a destination's header folds it to one line with its target count, kept across refreshes. Its "⋯" menu
  renames it, turns suggestions there off or on, hides it, resets its landings or deletes it. Resetting and deleting require
  confirmation. No landing stats.
- Per target on Shown: picture, a checkbox (on/off) with the wrapped name, and a "⋯" menu: Style, Sets, Hide, Delete.
  Delete forgets it (it can be suggested again); Hide keeps it under Hidden.
- Suggested: suggestions per destination, most arrived at first, each with Add, Hide (never suggest
  again, kept under Hidden) and Dismiss (forget it; it can come back); "Dismiss all" above them.
  Opening the panel while there are unseen suggestions selects Suggested and marks them seen.
- The side panel button gets an orange dot while there are unseen suggestions. Changing the button closes its panel, so
  the dot only changes while the panel is closed.
- The Hidden section: hidden targets with Restore, muted destinations with "Suggest here again", and hidden destinations with
  "Show here again".
- Per target, under Style: label text, then highlight colour, sound, label on/off, label colour and label position. Each starts at
  the default, which follows the global setting and shows its value ("Default (Show)", a button in the default
  colour). The sound is Default, Off or one of the sounds, played as it's picked; a target can play one with the
  setting off. The label text starts as the target's name; changed, it replaces the name in the game and in the panel
  (the original stays in the row's tooltip), and an × beside it, or clearing it, goes back to the name. The label
  colour and position are hidden while the label is. Stored in the target (`Style`), so it travels
  with the routes in the RuneLite profile (synced across machines like any config).
- A "Getting started" card tops Shown on first launch: three short lines (what lands in Suggested; add there or
  shift-right-click → Pre-hover; Hide = never suggested again). Its × turns off the `Show getting started` setting, which brings it back. It replaces
  Shown's empty-state text while it's there.
- No import/export for now.

### Sets

Named groups the player turns on and off together ("Bossing", "Skilling"). A target can be in several.

- A target is drawn when it's on and either in no set, or in at least one set that's on. Sets only ever hide, so a
  player who never makes one sees no difference.
- Made from a target's "⋯" → Sets → New set…; the same submenu adds it to or takes it out of each set. The set chips
  show above the tabs only once a set exists: a click turns one on or off, right-click renames or deletes it. Deleting a
  set keeps its targets.
- Learning ignores sets: a taken-up suggestion is in no set, so it always shows.
- A target that's on but hidden by its sets has a grey name and says why in its tooltip.

## 4. Global settings

- Display: `Sweet spot only` / `Sweet spot + per-tile outlines` / `Heatmap`. Default: the first.
- `Show after arrival`: how long the marker stays once the scene is visible again (default 1800 ms, 0 hides it
  right away), or until the next click. The timer starts when the scene is visible, the transition has landed (a
  drop off a roof changes plane ticks before the landing) and the player is drawn on their
  tile (a hop's animation outlasts its tick, and quick hops play one after another; not once they walk off), and the
  highlight follows
  the live clickbox as the camera moves. While the scene is hidden, the prediction uses the region shared
  by the first, midpoint and settled camera views. When those views don't overlap (a jump down from a roof drops the camera far), it's shown where the camera settles.
  Above 0, the highlight gets a white glow once a click on it would work and hit the object, whether or not the
  cursor is already on it: the game takes clicks again (see "Free" in
  [triggers-and-destinations.md](triggers-and-destinations.md)) and the live clickbox covers 90% of what's drawn. From
  then on the live clickbox shows, glowing: the kept prediction lies within it then, so the highlight grows into the
  whole object. A prediction
  with a dashed edge has no part that stays clickable through the ease: it's where the target is at one moment only
  (as clicks start to work, else once the camera settles).
  A tile, too small to stay put while the camera eases, is shown where it settles.
- `Countdown` (`Outline and number` by default): until clicks should work, as [triggers-and-destinations.md](triggers-and-destinations.md)
  expects ("Expecting the free tick"). `Outline`: over the last 3 ticks a white outline closes in on the highlight:
  5 px outside it all round (its hollows too) plus 14 per tick left, fading in from 3.6 to 3 ticks. It waits at 5 px
  until the game really takes clicks; then it's gone and the glow starts, so an estimate never says "click now". It
  moves evenly, also on through a tick that comes late (for a tick at most). The server ticks on while the client hangs
  (a scene load, a slow frame), so a late tick counts from about when it was due: the next comes on time. `Number`: the
  whole ticks left after the label ("Tightrope 12"), alone where labels are off, until clicks work. `Outline and
  number`: both.
  One target only, as they all start to work at once: the one under the cursor, else the nearest. A random landing
  area closes in on the solid spot to aim at. Nothing shows without an estimate, or when one first comes with a tick
  left.
- Sound (off by default): `Play a sound` as a highlight starts to glow, once per target per arrival, and one sound
  however many targets start together. `Sound` picks one of four chimes shipped as WAVs (16-bit PCM mono: Java Sound
  can't decode MP3 without a library), a game sound effect (Boop, Bloop, Pop, Plop, Tinkle, Twinkle, Ding, Bell), or
  Custom: one WAV of the player's own. Picking Custom (in the settings, or for an object) opens a file dialog; a 16-bit
  or 8-bit PCM WAV of at most 5 seconds is copied into the plugin's folder (`custom-sound.wav`, through `Filepath`) and
  played, anything else is refused with why (an MP3: convert it). Picking Custom again in the settings, or an object's
  "..." beside its sound, picks another. Picking Custom from a list keeps it only once a file that plays is picked:
  cancelled, refused or not copied, the choice goes back, even with a custom sound kept from before (the setting to
  the sound it had, or the default; an object to what it had). Its "..." only replaces the file: not picking one keeps
  the custom sound there was, or, with none, puts the object back to Default (and the setting, if it's on Custom). A copy goes by way of a temporary file, so a failed
  one keeps the old sound. A custom sound that can't play when due (never picked, or gone since) plays the default
  chime. The file stays on that computer; the setting syncs with the profile.
  A profile switch changes these settings too, then posts `ProfileChanged`: a change is only played (or asks for a
  file) once 250 ms pass without one.
  `Volume` 0–100% (default 50): gain on the chimes, the volume passed to the game's sounds, so a muted game still
  plays them. Changing the sound or volume plays it. Each target can override the sound and turn it on or off.
- Minimum arrivals before predicting a destination (default 1).
- `Highlight color`, `Show labels` (on), `Label color` (white) and `Label position` (center by default, top,
  bottom, left or right): defaults for every target, each overridable per target in the panel. Built.
- A hotkey to hide temporarily.
