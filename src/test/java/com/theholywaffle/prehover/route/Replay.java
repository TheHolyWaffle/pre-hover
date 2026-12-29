package com.theholywaffle.prehover.route;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import com.theholywaffle.prehover.landing.Walkable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.MenuAction;

/**
 * Feeds a recorded fixture through a {@link TransitionTracker} and a {@link RouteLearner}, as the plugin would: the
 * arrivals, where they're recorded, and where the clicks so far lead after each click and tick.
 */
final class Replay implements TransitionTracker.Listener
{
	final List<Arrival> arrived = new ArrayList<>();
	/** The tick each of {@link #arrived} was clicked on. */
	final List<Integer> clickedOn = new ArrayList<>();
	final List<Arrival> landed = new ArrayList<>();
	/** Where each landing was recorded, as {@link #landed}. */
	final List<Destination> recorded = new ArrayList<>();
	/** The tick each of {@link #landed} was reported on. */
	final List<Integer> landedOn = new ArrayList<>();
	final TransitionTracker tracker = new TransitionTracker(this);
	final RouteBook book;
	final RouteLearner learner;
	/** Tick → the destination predicted after it, or null; and after the last click labelled with it. */
	final Map<Integer, Destination> predictedAfterTick = new LinkedHashMap<>();
	final Map<Integer, Destination> predictedAfterClick = new LinkedHashMap<>();
	/** As {@link #predictedAfterTick} and {@link #predictedAfterClick}: {@link RouteLearner#expectedFreeTick}. */
	final Map<Integer, Integer> expectedAfterTick = new LinkedHashMap<>();
	final Map<Integer, Integer> expectedAfterClick = new LinkedHashMap<>();
	/** The last one predicted, kept until the player is free, as the plugin does. */
	private Destination heading;
	/** Plane → the fixture's collision map; empty in one without. */
	private final Map<Integer, CollisionMap> collision = new HashMap<>();
	private Tile key;
	private int now;

	Replay()
	{
		this(new RouteBook());
	}

	private Replay(RouteBook book)
	{
		this.book = book;
		learner = new RouteLearner(tracker, book);
	}
	/** {@link TransitionTracker#isSettlingAfterLoad()} as each arrival and landing was reported. */
	final List<Boolean> settlingOnArrival = new ArrayList<>();
	final List<Boolean> settlingOnLanding = new ArrayList<>();
	/** Each tick the game took clicks again after an arrival, in the order they were known. */
	final List<Integer> freedOn = new ArrayList<>();

	@Override
	public void arrived(Arrival arrival)
	{
		learner.arrived(arrival);
		arrived.add(arrival);
		clickedOn.add(tracker.getArrivalProgress().getClickTick());
		settlingOnArrival.add(tracker.isSettlingAfterLoad());
	}

	@Override
	public void landed(Arrival arrival)
	{
		recorded.add(learner.landed(arrival));
		landed.add(arrival);
		landedOn.add(now);
		settlingOnLanding.add(tracker.isSettlingAfterLoad());
	}

	/** The ticks the transitions moved the player on. */
	List<Integer> arrivalTicks()
	{
		return arrived.stream().map(Arrival::getTick).collect(Collectors.toList());
	}

	static Replay of(String fixture) throws Exception
	{
		return of(new RouteBook(), fixture);
	}

	/** Replays {@code fixture} into {@code book}, which may hold routes learned before. */
	static Replay of(RouteBook book, String fixture) throws Exception
	{
		return of(book, Fixtures.json(fixture));
	}

	/** Replays a fixture already read, which a test may have changed. */
	static Replay of(RouteBook book, JsonObject root)
	{
		Replay r = new Replay(book);
		if (root.has("collision"))
		{
			r.readCollision(root.getAsJsonObject("collision"));
		}
		int tick = 0;
		boolean spotAnim = false;
		Tile world = null;
		for (JsonElement el : root.getAsJsonArray("events"))
		{
			JsonObject e = el.getAsJsonObject();
			switch (e.get("type").getAsString())
			{
				case "tick":
					tick = e.get("tick").getAsInt();
					world = tile(e.getAsJsonArray("world"));
					r.key = tile(e.getAsJsonArray("key"));
					r.now = tick;
					r.tracker.tick(tick, world, r.key, signals(e));
					r.learner.ticked();
					r.predictedAfterTick.put(tick, r.predicted());
					r.expectedAfterTick.put(tick, r.expected(tick));
					// Set on this tick, or a tick back by a click that walked the player off.
					int free = r.tracker.getFreeTick();
					if (free >= 0 && (r.freedOn.isEmpty() || r.freedOn.get(r.freedOn.size() - 1) != free))
					{
						r.freedOn.add(free);
					}
					break;
				case "pick":
					r.pick(new ClickKey(ClickKey.Kind.PICK, e.get("group").getAsInt(), e.get("option").getAsString(), null),
						e.get("tick").getAsInt());
					break;
				case "menu":
					r.learner.menuShown(e.get("opened").getAsInt());
					break;
				case "widgetLoaded":
					r.tracker.interfaceOpened(e.get("group").getAsInt(), e.get("tick").getAsInt());
					break;
				case "widgetClosed":
					r.tracker.interfaceClosed(e.get("group").getAsInt());
					break;
				case "click":
					r.click(e, e.has("tick") ? e.get("tick").getAsInt() : tick, world);
					break;
				case "anim":
					// Animations come before the next GameTick, so they belong to the tick after the last one seen.
					if (e.get("id").getAsInt() == -1)
					{
						r.tracker.animationEnded(tick + 1);
					}
					else
					{
						r.tracker.animationStarted(tick + 1, spotAnim, e.get("id").getAsInt());
					}
					break;
				case "spotAnim":
					spotAnim = e.getAsJsonArray("ids").size() > 0;
					r.tracker.spotAnimChanged(spotAnim);
					break;
				case "loading":
					r.tracker.loading();
					break;
				default:
					throw new IllegalArgumentException(e.toString());
			}
		}
		return r;
	}

