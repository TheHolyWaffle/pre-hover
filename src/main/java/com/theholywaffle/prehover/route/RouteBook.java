package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Collections;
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
	private static final String CHAIN_SEPARATOR = " > ";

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
		book.check();
		book.clean();
		return book;
	}

	/** Rejects what would break the plugin later; fills in collections an older store left out. */
	private void check()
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
			if (d.getTriggers() == null)
			{
				d.setTriggers(new LinkedHashMap<>());
			}
			if (d.getTriggers().containsValue(null))
			{
				throw new IllegalArgumentException("bad trigger");
			}
			if (d.getFirstClicks() == null)
			{
				d.setFirstClicks(new LinkedHashMap<>());
			}
			if (d.getGround() == null)
			{
				d.setGround(new LinkedHashMap<>());
			}
			if (d.getGround().containsValue(null))
			{
				throw new IllegalArgumentException("bad ground height");
			}
			if (d.getBlocked() == null)
			{
				d.setBlocked(new LinkedHashSet<>());
			}
		}
		for (Target t : targets)
		{
			if (t == null)
			{
				throw new IllegalArgumentException("bad target");
			}
			if (t.getObjects() == null)
			{
				continue;
			}
			for (ObjectSnapshot o : t.getObjects())
			{
				if (o == null || o.getLocation() == null)
				{
					throw new IllegalArgumentException("bad target object");
				}
			}
		}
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
	 * clicked first {@link #LEARN_AFTER} times, else null. Its snapshot is still to be taken.
	 */
	public Target firstClick(Destination d, ClickKey click, String name)
	{
		String key = click + "|" + name;
		int n = d.getFirstClicks().merge(key, 1, Integer::sum);
		if (n < LEARN_AFTER || targetWith(d, click.getId(), click.getLocation()) != null)
		{
			return null;
		}
		d.getFirstClicks().remove(key);
		List<ObjectSnapshot> objects = new ArrayList<>();
		objects.add(new ObjectSnapshot(click.getId(), click.getLocation()));
		Target t = new Target(d.getId(), name, click.getOption(), Target.Source.LEARNED, true, objects);
		targets.add(t);
		return t;
	}

	/** Adds a target the player picked by hand: one object or a group. */
	public Target addManual(Destination d, String name, List<ObjectSnapshot> objects)
	{
		Target t = new Target(d.getId(), name, null, Target.Source.MANUAL, true, new ArrayList<>(objects));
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

	/** The target here that stands for {@code copy}, a copy of one taken earlier, or null when it's gone. */
	public Target find(Target copy)
	{
		for (Target t : targets)
		{
			if (t.getDestinationId() == copy.getDestinationId() && t.sameObjects(copy))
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

	/** Drops what an older or damaged store can't use. */
	public void clean()
	{
		// Chains recorded before spells, worn items, objects and NPCs always started their own chain.
		for (Destination d : destinations)
		{
			d.getTriggers().keySet().removeIf(RouteBook::impossibleChain);
		}
		targets.removeIf(t -> t.getObjects() == null || t.getObjects().isEmpty() || destination(t.getDestinationId()) == null);
		for (Destination d : destinations)
		{
			nextId = Math.max(nextId, d.getId() + 1);
			if (d.getName() == null || d.getName().isBlank())
			{
				d.setName("Destination " + d.getId());
			}
		}
	}

	private static boolean impossibleChain(String key)
	{
		String[] clicks = key.split(CHAIN_SEPARATOR);
		for (int i = 1; i < clicks.length; i++)
		{
			String[] p = clicks[i].split(":", 3);
			boolean menu = p[0].equals(ClickKey.Kind.DIALOG.name())
				// Side-panel widgets were recorded as WIDGET before they were told apart.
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
		Destination drop = sorted.get(0);
		destinations.remove(drop);
		targets.removeIf(t -> t.getDestinationId() == drop.getId());
	}

	public List<Destination> destinationsView()
	{
		return Collections.unmodifiableList(destinations);
	}
}
