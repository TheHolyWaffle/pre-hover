# Configuring which objects to pre-hover

Goal: zero typing, no IDs. Most users should never open the panel.

## 1. Learn by doing (default on)

After an arrival, the first object option the player clicks within ~10 ticks is a candidate
target for that destination. The candidate must be an object, not walking, an NPC or an item.

- After the **same** destination → object option has happened **3 times**, create a `LEARNED`
  target and post one chat line: "Pre-Hover will now show *Bank booth* when you arrive at
  *Ferox Enclave*." Chat lines are display-only, which is fine.
- Learned targets are drawn the same way as manual ones and can be removed in the same way.
- Setting: `Learn targets automatically` (on / off).

## 2. Shift-right-click on an object (manual)

These entries are client-only, like Object Markers, and never sent to the server:

- `Pre-hover` (when you're at a known destination): adds the object as a target for that
  destination.
- `Pre-hover all <name>`: adds every object with the same ID within ~15 tiles as **one** target
  group. Use it for rows of bank booths or several altars. See
  [landing-area.md](landing-area.md) for why groups matter.
- `Pre-hover off`: turns the target off, as unticking it in the side panel does. Its entry then reads `Pre-hover`
  again, which turns it back on with its style.
- Where several ways in land at the same place, the entries are for the one the player came by.
- If you're not at a known destination but a transition ended less than 5 minutes ago, link the
  object to that transition's destination. Otherwise don't show the entries.

Adding a target also takes its geometry snapshot (case B in [projection.md](projection.md)).

## 3. Side panel (NavigationButton)

For overview and cleanup, not the main flow:

- Destinations listed by name, with the item or spell of their way in, or a picture of the object that starts the
  route. Object pictures are learned when the route is used. Auto-named from the clicks
  that led there: the thing clicked, its option when that says more ("Ardougne cloak 4 (Farm Teleport)"), and any menu
  pick ("Portal Nexus > Catherby"; the RuneScape font has no arrows). Its "⋯" menu renames it. The way in shows as the name's tooltip.
- Only destinations with a target show. The rest are still learned, and show once they get one.
- Per destination: its targets with wrapped names, an enable toggle, and a remove button. Rows share a picture
  column when any target has a picture. Each picture is drawn
  from the object's current model and materials. It updates when the object is seen again or changes form in the
  loaded scene. The object's map icon can stand in until a model is available.
  Its "⋯" menu (the only button on its header, to leave the narrow panel's width to the name) renames it, resets its
  landings or deletes it. Resetting and deleting require confirmation. No landing stats.
- Per target, behind a toggle: highlight colour, label on/off, label colour and label position. Each starts at
  the default, which follows the global setting and shows its value ("Default (Show)", a button in the default
  colour). The label colour and position are hidden while the label is. Stored in the target (`Style`), so it travels with the routes in the
  RuneLite profile (synced across machines like any config) and in exports.
- Import/export of everything as a JSON string on the clipboard, for sharing setups.

## 4. Global settings

- Display: `Sweet spot only` / `Sweet spot + per-tile outlines` / `Heatmap`. Default: the first.
- `Show after arrival`: how long the marker stays once the scene is visible again (default 1800 ms, 0 hides it
  right away), or until the next click. The timer starts when the scene is visible and the highlight follows
  the live clickbox as the camera moves. While the scene is hidden, the prediction uses the region shared
  by the first, midpoint and settled camera views. The prediction stays hidden when those views don't overlap.
- Minimum arrivals before predicting a destination (default 1).
- `Highlight color`, `Show labels` (on), `Label color` (white) and `Label position` (center by default, top,
  bottom, left or right): defaults for every target, each overridable per target in the panel. Built.
- A hotkey to hide temporarily.
