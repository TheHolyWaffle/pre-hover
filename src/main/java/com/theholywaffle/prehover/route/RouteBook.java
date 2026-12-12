package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.Value;

/**
 * Learned destinations, their landing histograms and triggers, and the targets to show there. Stored as JSON. Each
 * destination has one way in: two teleports to the same place are two destinations, with their own targets.
 */
public class RouteBook
{
	/** A landing this close to a destination's tiles (same plane) belongs to it. */
	static final int MERGE_TILES = 10;
	/** A trigger that led to several places predicts only when one has this share of its arrivals. */
	static final double DOMINANT_SHARE = 0.8;
	static final int MAX_DESTINATIONS = 200;
	/** Arrivals before a trigger it keeps separate landings for. */
	static final int MAX_WAYS_IN = 8;
	/** The same first object click after arriving this many times makes it a learned target. */
	public static final int LEARN_AFTER = 3;
	public static final String CHAIN_SEPARATOR = " > ";

	@Getter
	private List<Destination> destinations = new ArrayList<>();
	@Getter
	private List<Target> targets = new ArrayList<>();
	private int nextId = 1;

	@Value
	public static class Route
	{
		Destination destination;
		/** Expected ticks from the last click or step to the arrival. */
		double tailTicks;
		/** Where the player stands when the transition moves them; null when unknown. */
		Tile departure;
		/** Tile key → landings of the clicks so far, as {@link Destination.TriggerStats#landingsAfter}. */
		Map<String, Integer> landings;
	}

	/** Reads a stored or exported book and cleans it. Throws {@link IllegalArgumentException} when it isn't one. */
	public static RouteBook fromJson(Gson gson, String json)
	{
		RouteBook book;
		try
		{
			JsonElement tree = gson.fromJson(json, JsonElement.class);
			if (tree == null || !tree.isJsonObject() || !tree.getAsJsonObject().has("destinations")
				|| !tree.getAsJsonObject().has("targets"))
			{
				throw new IllegalArgumentException("not a route book");
			}
			book = gson.fromJson(tree, RouteBook.class);
		}
		catch (JsonParseException | IllegalStateException e)
		{
			throw new IllegalArgumentException(e);
		}
		book.normalise();
		return book;
	}

	/**
	 * Rejects what would break the plugin later, fills in what's optional, and drops what can't be used: chains that
	 * can't happen, targets without objects or destination.
	 */
	private void normalise()
	{
		if (destinations == null || targets == null)
		{
			throw new IllegalArgumentException("missing destinations or targets");
		}
		Set<Integer> ids = new HashSet<>();
		Set<Integer> noWayIn = new HashSet<>();
		for (Destination d : destinations)
		{
			if (d == null || !ids.add(d.getId()) || d.getLandings() == null)
			{
				throw new IllegalArgumentException("bad destination");
			}
			for (Map.Entry<String, Integer> e : d.getLandings().entrySet())
			{
				checkTile(e.getKey());
				if (e.getValue() == null || e.getValue() <= 0)
				{
					throw new IllegalArgumentException("bad landing count");
				}
			}
			d.setTriggers(orEmpty(d.getTriggers(), "trigger"));
			for (Destination.TriggerStats stats : d.getTriggers().values())
			{
				stats.setLandings(orEmpty(stats.getLandings(), "trigger landing"));
				stats.setLandingsAfter(orEmpty(stats.getLandingsAfter(), "trigger landing"));
				stats.getLandingsAfter().replaceAll((before, landings) -> orEmpty(landings, "trigger landing"));
			}
			boolean hadTriggers = !d.getTriggers().isEmpty();
			d.getTriggers().keySet().removeIf(RouteBook::impossibleChain);
			if (hadTriggers && d.getTriggers().isEmpty())
			{
				noWayIn.add(d.getId());
			}
			d.setFirstClicks(orEmpty(d.getFirstClicks(), "first click"));
			d.setGround(orEmpty(d.getGround(), "ground height"));
			if (d.getBlocked() == null)
			{
				d.setBlocked(new LinkedHashSet<>());
			}
			if (d.getAnchor() != null)
			{
				checkTile(d.getAnchor());
			}
			if (d.getName() == null || d.getName().isBlank())
			{
				d.setName("Destination " + d.getId());
			}
			nextId = Math.max(nextId, d.getId() + 1);
		}
		for (Target t : targets)
		{
			if (t == null)
			{
				throw new IllegalArgumentException("bad target");
			}
			for (ObjectSnapshot o : t.getObjects() == null ? List.<ObjectSnapshot>of() : t.getObjects())
			{
				if (o == null || o.getLocation() == null)
				{
					throw new IllegalArgumentException("bad target object");
				}
			}
			if (t.getStyle() == null)
			{
				t.setStyle(new Style());
			}
			nextId = Math.max(nextId, t.getId() + 1);
		}
		// Only ever reached by clicks that can't lead anywhere, and nothing to show there.
		noWayIn.removeIf(id -> targets.stream().anyMatch(t -> t.getDestinationId() == id));
		destinations.removeIf(d -> noWayIn.contains(d.getId()));
		targets.removeIf(t -> t.getObjects() == null || t.getObjects().isEmpty() || !ids.contains(t.getDestinationId()));
		for (Destination d : destinations)
		{
			if (d.getLandings().isEmpty() && d.getAnchor() == null)
			{
				// A target's snapshot was taken from one of its landings.
				d.setAnchor(snapshotRef(d));
			}
		}
		for (Destination d : new ArrayList<>(destinations))
		{
			splitWaysIn(d);
		}
		Set<Integer> targetIds = new HashSet<>();
		for (Target t : targets)
		{
			if (t.getId() <= 0 || !targetIds.add(t.getId()))
			{
				t.setId(nextId++);
				targetIds.add(t.getId());
			}
		}
	}