	private void pick(ClickKey key, int tick)
	{
		List<ClickKey> pending = tracker.getPending();
		if (!pending.isEmpty() && key.equals(pending.get(pending.size() - 1)))
		{
			return;
		}
		learner.clicked(key);
		tracker.click(key, tick);
		predictedAfterClick.put(tick, predicted());
		expectedAfterClick.put(tick, expected(tick - 1));
	}

	private Destination predicted()
	{
		RouteBook.Route route = learner.predict(1, key);
		return route == null ? null : route.getDestination();
	}

	private void click(JsonObject e, int tick, Tile world)
	{
		clickKey(e, tick, world);
		predictedAfterClick.put(tick, predicted());
		expectedAfterClick.put(tick, expected(tick - 1));
	}

	private int expected(int now)
	{
		if (!tracker.holdsPlayer())
		{
			heading = predicted();
		}
		return heading == null ? -1 : learner.expectedFreeTick(heading, now, false, this::walkTicks);
	}

	/** Every fixture with a map was recorded running, with energy to spare. */
	private int walkTicks(Collection<String> tiles)
	{
		CollisionMap map = collision.get(key.getPlane());
		if (map == null)
		{
			return -1;
		}
		List<int[]> to = new ArrayList<>();
		for (String tile : tiles)
		{
			Tile t = Tile.parse(tile);
			if (t.getPlane() == key.getPlane())
			{
				to.add(new int[]{t.getX() - map.x, t.getY() - map.y});
			}
		}
		int steps = Walkable.steps(map.flags, key.getX() - map.x, key.getY() - map.y, to);
		return steps < 0 ? -1 : Walkable.ticks(steps, Integer.MAX_VALUE);
	}

	/** Flags by [x][y] from the tile (x, y) on. */
	private static final class CollisionMap
	{
		private int x;
		private int y;
		private int[][] flags;
	}

	private void readCollision(JsonObject root)
	{
		JsonObject symbols = root.getAsJsonObject("flags");
		for (JsonElement el : root.getAsJsonArray("maps"))
		{
			JsonObject m = el.getAsJsonObject();
			CollisionMap map = new CollisionMap();
			map.x = m.get("x").getAsInt();
			map.y = m.get("y").getAsInt();
			JsonArray columns = m.getAsJsonArray("columns");
			map.flags = new int[columns.size()][];
			for (int x = 0; x < columns.size(); x++)
			{
				map.flags[x] = columns.get(x).getAsString().chars()
					.map(c -> symbols.get(String.valueOf((char) c)).getAsInt()).toArray();
			}
			collision.put(m.get("plane").getAsInt(), map);
		}
	}

	private void clickKey(JsonObject e, int tick, Tile world)
	{
		MenuAction action = MenuAction.valueOf(e.get("action").getAsString());
		int param0 = e.get("param0").getAsInt();
		int param1 = e.get("param1").getAsInt();
		switch (ClickKeys.effect(action, param1, e.get("option").getAsString()))
		{
			case RESET:
				learner.clicked(null);
				tracker.click(null, tick);
				break;
			case KEY:
				// Fixtures before 2026-12-14 have scene coordinates only; they identify the object within one fixture.
				Tile location = e.has("location") ? tile(e.getAsJsonArray("location"))
					: new Tile(param0, param1, world == null ? 0 : world.getPlane());
				ClickKey key = ClickKeys.key(action, e.get("id").getAsInt(), e.get("itemId").getAsInt(),
					e.get("option").getAsString(), e.get("target").getAsString(), param0, param1, location,
					e.has("npcId") ? e.get("npcId").getAsInt() : -1);
				if (e.has("pick") && key.continuesChain())
				{
					// The same as picking it by key, as the plugin keys it.
					key = new ClickKey(ClickKey.Kind.PICK, param1 >>> 16, e.get("pick").getAsString(), null);
				}
				learner.clicked(key);
				tracker.click(key, tick);
				break;
			default:
				break;
		}
	}

	/** Recorded since 2026-12-14; older fixtures have neither field, nor the walk flag. */
	private static TickSignals signals(JsonObject tick)
	{
		boolean walkable = !tick.has("walkable") || tick.get("walkable").getAsBoolean();
		// Recorded since 2026-12-29.
		Tile destination = tick.has("dest") ? tile(tick.getAsJsonArray("dest")) : null;
		if (!tick.has("drawn"))
		{
			return new TickSignals(walkable, true, destination);
		}
		JsonArray drawn = tick.getAsJsonArray("drawn");
		return TickSignals.drawn(walkable, drawn.get(0).getAsInt(), drawn.get(1).getAsInt(), destination);
	}

	private static Tile tile(JsonArray a)
	{
		return new Tile(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
	}
}
