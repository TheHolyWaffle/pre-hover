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
			d.getTriggers().keySet().removeIf(RouteBook::impossibleChain);
			d.setFirstClicks(orEmpty(d.getFirstClicks(), "first click"));
			d.setGround(orEmpty(d.getGround(), "ground height"));
			if (d.getBlocked() == null)
			{
				d.setBlocked(new LinkedHashSet<>());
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
			nextId = Math.max(nextId, t.getId() + 1);
		}
		targets.removeIf(t -> t.getObjects() == null || t.getObjects().isEmpty() || !ids.contains(t.getDestinationId()));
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

	/** Records a landing from {@code departure} and returns its destination. */
	public Destination record(List<ClickKey> chain, Tile departure, Tile landing, int tailTicks)
	{
		Destination d = destinationNear(landing);
		if (d == null)
		{
			d = resetFor(chainKey(chain));
		}
		if (d == null)
		{
			d = new Destination();
			d.setId(nextId++);
			destinations.add(d);
		}
		d.getLandings().merge(landing.key(), 1, Integer::sum);
		evict(d);
		Destination.TriggerStats stats = d.getTriggers().computeIfAbsent(chainKey(chain),
			k -> new Destination.TriggerStats());
		stats.setTailTicks((stats.getTailTicks() * stats.getCount() + tailTicks) / (stats.getCount() + 1));
		stats.setCount(stats.getCount() + 1);
		stats.setDeparture(departure == null ? null : departure.key());
		return d;
	}

	/** A destination whose landings were reset that this chain led to: it takes the next landing, keeping its targets. */
	private Destination resetFor(String chain)
	{
		for (Destination d : destinations)
		{
			if (d.getLandings().isEmpty() && d.getTriggers().containsKey(chain))
			{
				return d;
			}
		}
		return null;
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
	public Route predict(List<ClickKey> chain, int minArrivals)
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
		return new Route(best, bestTail, bestDeparture == null ? null : Tile.parse(bestDeparture));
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
		Target t = new Target(nextId++, d.getId(), name, click.getOption(), Target.Source.LEARNED, true, objects);
		targets.add(t);
		return t;
	}

	/** Adds a target the player picked by hand: one object or a group. */
	public Target addManual(Destination d, String name, List<ObjectSnapshot> objects)
	{
		Target t = new Target(nextId++, d.getId(), name, null, Target.Source.MANUAL, true, new ArrayList<>(objects));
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

	/** Forgets where arrivals landed at {@code d}, keeping its triggers and targets. */
	public void resetLandings(Destination d)
	{
		d.getLandings().clear();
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