	/** Older stores kept every way into a place in one destination: gives each its own, with copies of the targets. */
	private void splitWaysIn(Destination d)
	{
		List<String> waysIn = new ArrayList<>(d.getTriggers().keySet());
		if (waysIn.size() < 2)
		{
			return;
		}
		List<Target> shown = new ArrayList<>();
		for (Target t : targets)
		{
			if (t.getDestinationId() == d.getId())
			{
				shown.add(t);
			}
		}
		Map<String, Integer> all = d.getLandings();
		for (String wayIn : waysIn.subList(1, waysIn.size()))
		{
			Destination split = new Destination();
			split.setId(nextId++);
			split.setName(describe(wayIn));
			Destination.TriggerStats stats = d.getTriggers().remove(wayIn);
			split.getTriggers().put(wayIn, stats);
			split.setLandings(new LinkedHashMap<>(stats.getLandings().isEmpty() ? all : stats.getLandings()));
			split.setGround(new LinkedHashMap<>(d.getGround()));
			split.setBlocked(new LinkedHashSet<>(d.getBlocked()));
			split.setStandIn(d.getStandIn());
			split.setAnchor(d.getAnchor());
			destinations.add(split);
			for (Target t : shown)
			{
				targets.add(new Target(nextId++, split.getId(), t.getName(), t.getOption(), t.getSource(),
					t.isEnabled(), copy(t.getObjects()), t.getStyle().copy(), t.getIcon()));
			}
		}
		Map<String, Integer> own = d.getTriggers().get(waysIn.get(0)).getLandings();
		if (!own.isEmpty())
		{
			d.setLandings(new LinkedHashMap<>(own));
		}
	}

	private static List<ObjectSnapshot> copy(List<ObjectSnapshot> objects)
	{
		List<ObjectSnapshot> out = new ArrayList<>();
		for (ObjectSnapshot o : objects)
		{
			out.add(new ObjectSnapshot(o.getObjectId(), o.getLocation(), o.getRef(),
				o.getPoints() == null ? null : o.getPoints().clone()));
		}
		return out;
	}

	/** "TAB:14286882:Cast Teleport to House > DIALOG:...:Continue#1" → "Cast Teleport to House > Continue". */
	public static String describe(String chain)
	{
		List<String> parts = new ArrayList<>();
		for (ClickKey click : clicks(chain))
		{
			String option = click.getOption();
			int pick = option.indexOf('#');
			parts.add(pick >= 0 ? option.substring(0, pick) : option);
		}
		return String.join(" > ", parts);
	}

