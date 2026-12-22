# Pre-Hover

See where to click before a teleport finishes.

![Pre-Hover on a nature rune trip: the ladder, ruins, altar and bank chest are highlighted during each teleport and climb, and clicked the moment the scene appears](https://raw.githubusercontent.com/TheHolyWaffle/pre-hover/main/docs/demo.webp)

While a teleport, loading screen or fade is still playing, Pre-Hover highlights where the
objects you usually click first will be once you arrive. Move your cursor there during the
transition and click as soon as the scene appears.

It works with spells, jewellery, cape teleports, portals, the Portal Nexus, spirit trees,
fairy rings, ladders, stairs, doors and agility shortcuts. It only draws: it never moves your
mouse or clicks for you.

## How it works

- **It learns as you play.** Each teleport or transition is remembered by where it took you.
  When you click the same object first after arriving there 3 times, Pre-Hover suggests it.
- **Add suggestions** under **Suggested** in the Pre-Hover side panel. A chat message tells you when
  there's one.
- **Or add an object yourself**: shift-right-click it after arriving and pick **Pre-hover**.
  **Pre-hover all** adds every copy nearby, such as a row of bank booths. Shift-right-click the
  ground to highlight a tile instead.
- From then on, the object is highlighted from the moment you teleport there. Random landing
  spots get the screen spot that hits the object from most of them.
- **The highlight glows once a click on it would work.** Until then the game would ignore the
  click, for example while a climb or landing animation is still playing. Turn on **Play a sound**
  in the settings to hear a chime, a game sound or a WAV of your own at that moment too.
- **It counts down to that moment.** The ticks left show next to its name, and an outline closes in
  on the highlight over the last 3. It needs to have timed a way of travelling twice first. Pick
  one of the two, or neither, under **Countdown** in the settings.

## Side panel

- **Shown**: your objects per destination, with a search box to find one quickly. Turn them on or off, and give each its own colour,
  label text and sound.
- **Suggested**: suggestions to add, hide or dismiss. Below them, a folded **Hidden** section
  lists objects and places you never want suggested again.
- **Sets**: group objects ("Bossing", "Skilling") and switch them on and off together.

## Good to know

- A destination needs to be visited once before Pre-Hover can predict it.
- Inside your house, rebuilding a room removes the targets in it. Add them again.
- Teleports that reset your camera, and instances other than your house (raids, minigames),
  aren't supported yet.

See [CHANGELOG.md](https://github.com/TheHolyWaffle/pre-hover/blob/main/CHANGELOG.md) for what changed in each update.
