# Changelog

## December 30, 2026

### Fixed

- After a fairy ring, the highlight glows and the countdown ends when clicks start to work, instead
  of 3 ticks late. Pre-Hover picks this up the first time you walk off while the arrival animation
  is still playing, and does the same for any other way of travelling where that works.
- Landing no longer causes a short stutter when you have many places remembered.
- With a very large number of places remembered, places with objects you added are no longer
  forgotten before places without any.

## December 23, 2026

### New

- **Count down to the click.** The ticks left until clicks work show next to the highlight's name,
  and a white outline closes in on the highlight over the last 3. It starts once Pre-Hover has
  timed a way of travelling twice, and stays away where the timing varies. On by default: pick
  only the outline, only the number, or **Off** under **Countdown** in the settings.

### Changed

- After most teleports, the highlight now glows on the tick you land, as soon as a click works,
  instead of a tick later. Teleport to House and the ectophial are unchanged.

### Fixed

- Switching RuneLite profiles while playing no longer overwrites the new profile's places and
  objects with the old profile's.
- With a very large number of places remembered, a place you just discovered is no longer
  forgotten right away, and places you hid or muted are kept longer.

## December 18, 2026

### New

- **Hear when to click.** Turn on **Play a sound** in the new **Sound** section of the settings
  to hear a sound the moment a highlight starts to glow. Pick one of four chimes, one of the
  game's own sounds, or **Custom** for a WAV file of your own, and set its volume. It plays even
  with the game's sound effects muted. Off by default.
- Each object can have its own sound, or none, under **Style** in the side panel.

### Fixed

- With Menu Entry Swapper on, its shift-click entries for one object no longer end up among
  another object's in the right-click menu.

## December 15, 2026

### New

- **Know exactly when to click.** The highlight now glows the moment a click on it would
  actually work, so you no longer click too early during a jump, climb or landing animation and
  have it ignored. Once clicks work, the highlight grows to the object's full clickbox.
- **Highlight a tile.** Shift-right-click the ground after arriving and pick **Pre-hover** to
  highlight that spot every time you come back. Useful where you walk or stand rather than click
  an object. Tiles have no label by default.
- **Your own label text.** Type a label in a target's style in the side panel and it replaces
  the object's name in the game and in the panel. Clear it or press × to go back to the name.
- **Search the side panel.** **Shown** has a search box that finds places and objects by any word
  in their name. It also lists your most-used destinations first and marks the last one you
  arrived at.
- The highlight gets a stronger outline while your cursor is on it before you arrive, so you
  can see that you're in the right spot.

### Changed

- **New** is now called **Suggested**. The **Hidden** tab is now a folded section below the
  suggestions.
- You get one chat message per new suggestion instead of repeated ones.

### Fixed

- **Agility courses and shortcuts are tracked much more reliably**, including the Seers' Village
  rooftop course, the Troll Stronghold rocks, tightropes, gaps, walls, stiles and boulders.
  Spam-clicking, double-clicking or clicking to walk mid-obstacle no longer confuses it.
- Gaps you can jump from several spots now predict the landing for the spot you jumped from.
- **More accurate aim while the camera settles** after arriving, especially near higher ground.
  The highlight shows only the part that stays clickable while the camera moves, and is dashed
  when no part does.
- Rope ladders: the glow comes on the tick you can click, not a tick or two later.
- A lag spike far from what you clicked is no longer mistaken for a teleport.
- Highlight outlines no longer show spikes at sharp corners.