	/** The clicks of chain key {@code chain}, as {@link #chainKey} wrote them. */
	public static List<ClickKey> clicks(String chain)
	{
		List<ClickKey> out = new ArrayList<>();
		for (String click : chain.split(CHAIN_SEPARATOR))
		{
			out.add(ClickKey.parse(click));
		}
		return out;
	}

	private String snapshotRef(Destination d)
	{
		for (Target t : targets)
		{
			if (t.getDestinationId() != d.getId())
			{
				continue;
			}
			for (ObjectSnapshot o : t.getObjects())
			{
				if (o.getRef() != null)
				{
					return o.getRef().key();
				}
			}
		}
		return null;
	}

	private static <V> Map<String, V> orEmpty(Map<String, V> map, String what)
	{
		if (map == null)
		{
			return new LinkedHashMap<>();
		}
		if (map.containsValue(null))
		{
			throw new IllegalArgumentException("bad " + what);
		}
		return map;
	}

	private static void checkTile(String key)
	{
		try
		{
			Tile.parse(key);
		}
		catch (NumberFormatException | IndexOutOfBoundsException e)
		{
			throw new IllegalArgumentException("bad tile " + key, e);
		}
	}

	public static String chainKey(List<ClickKey> chain)
	{
		StringBuilder sb = new StringBuilder();
		for (ClickKey k : chain)
		{
			if (sb.length() > 0)
			{
				sb.append(CHAIN_SEPARATOR);
			}
			sb.append(k);
		}
		return sb.toString();
	}

	/**
	 * Records a landing from {@code departure} and returns its destination. {@code before} is the chain key of the
	 * arrival before this one, or null.
	 */
	public Destination record(List<ClickKey> chain, String before, Tile departure, Tile landing, int tailTicks)
	{
		String wayIn = chainKey(chain);
		Destination d = destinationFor(chain, landing);
		if (d != null && !d.getTriggers().containsKey(wayIn) && d.wayIn() != null)
		{
			String known = d.wayIn();
			if (wayIn.startsWith(known + CHAIN_SEPARATOR))
			{
				// Its pick was missed before: now it's known.
				d.getTriggers().put(wayIn, d.getTriggers().remove(known));
			}
			else
			{
				wayIn = known;
			}
		}
		if (d == null)
		{
			d = new Destination();
			d.setId(nextId++);
			destinations.add(d);
		}
		d.getLandings().merge(landing.key(), 1, Integer::sum);
		d.setAnchor(null);
		evict(d);
		Destination.TriggerStats stats = d.getTriggers().computeIfAbsent(wayIn, k -> new Destination.TriggerStats());
		stats.setTailTicks((stats.getTailTicks() * stats.getCount() + tailTicks) / (stats.getCount() + 1));
		stats.setCount(stats.getCount() + 1);
		stats.setDeparture(departure == null ? null : departure.key());
		stats.getLandings().merge(landing.key(), 1, Integer::sum);
		if (before != null)
		{
			stats.getLandingsAfter().computeIfAbsent(before, k -> new LinkedHashMap<>())
				.merge(landing.key(), 1, Integer::sum);
			if (stats.getLandingsAfter().size() > MAX_WAYS_IN)
			{
				String fewest = stats.getLandingsAfter().entrySet().stream()
					.filter(e -> !e.getKey().equals(before))
					.min(Comparator.comparingInt(e -> Destination.count(e.getValue())))
					.get().getKey();
				stats.getLandingsAfter().remove(fewest);
			}
		}
		return d;
	}

	/**
	 * Where an arrival by {@code chain} on {@code landing} belongs: one whose way in is these clicks plus a menu or
	 * dialog pick that went unseen this time (another plugin can pick by key without a trace), the one landed on most if
	 * several; else the destination of that very way in there; else one whose way in is these clicks without their last
	 * pick, which was missed before. Null for a new one.
	 */
	public Destination destinationFor(List<ClickKey> chain, Tile landing)
	{
		String wayIn = chainKey(chain);
		Destination picked = null;
		Destination same = null;
		Destination unpicked = null;
		for (Destination near : destinationsNear(landing))
		{
			// Older stores forgot the way in on a reset.
			if (same == null && (near.getTriggers().containsKey(wayIn)
				|| near.getTriggers().isEmpty() && near.getAnchor() != null))
			{
				same = near;
			}
			for (String key : near.getTriggers().keySet())
			{
				if (pickAfter(key, wayIn) && (picked == null || near.arrivals() > picked.arrivals()))
				{
					picked = near;
				}
				if (pickAfter(wayIn, key))
				{
					unpicked = near;
				}
			}
		}
		return picked != null ? picked : same != null ? same : unpicked;
	}

