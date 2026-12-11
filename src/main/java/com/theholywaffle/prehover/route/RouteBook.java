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

/** Learned destinations, their landing histograms and triggers, and the targets to show there. Stored as JSON. */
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
			d.getTriggers().keySet().removeIf(RouteBook::impossibleChain);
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
		targets.removeIf(t -> t.getObjects() == null || t.getObjects().isEmpty() || !ids.contains(t.getDestinationId()));
		for (Destination d : destinations)
		{
			if (d.getLandings().isEmpty() && d.getAnchor() == null)
			{
				// A target's snapshot was taken from one of its landings.
				d.setAnchor(snapshotRef(d));
			}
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
		Destination d = destinationNear(landing);
		if (d == null)
		{
			d = new Destination();
			d.setId(nextId++);
			destinations.add(d);
		}
		d.getLandings().merge(landing.key(), 1, Integer::sum);
		d.setAnchor(null);
		evict(d);
		Destination.TriggerStats stats = d.getTriggers().computeIfAbsent(chainKey(chain),
			k -> new Destination.TriggerStats());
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

	public Destination destinationNear(Tile tile)
	{
		for (Destination d : destinations)
		{
			if (d.near(tile, MERGE_TILES))
			{
				return d;
			}
		}
		return null;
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
				if (key.equals(prefix) || key.startsWith(prefix + CHAIN_SEPARATOR))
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

	/** Where the chains starting with {@code prefix} land at {@code d}; its own landings for triggers without any. */
	private static Map<String, Integer> landings(Destination d, String prefix, String before)
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		for (Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
		{
			if (e.getKey().equals(prefix) || e.getKey().startsWith(prefix + CHAIN_SEPARATOR))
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
			new Style());
		targets.add(t);
		return t;
	}

	/** Adds a target the player picked by hand: one object or a group. */
	public Target addManual(Destination d, String name, List<ObjectSnapshot> objects)
	{
		Target t = new Target(nextId++, d.getId(), name, null, Target.Source.MANUAL, true, new ArrayList<>(objects),
			new Style());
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
		d.getTriggers().clear();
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
		String[] clicks = key.split(CHAIN_SEPARATOR);
		for (int i = 1; i < clicks.length; i++)
		{
			String[] p = clicks[i].split(":", 3);
			boolean menu = p[0].equals(ClickKey.Kind.DIALOG.name())
				// Only side-panel widgets can carry on a chain; other widgets start their own.
				|| p[0].equals(ClickKey.Kind.WIDGET.name()) && !ClickKeys.isSidePanel(Integer.parseInt(p[1]));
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
