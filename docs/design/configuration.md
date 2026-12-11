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
- `Pre-hover off`: removes the target.
- If you're not at a known destination but a transition ended less than 5 minutes ago, link the
  object to that transition's destination. Otherwise don't show the entries.

Adding a target also takes its geometry snapshot (case B in [projection.md](projection.md)).

## 3. Side panel (NavigationButton)

For overview and cleanup, not the main flow:

- Destinations listed by name (auto-named from the click that led there; not editable).
  Each shows the triggers that lead there, e.g. "Ring of dueling → Ferox Enclave" and "Ferox portal".
- Per destination: its targets with an enable toggle and a remove button, and a "Reset landings" button. No landing
  stats.
- Per target, behind a toggle: highlight colour, label on/off, label colour and label position. Each starts at
  "Default", which follows the global setting. Stored in the target (`Style`), so it travels with the routes in the
  RuneLite profile (synced across machines like any config) and in exports.
- Import/export of everything as a JSON string on the clipboard, for sharing setups.

## 4. Global settings

- Display: `Sweet spot only` / `Sweet spot + per-tile outlines` / `Heatmap`. Default: the first.
- `Show after arrival`: how long the marker stays once the scene is visible again (default 1800 ms, 0 hides it
  right away), or until the next click. Counted from when the scene shows, whether the marker is still the
  prediction (the POH's settle) or already the live clickbox. While a fade keeps the scene black it always shows. Built.
- `Aim for`: *Fast click* or *After camera settles*. Only matters for short moves (ladders,
  stairs) where the camera slides for about a second after arrival. Built.
- Minimum arrivals before predicting a destination (default 1).
- `Highlight color`, `Show labels` (on), `Label color` (white) and `Label position` (center by default, top,
  bottom, left or right): defaults for every target, each overridable per target in the panel. Built.
- A hotkey to hide temporarily.