	/** Whether chain key {@code clicks} starts with a pick in a menu or dialog. */
	private static boolean isMenuPick(String clicks)
	{
		return clicks.startsWith(ClickKey.Kind.PICK + ":") || clicks.startsWith(ClickKey.Kind.DIALOG + ":");
	}

	/** Whether chain {@code key} is {@code prefix} and then a pick in a menu or dialog, and nothing more. */
	private static boolean pickAfter(String key, String prefix)
	{
		if (!key.startsWith(prefix + CHAIN_SEPARATOR))
		{
			return false;
		}
		String rest = key.substring(prefix.length() + CHAIN_SEPARATOR.length());
		return !rest.contains(CHAIN_SEPARATOR) && isMenuPick(rest);
	}

	/** The destinations whose landings are around {@code tile}: one per way in. */
	public List<Destination> destinationsNear(Tile tile)
	{
		List<Destination> out = new ArrayList<>();
		for (Destination d : destinations)
		{
			if (d.near(tile, MERGE_TILES))
			{
				out.add(d);
			}
		}
		return out;
	}

	public Destination destination(int id)
	{
		for (Destination d : destinations)
		{
			if (d.getId() == id)
			{
				return d;
			}
		}
		return null;
	}

	/**
	 * Where the clicks so far lead: chains recorded with this one as their start count. Null until the chain has led
	 * somewhere at least {@code minArrivals} times and one destination dominates.
	 */
	public Route predict(List<ClickKey> chain, String before, int minArrivals)
	{
		if (chain.isEmpty())
		{
			return null;
		}
		String prefix = chainKey(chain);
		Destination best = null;
		int bestCount = 0;
		double bestTail = 0;
		String bestDeparture = null;
		int total = 0;
		for (Destination d : destinations)
		{
			if (d.getLandings().isEmpty())
			{
				// Reset: nothing to draw until it's landed on again.
				continue;
			}
			int count = 0;
			double tail = 0;
			String departure = null;
			int departureCount = 0;
			for (java.util.Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
			{
				String key = e.getKey();
				if (leadsOn(key, prefix))
				{
					count += e.getValue().getCount();
					tail += e.getValue().getTailTicks() * e.getValue().getCount();
					if (e.getValue().getDeparture() != null && e.getValue().getCount() > departureCount)
					{
						departure = e.getValue().getDeparture();
						departureCount = e.getValue().getCount();
					}
				}
			}
			total += count;
			if (count > bestCount)
			{
				best = d;
				bestCount = count;
				bestTail = tail / count;
				bestDeparture = departure;
			}
		}
		if (best == null || total < minArrivals || bestCount < DOMINANT_SHARE * total)
		{
			return null;
		}
		return new Route(best, bestTail, bestDeparture == null ? null : Tile.parse(bestDeparture),
			landings(best, prefix, before));
	}

	/**
	 * Whether chain {@code key} is the clicks so far, or goes on from them without a pick in a menu or dialog: before
	 * the pick, any entry may be next, recorded or not.
	 */
	private static boolean leadsOn(String key, String prefix)
	{
		if (key.equals(prefix))
		{
			return true;
		}
		if (!key.startsWith(prefix + CHAIN_SEPARATOR))
		{
			return false;
		}
		String next = key.substring(prefix.length() + CHAIN_SEPARATOR.length());
		return !isMenuPick(next);
	}

	/** Where the chains starting with {@code prefix} land at {@code d}; its own landings for triggers without any. */
	private static Map<String, Integer> landings(Destination d, String prefix, String before)
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		for (Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
		{
			if (leadsOn(e.getKey(), prefix))
			{
				e.getValue().landingsAfter(before).forEach((tile, n) -> out.merge(tile, n, Integer::sum));
			}
		}
		return out.isEmpty() ? new LinkedHashMap<>(d.getLandings()) : out;
	}

	public List<Target> targetsAt(Destination d)
	{
		List<Target> out = new ArrayList<>();
		for (Target t : targets)
		{
			if (t.getDestinationId() == d.getId() && t.isEnabled())
			{
				out.add(t);
			}
		}
		return out;
	}

	/**
	 * Counts the first object click after arriving at {@code d}. Returns the new target once the same one has been
	 * clicked first {@link #LEARN_AFTER} times, else null. Its snapshot is still to be taken. {@code objectId} is the
	 * ID the scene knows the clicked object by, which for a multiloc isn't the click's.
	 */
	public Target firstClick(Destination d, ClickKey click, int objectId, String name)
	{
		String key = click + "|" + name;
		int n = d.getFirstClicks().merge(key, 1, Integer::sum);
		if (n < LEARN_AFTER || targetWith(d, objectId, click.getLocation()) != null)
		{
			return null;
		}
		d.getFirstClicks().remove(key);
		List<ObjectSnapshot> objects = new ArrayList<>();
		objects.add(new ObjectSnapshot(objectId, click.getLocation()));
		Target t = new Target(nextId++, d.getId(), name, click.getOption(), Target.Source.LEARNED, true, objects,
			new Style(), null);
		targets.add(t);
		return t;
	}

	/** Adds a target the player picked by hand: one object or a group. */
	public Target addManual(Destination d, String name, List<ObjectSnapshot> objects)
	{
		Target t = new Target(nextId++, d.getId(), name, null, Target.Source.MANUAL, true, new ArrayList<>(objects),
			new Style(), null);
		targets.add(t);
		return t;
	}

	/** The target at {@code d} that includes the object, or null. */
	public Target targetWith(Destination d, int objectId, Tile location)
	{
		for (Target t : targets)
		{
			if (t.getDestinationId() == d.getId() && t.contains(objectId, location))
			{
				return t;
			}
		}
		return null;
	}

	public void remove(Target target)
	{
		targets.remove(target);
	}

	public Target target(int id)
	{
		for (Target t : targets)
		{
			if (t.getId() == id)
			{
				return t;
			}
		}
		return null;
	}

	/**
	 * Forgets how and where arrivals came to {@code d}, keeping its targets. It stays where it was, so the next landing
	 * there finds it again.
	 */
	public void resetLandings(Destination d)
	{
		Tile at = d.mostLanded();
		if (at != null)
		{
			d.setAnchor(at.key());
		}
		d.getLandings().clear();
		d.getTriggers().replaceAll((wayIn, stats) -> new Destination.TriggerStats());
		d.setStandIn(null);
		d.getGround().clear();
		d.getBlocked().clear();
	}

	/** Removes {@code d} and its targets. */
	public void forget(Destination d)
	{
		destinations.remove(d);
		targets.removeIf(t -> t.getDestinationId() == d.getId());
	}

	private static boolean impossibleChain(String key)
	{
		List<ClickKey> clicks;
		try
		{
			clicks = clicks(key);
		}
		catch (IllegalArgumentException | IndexOutOfBoundsException e)
		{
			return true;
		}
		for (ClickKey click : clicks)
		{
			// Item-on-object clicks were once stored under their scene coordinate, which no widget ID is that low.
			if (click.getKind() == ClickKey.Kind.WIDGET && click.getId() < 1 << 16)
			{
				return true;
			}
		}
		for (ClickKey click : clicks.subList(1, clicks.size()))
		{
			boolean menu = !click.isRoot()
				// Only side-panel widgets can carry on a chain; other widgets start their own.
				|| click.getKind() == ClickKey.Kind.WIDGET && !ClickKeys.isSidePanel(click.getId());
			if (!menu)
			{
				return true;
			}
		}
		return false;
	}

	/** Drops the destinations with the fewest arrivals over the cap, with their targets. */
	private void evict(Destination keep)
	{
		if (destinations.size() <= MAX_DESTINATIONS)
		{
			return;
		}
		List<Destination> sorted = new ArrayList<>(destinations);
		sorted.remove(keep);
		sorted.sort(Comparator.comparingInt(Destination::arrivals));
		forget(sorted.get(0));
	}
}
