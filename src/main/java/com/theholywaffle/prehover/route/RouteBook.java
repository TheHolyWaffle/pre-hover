package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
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
	/** Well under the 256 KiB RuneLite's profile sync takes in one value. */
	static final int MAX_STORED_CHARS = 160_000;
	/** Arrivals before a trigger it keeps separate landings for. */
	static final int MAX_WAYS_IN = 8;
	/** The same first object click after this many of a destination's last {@link #LEARN_WINDOW} arrivals is suggested. */
	public static final int LEARN_AFTER = 3;
	static final int LEARN_WINDOW = 20;
	/** A suggestion left alone for this many arrivals at its destination, or this long, is dropped. */
	static final int SUGGESTION_ARRIVALS = 10;
	static final long SUGGESTION_MS = 14L * 24 * 60 * 60 * 1000;
	public static final String CHAIN_SEPARATOR = " > ";

	@Getter
	private List<Destination> destinations = new ArrayList<>();
	@Getter
	private List<Target> targets = new ArrayList<>();
	@Getter
	private List<TargetSet> sets = new ArrayList<>();
	private int nextId = 1;
	/**
	 * Player animations that don't hold the player after an arrival, though they play on: a click walked them off while
	 * one played (a fairy ring's arrival, 3266). The tracker takes clicks to work through them.
	 */
	@JsonAdapter(IdsOrEmpty.class)
	private Set<Integer> freeingAnimations = new TreeSet<>();
	/** Where the player landed last: it can still get a target, so it's kept however big the book is. */
	private transient Destination lastRecorded;

	@Value
	public static class Route
	{
		Destination destination;
		/** Expected ticks from the last click or step to the arrival. */
		double tailTicks;
		/** Expected ticks from the arrival to the transition's last move of the player; null when not measured. */
		Double moveTicks;
		/** Where the player stands when the transition moves them; null when unknown. */
		Tile departure;
		/** Tile key → landings of the clicks so far, as {@link Destination.TriggerStats#landingsAfter}. */
		Map<String, Integer> landings;
	}

	/** The book as it's stored, at one moment: later changes to the book don't show in it. For any thread. */
	@Value
	public static class Copy
	{
		JsonObject tree;
		/** The ID of {@link RouteBook#lastRecorded}; null without one. */
		Integer lastRecorded;

		/** A book of its own. */
		public RouteBook read(Gson gson)
		{
			RouteBook book = gson.fromJson(tree, RouteBook.class);
			book.lastRecorded = lastRecorded == null ? null : book.destination(lastRecorded);
			return book;
		}

		/** As {@link RouteBook#toJson(Gson)}. What's forgotten to make it fit stays in the book it's a copy of. */
		public String toJson(Gson gson)
		{
			String json = gson.toJson(tree);
			return json.length() <= MAX_STORED_CHARS ? json : read(gson).toJson(gson);
		}
	}

	/**
	 * Reads the ids it can and drops the rest: they're learned again, and shouldn't cost the player their routes. Writes
	 * them as a list: Gson writes a set with only a deserializer on its field as an empty object.
	 */
	static class IdsOrEmpty implements JsonSerializer<Set<Integer>>, JsonDeserializer<Set<Integer>>
	{
		@Override
		public JsonElement serialize(Set<Integer> ids, Type type, JsonSerializationContext context)
		{
			JsonArray out = new JsonArray();
			ids.forEach(out::add);
			return out;
		}

		@Override
		public Set<Integer> deserialize(JsonElement json, Type type, JsonDeserializationContext context)
		{
			Set<Integer> ids = new TreeSet<>();
			if (json.isJsonArray())
			{
				for (JsonElement id : json.getAsJsonArray())
				{
					if (id.isJsonPrimitive() && id.getAsJsonPrimitive().isNumber())
					{
						ids.add(id.getAsInt());
					}
				}
			}
			return ids;
		}
	}

	/** Whether animation {@code id} lets the player go after an arrival: see {@link #freeingAnimations}. */
	public boolean freesPlayer(int id)
	{
		return freeingAnimations.contains(id);
	}

	/** Remembers that animation {@code id} lets the player go; returns whether that's new, which needs storing. */
	public boolean addFreeingAnimation(int id)
	{
		return freeingAnimations.add(id);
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
				stats.setLandingsFrom(orEmpty(stats.getLandingsFrom(), "trigger landing"));
				stats.getLandingsFrom().replaceAll((start, landings) -> orEmpty(landings, "trigger landing"));
				if (stats.getFreeTicks() != null)
				{
					stats.getFreeTicks().normalise();
				}
			}
			boolean hadTriggers = !d.getTriggers().isEmpty();
			d.getTriggers().keySet().removeIf(RouteBook::impossibleChain);
			canonicalise(d);
			if (hadTriggers && d.getTriggers().isEmpty())
			{
				noWayIn.add(d.getId());
			}
			if (d.getFirstClickArrivals() == null)
			{
				d.setFirstClickArrivals(new LinkedHashMap<>());
			}
			d.getFirstClickArrivals().values().removeIf(arrivals -> arrivals == null);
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
			if (t.getState() == null)
			{
				t.setState(Target.State.ON);
			}
			if (t.getSets() == null)
			{
				t.setSets(new LinkedHashSet<>());
			}
			nextId = Math.max(nextId, t.getId() + 1);
		}
		if (sets == null)
		{
			sets = new ArrayList<>();
		}
		freeingAnimations = freeingAnimations == null ? new TreeSet<>() : freeingAnimations;
		sets.removeIf(s -> s == null || s.getName() == null);
		Set<Integer> setIds = new HashSet<>();
		for (TargetSet s : sets)
		{
			setIds.add(s.getId());
			nextId = Math.max(nextId, s.getId() + 1);
		}
		for (Target t : targets)
		{
			t.getSets().retainAll(setIds);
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
		mergeSameWaysIn();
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
		// The same clicks with or without an optional pick are one way in (see record).
		String first = waysIn.isEmpty() ? null : waysIn.get(0);
		waysIn.removeIf(w -> !w.equals(first) && (pickAfter(w, first) || pickAfter(first, w) || sameRing(w, first)));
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
			split.setFreeFocus(d.getFreeFocus());
			split.setAnchor(d.getAnchor());
			destinations.add(split);
			for (Target t : shown)
			{
				Target c = new Target(nextId++, split.getId(), t.getName(), t.getOption(), t.getSource(), t.getState(),
					copy(t.getObjects()));
				c.setStyle(t.getStyle().copy());
				c.setIcon(t.getIcon());
				c.setSets(new LinkedHashSet<>(t.getSets()));
				targets.add(c);
			}
		}
		Map<String, Integer> own = d.getTriggers().get(waysIn.get(0)).getLandings();
		if (!own.isEmpty())
		{
			d.setLandings(new LinkedHashMap<>(own));
		}
	}

	/** Rewrites {@code d}'s chain keys as {@link #chainKey} writes them now, joining any that became the same. */
	private static void canonicalise(Destination d)
	{
		Map<String, Destination.TriggerStats> triggers = new LinkedHashMap<>();
		for (Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
		{
			Destination.TriggerStats stats = e.getValue();
			Map<String, Map<String, Integer>> after = new LinkedHashMap<>();
			stats.getLandingsAfter().forEach((before, landings) -> after.merge(canonicalKey(before), landings,
				RouteBook::sum));
			stats.setLandingsAfter(after);
			triggers.merge(canonicalKey(e.getKey()), stats, RouteBook::merge);
		}
		d.setTriggers(triggers);
	}

	private static String canonicalKey(String chain)
	{
		return chainKey(clicks(chain));
	}

	/** Joins destinations reached the same way that land in the same place (a fairy ring's code from any click). */
	private void mergeSameWaysIn()
	{
		for (Destination d : new ArrayList<>(destinations))
		{
			if (!destinations.contains(d) || d.getTriggers().size() != 1)
			{
				continue;
			}
			String wayIn = d.wayIn();
			if (ClickKeys.fairyRingCode(clicks(wayIn)) == null)
			{
				continue;
			}
			for (Destination other : new ArrayList<>(destinations))
			{
				if (other == d || other.getTriggers().size() != 1 || !landsNear(d, other))
				{
					continue;
				}
				if (ringWithoutCode(other.wayIn(), wayIn))
				{
					merge(d, other);
				}
				else if (other.wayIn().equals(wayIn))
				{
					Destination keep = targetsOf(other).size() > targetsOf(d).size() ? other : d;
					merge(keep, keep == d ? other : d);
					if (keep != d)
					{
						break;
					}
				}
			}
		}
	}

	private static boolean landsNear(Destination a, Destination b)
	{
		return b.getLandings().keySet().stream().anyMatch(t -> a.near(Tile.parse(t), MERGE_TILES));
	}

	/** Moves everything of {@code gone} into {@code keep}. */
	private void merge(Destination keep, Destination gone)
	{
		gone.getLandings().forEach((t, n) -> keep.getLandings().merge(t, n, Integer::sum));
		gone.getTriggers().forEach((k, stats) -> keep.getTriggers().merge(k, stats, RouteBook::merge));
		gone.getFirstClickArrivals().forEach((click, arrivals) -> keep.getFirstClickArrivals().putIfAbsent(click,
			arrivals));
		gone.getGround().forEach(keep.getGround()::putIfAbsent);
		keep.getBlocked().addAll(gone.getBlocked());
		if (keep.getStandIn() == null)
		{
			keep.setStandIn(gone.getStandIn());
		}
		if (keep.getFreeFocus() == null)
		{
			keep.setFreeFocus(gone.getFreeFocus());
		}
		for (Target t : targets)
		{
			if (t.getDestinationId() == gone.getId())
			{
				t.setDestinationId(keep.getId());
			}
		}
		destinations.remove(gone);
	}

	/** The mean of {@code a} over {@code na} arrivals and {@code b} over {@code nb}; a null side wasn't measured. */
	private static Double mean(Double a, int na, Double b, int nb)
	{
		if (a == null || b == null)
		{
			return a == null ? b : a;
		}
		return na + nb == 0 ? 0 : (a * na + b * nb) / (na + nb);
	}

	private static Destination.TriggerStats merge(Destination.TriggerStats a, Destination.TriggerStats b)
	{
		Destination.TriggerStats out = new Destination.TriggerStats();
		int count = a.getCount() + b.getCount();
		out.setCount(count);
		out.setTailTicks(mean(a.getTailTicks(), a.getCount(), b.getTailTicks(), b.getCount()));
		out.setMoveTicks(mean(a.getMoveTicks(), a.getCount(), b.getMoveTicks(), b.getCount()));
		out.setDeparture(b.getCount() > a.getCount() && b.getDeparture() != null ? b.getDeparture()
			: a.getDeparture() != null ? a.getDeparture() : b.getDeparture());
		out.setLandings(sum(a.getLandings(), b.getLandings()));
		out.setMenuShown(a.isMenuShown() || b.isMenuShown());
		Map<String, Map<String, Integer>> after = new LinkedHashMap<>(a.getLandingsAfter());
		b.getLandingsAfter().forEach((before, landings) -> after.merge(before, landings, RouteBook::sum));
		Map<String, Map<String, Integer>> from = new LinkedHashMap<>(a.getLandingsFrom());
		b.getLandingsFrom().forEach((start, landings) -> from.merge(start, landings, RouteBook::sum));
		out.setLandingsFrom(from);
		out.setLandingsAfter(after);
		out.setFreeTicks(a.getFreeTicks() == null ? b.getFreeTicks() : a.getFreeTicks());
		if (a.getFreeTicks() != null && b.getFreeTicks() != null)
		{
			out.getFreeTicks().addAll(b.getFreeTicks());
		}
		return out;
	}

	static <K> Map<K, Integer> sum(Map<K, Integer> a, Map<K, Integer> b)
	{
		Map<K, Integer> out = new LinkedHashMap<>(a);
		b.forEach((t, n) -> out.merge(t, n, Integer::sum));
		return out;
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
		if (!Tile.isKey(key))
		{
			throw new IllegalArgumentException("bad tile " + key);
		}
	}

	public static String chainKey(List<ClickKey> chain)
	{
		StringBuilder sb = new StringBuilder();
		for (ClickKey k : ClickKeys.canonical(chain))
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
		return record(chain, before, departure, landing, tailTicks, null, true);
	}

	/**
	 * As {@link #record(List, String, Tile, Tile, int)}, with the arrival's {@link Arrival#getMoveTicks()} (null:
	 * not measured). Without {@code menuShown} the clicks are the whole way in, so a pick recorded after them elsewhere
	 * was optional (a warning's "Cast teleport anyway"), not missed.
	 */
	public Destination record(List<ClickKey> chain, String before, Tile departure, Tile landing, int tailTicks,
		Integer moveTicks, boolean menuShown)
	{
		String wayIn = chainKey(chain);
		Destination d = destinationFor(chain, landing);
		if (d != null && !d.getTriggers().containsKey(wayIn) && d.wayIn() != null)
		{
			String known = d.wayIn();
			boolean picksKnown = wayIn.startsWith(known + CHAIN_SEPARATOR);
			if (picksKnown && d.getTriggers().get(known).isMenuShown())
			{
				// Its pick was missed before: now it's known. Without a menu then, the pick is optional (a
				// warning), and both ways in stay.
				Destination.TriggerStats missed = d.getTriggers().remove(known);
				if (missed.getFreeTicks() != null)
				{
					missed.getFreeTicks().forgetStart();
				}
				d.getTriggers().put(wayIn, missed);
			}
			else if (!picksKnown && menuShown && !sameRing(wayIn, known))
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
		lastRecorded = d;
		evict(d);
		Destination.TriggerStats stats = d.getTriggers().computeIfAbsent(wayIn, k -> new Destination.TriggerStats());
		stats.setTailTicks(mean(stats.getTailTicks(), stats.getCount(), (double) tailTicks, 1));
		stats.setMoveTicks(mean(stats.getMoveTicks(), stats.getCount(), moveTicks == null ? null : (double) moveTicks, 1));
		stats.setCount(stats.getCount() + 1);
		stats.setDeparture(departure == null ? null : departure.key());
		stats.setMenuShown(stats.isMenuShown() || menuShown);
		stats.getLandings().merge(landing.key(), 1, Integer::sum);
		if (before != null)
		{
			addLanding(stats.getLandingsAfter(), before, landing);
		}
		if (departure != null)
		{
			addLanding(stats.getLandingsFrom(), departure.key(), landing);
		}
		return d;
	}

	/** Counts {@code landing} under {@code key}, keeping the {@link #MAX_WAYS_IN} keys landed from most. */
	private static void addLanding(Map<String, Map<String, Integer>> byKey, String key, Tile landing)
	{
		byKey.computeIfAbsent(key, k -> new LinkedHashMap<>()).merge(landing.key(), 1, Integer::sum);
		if (byKey.size() > MAX_WAYS_IN)
		{
			String fewest = byKey.entrySet().stream()
				.filter(e -> !e.getKey().equals(key))
				.min(Comparator.comparingInt(e -> Destination.count(e.getValue())))
				.get().getKey();
			byKey.remove(fewest);
		}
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
		Destination coded = null;
		for (Destination near : destinationsNear(landing))
		{
			if (crossedBack(near, chain, wayIn, landing))
			{
				continue;
			}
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
				if (sameRing(wayIn, key))
				{
					coded = near;
				}
			}
		}
		return picked != null ? picked : coded != null ? coded : same != null ? same : unpicked;
	}

	/**
	 * An object crossed the other way: landing where crossing it into {@code d} started. Not a ladder: it lands next to
	 * where it starts, on another plane.
	 */
	private static boolean crossedBack(Destination d, List<ClickKey> chain, String wayIn, Tile landing)
	{
		Destination.TriggerStats stats = d.getTriggers().get(wayIn);
		if (chain.get(0).getKind() != ClickKey.Kind.OBJECT || stats == null || stats.getDeparture() == null)
		{
			return false;
		}
		Tile departure = Tile.parse(stats.getDeparture());
		return departure.getPlane() == landing.getPlane() && departure.chebyshev(landing) <= 1;
	}

	/**
	 * Whether {@code wayIn} is on the same fairy ring as {@code coded}, which dials a code, without one of its own
	 * (Ring-configure straight to the last destination, a code dialled by hand): where it lands names the code.
	 */
	private static boolean ringWithoutCode(String wayIn, String coded)
	{
		List<ClickKey> clicks = clicks(wayIn);
		List<ClickKey> ring = clicks(coded);
		ClickKey a = clicks.get(0);
		ClickKey b = ring.get(0);
		return ClickKeys.fairyRingCode(clicks) == null && ClickKeys.fairyRingCode(ring) != null
			&& a.getKind() == ClickKey.Kind.OBJECT && a.getId() == b.getId() && Objects.equals(a.getLocation(),
			b.getLocation());
	}

	/** Whether {@code chain} is on a fairy ring known to dial codes, without naming one yet. */
	public boolean ringWithoutCode(List<ClickKey> chain)
	{
		String wayIn = chainKey(chain);
		return destinations.stream().flatMap(d -> d.getTriggers().keySet().stream())
			.anyMatch(key -> ringWithoutCode(wayIn, key));
	}

	/** Ways in on one fairy ring, one dialling a code and the other not: one route where they land together. */
	private static boolean sameRing(String a, String b)
	{
		return ringWithoutCode(a, b) || ringWithoutCode(b, a);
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

	/**
	 * Where {@code d}'s way in starts, when it starts at an object: the name of the destination most landed near it,
	 * after its last pick ("Verdant Valley"). One named by a pick wins, as that names the place. Null when unknown.
	 */
	public String origin(Destination d)
	{
		String wayIn = d.wayIn();
		ClickKey root = wayIn == null ? null : clicks(wayIn).get(0);
		if (root == null || root.getLocation() == null)
		{
			return null;
		}
		Destination best = null;
		for (Destination near : destinationsNear(root.getLocation()))
		{
			if (near == d)
			{
				continue;
			}
			boolean picked = near.getName().contains(CHAIN_SEPARATOR);
			boolean bestPicked = best != null && best.getName().contains(CHAIN_SEPARATOR);
			if (best == null || picked && !bestPicked || picked == bestPicked && near.arrivals() > best.arrivals())
			{
				best = near;
			}
		}
		if (best == null)
		{
			return null;
		}
		return shortName(best.getName());
	}

	/** A destination's name after its last pick: "Portal Nexus > Weiss" → "Weiss". */
	public static String shortName(String name)
	{
		int pick = name.lastIndexOf(CHAIN_SEPARATOR);
		return pick < 0 ? name : name.substring(pick + CHAIN_SEPARATOR.length());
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
		return predict(chain, before, minArrivals, null);
	}

	/**
	 * As {@link #predict(List, String, int)}, with the player on {@code here} (null when unknown): an object crossed
	 * either way, such as a shortcut or a door, leads to the side across from the one they're on.
	 */
	public Route predict(List<ClickKey> chain, String before, int minArrivals, Tile here)
	{
		if (chain.isEmpty())
		{
			return null;
		}
		String prefix = chainKey(chain);
		List<Candidate> candidates = new ArrayList<>();
		for (Destination d : destinations)
		{
			if (d.getLandings().isEmpty())
			{
				// Reset: nothing to draw until it's landed on again.
				continue;
			}
			int count = 0;
			double tail = 0;
			double moves = 0;
			int moveCount = 0;
			String departure = null;
			int departureCount = 0;
			for (java.util.Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
			{
				if (leadsOn(e.getKey(), prefix))
				{
					count += e.getValue().getCount();
					tail += e.getValue().getTailTicks() * e.getValue().getCount();
					if (e.getValue().getMoveTicks() != null)
					{
						moves += e.getValue().getMoveTicks() * e.getValue().getCount();
						moveCount += e.getValue().getCount();
					}
					if (e.getValue().getDeparture() != null && e.getValue().getCount() > departureCount)
					{
						departure = e.getValue().getDeparture();
						departureCount = e.getValue().getCount();
					}
				}
			}
			if (count > 0)
			{
				candidates.add(new Candidate(d, count, tail / count, moveCount == 0 ? null : moves / moveCount,
					departure == null ? null : Tile.parse(departure)));
			}
		}
		if (here != null && chain.get(0).getKind() == ClickKey.Kind.OBJECT)
		{
			int nearest = candidates.stream().filter(c -> c.departure != null)
				.mapToInt(c -> c.departure.chebyshev(here)).min().orElse(Integer.MAX_VALUE);
			candidates.removeIf(c -> c.departure != null && c.departure.chebyshev(here) > nearest);
		}
		Candidate best = null;
		int total = 0;
		for (Candidate c : candidates)
		{
			total += c.count;
			if (best == null || c.count > best.count)
			{
				best = c;
			}
		}
		if (best == null || total < minArrivals || best.count < DOMINANT_SHARE * total)
		{
			return null;
		}
		Tile start = chain.get(0).getKind() == ClickKey.Kind.OBJECT ? here : null;
		return new Route(best.destination, best.tail, best.moves, best.departure,
			landings(best.destination, prefix, before, start));
	}

	@Value
	private static class Candidate
	{
		Destination destination;
		int count;
		double tail;
		Double moves;
		Tile departure;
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

	/**
	 * Where the chains starting with {@code prefix} land at {@code d}, from the start nearest {@code here} (null:
	 * unknown) where that tells; its own landings for triggers without any.
	 */
	private static Map<String, Integer> landings(Destination d, String prefix, String before, Tile here)
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		for (Map.Entry<String, Destination.TriggerStats> e : d.getTriggers().entrySet())
		{
			if (leadsOn(e.getKey(), prefix))
			{
				Map<String, Integer> from = here == null ? null : e.getValue().landingsFrom(here);
				(from != null ? from : e.getValue().landingsAfter(before)).forEach((tile, n) -> out.merge(tile, n,
					Integer::sum));
			}
		}
		return out.isEmpty() ? new LinkedHashMap<>(d.getLandings()) : out;
	}

	/**
	 * The targets to draw at {@code d}: on, and in a set that's on unless they're in none. None when {@code d} is
	 * hidden.
	 */
	public List<Target> targetsAt(Destination d)
	{
		if (d.isHidden())
		{
			return new ArrayList<>();
		}
		List<Target> out = targetsOf(d);
		out.removeIf(t -> !shown(t));
		return out;
	}

	/** All of {@code d}'s targets, in any state. */
	public List<Target> targetsOf(Destination d)
	{
		List<Target> out = new ArrayList<>();
		for (Target t : targets)
		{
			if (t.getDestinationId() == d.getId())
			{
				out.add(t);
			}
		}
		return out;
	}

	public boolean hasUnseenSuggestions()
	{
		return suggestions().stream().anyMatch(t -> !t.isSeen());
	}

	/** Puts {@code t} in the set, or takes it out; a set that's gone is left alone. */
	public void setInSet(Target t, int setId, boolean in)
	{
		if (!in)
		{
			t.getSets().remove(setId);
		}
		else if (set(setId) != null)
		{
			t.getSets().add(setId);
		}
	}

	public boolean shown(Target t)
	{
		if (t.getState() != Target.State.ON)
		{
			return false;
		}
		if (t.getSets().isEmpty())
		{
			return true;
		}
		for (TargetSet s : sets)
		{
			if (s.isOn() && t.getSets().contains(s.getId()))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Counts the first object click after the latest arrival at {@code d}. Returns a new target once the same one was
	 * clicked first after {@link #LEARN_AFTER} of the last {@link #LEARN_WINDOW} arrivals there and isn't known in any
	 * state, else null: a suggestion, or on with {@code suggest} false. Its snapshot is still to be taken.
	 * {@code objectId} is the ID the scene knows the clicked object by, which for a multiloc isn't the click's.
	 */
	public Target firstClick(Destination d, ClickKey click, int objectId, String name, boolean suggest, long now)
	{
		// Clicks on a known object don't count, so a deleted one needs as many again.
		if (d.isMuted() || d.isHidden() || targetWith(d, objectId, click.getLocation()) != null)
		{
			return null;
		}
		int arrival = d.arrivals();
		Map<String, List<Integer>> recent = d.getFirstClickArrivals();
		recent.values().forEach(arrivals -> arrivals.removeIf(a -> a <= arrival - LEARN_WINDOW));
		recent.values().removeIf(List::isEmpty);
		String key = click + "|" + name;
		List<Integer> arrivals = recent.computeIfAbsent(key, k -> new ArrayList<>());
		if (!arrivals.contains(arrival))
		{
			arrivals.add(arrival);
		}
		if (arrivals.size() < LEARN_AFTER)
		{
			return null;
		}
		recent.remove(key);
		List<ObjectSnapshot> objects = new ArrayList<>();
		objects.add(new ObjectSnapshot(objectId, click.getLocation()));
		Target t = new Target(nextId++, d.getId(), name, click.getOption(), Target.Source.LEARNED,
			suggest ? Target.State.SUGGESTED : Target.State.ON, objects);
		t.setSuggestedMs(now);
		t.setSuggestedAfter(d.arrivals());
		targets.add(t);
		return t;
	}

	/**
	 * Drops suggestions left alone for {@link #SUGGESTION_ARRIVALS} arrivals or {@link #SUGGESTION_MS}; the same
	 * clicks can suggest them again. Returns whether any went.
	 */
	public boolean expireSuggestions(long now)
	{
		return targets.removeIf(t ->
		{
			if (t.getState() != Target.State.SUGGESTED)
			{
				return false;
			}
			Destination d = destination(t.getDestinationId());
			return d == null || d.arrivals() - t.getSuggestedAfter() >= SUGGESTION_ARRIVALS
				|| now - t.getSuggestedMs() >= SUGGESTION_MS;
		});
	}

	/** Suggestions, but those at hidden destinations. */
	public List<Target> suggestions()
	{
		List<Target> out = new ArrayList<>();
		for (Target t : targets)
		{
			Destination d = t.getState() == Target.State.SUGGESTED ? destination(t.getDestinationId()) : null;
			if (d != null && !d.isHidden())
			{
				out.add(t);
			}
		}
		return out;
	}

	public TargetSet addSet(String name)
	{
		TargetSet s = new TargetSet(nextId++, name, true);
		sets.add(s);
		return s;
	}

	public TargetSet set(int id)
	{
		for (TargetSet s : sets)
		{
			if (s.getId() == id)
			{
				return s;
			}
		}
		return null;
	}

	/** Removes {@code s}; its targets stay, in their other sets or in none. */
	public void removeSet(TargetSet s)
	{
		sets.remove(s);
		for (Target t : targets)
		{
			t.getSets().remove(s.getId());
		}
	}

	/** Adds a target the player picked by hand: one object or a group. */
	public Target addManual(Destination d, String name, List<ObjectSnapshot> objects)
	{
		Target t = new Target(nextId++, d.getId(), name, null, Target.Source.MANUAL, Target.State.ON,
			new ArrayList<>(objects));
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
		d.setFreeFocus(null);
		d.getGround().clear();
		d.getBlocked().clear();
		// Counted by arrival, which starts over.
		d.getFirstClickArrivals().clear();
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
		ClickKey root = clicks.get(0);
		if (root.getKind() == ClickKey.Kind.NPC && (root.getOption().equals("Attack")
			|| root.getOption().startsWith("Cast ")))
		{
			// Fights were once learned as routes.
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

	/**
	 * The book as stored, kept well within what RuneLite's profile sync takes in one value: it rejects one over 256 KiB,
	 * and a profile reloaded from the server then brings back an old copy. Pictures aren't stored, nor the ground and
	 * walkability surveyed around destinations without targets, where nothing is predicted; they're surveyed again
	 * when landed on. If it's still too big, the least landed on destinations without targets are forgotten, then the
	 * countdown timings of the least landed on others, and only then destinations without targets the player hid or
	 * muted: relearning the route doesn't bring that choice back. Never the one landed on last.
	 */
	public String toJson(Gson gson)
	{
		return toJson(gson, MAX_STORED_CHARS);
	}

	String toJson(Gson gson, int maxChars)
	{
		String json = serialise(gson);
		while (json.length() > maxChars)
		{
			Predicate<Destination> spare = d -> d != lastRecorded && targetsOf(d).isEmpty();
			if (!forgetLeastLandedOn(spare.and(d -> !d.isHidden() && !d.isMuted())) && !forgetLeastTimed()
				&& !forgetLeastLandedOn(spare))
			{
				break;
			}
			json = serialise(gson);
		}
		return json;
	}

	/** Forgets the least landed on of {@code which}, which have no targets; false without any. */
	private boolean forgetLeastLandedOn(Predicate<Destination> which)
	{
		return destinations.remove(leastLandedOn(which));
	}

	/** Forgets the countdown timings of the least landed on destination that has any; false when none does. */
	private boolean forgetLeastTimed()
	{
		Destination least = leastLandedOn(d -> d.getTriggers().values().stream().anyMatch(t -> t.getFreeTicks() != null));
		if (least == null)
		{
			return false;
		}
		least.getTriggers().values().forEach(t -> t.setFreeTicks(null));
		return true;
	}

	/** The one of {@code which} with the fewest arrivals; null without any. */
	private Destination leastLandedOn(Predicate<Destination> which)
	{
		return destinations.stream().filter(which).min(Comparator.comparingInt(Destination::arrivals)).orElse(null);
	}

	public Copy copy(Gson gson)
	{
		return new Copy(toTree(gson), lastRecorded == null ? null : lastRecorded.getId());
	}

	private String serialise(Gson gson)
	{
		return gson.toJson(toTree(gson));
	}

	private JsonObject toTree(Gson gson)
	{
		JsonObject tree = gson.toJsonTree(this).getAsJsonObject();
		Set<Integer> withTargets = new HashSet<>();
		for (Target t : targets)
		{
			withTargets.add(t.getDestinationId());
		}
		for (JsonElement d : tree.getAsJsonArray("destinations"))
		{
			JsonObject o = d.getAsJsonObject();
			if (!withTargets.contains(o.get("id").getAsInt()))
			{
				o.remove("ground");
				o.remove("blocked");
			}
		}
		return tree;
	}

	/**
	 * Drops the destination with the fewest arrivals over the cap, but {@code keep}: one with targets, or that the
	 * player hid or muted, only when there's no other, as in {@link #toJson(Gson)}.
	 */
	private void evict(Destination keep)
	{
		if (destinations.size() <= MAX_DESTINATIONS)
		{
			return;
		}
		Predicate<Destination> other = d -> d != keep;
		Predicate<Destination> spare = other.and(d -> targetsOf(d).isEmpty());
		if (!forgetLeastLandedOn(spare.and(d -> !d.isHidden() && !d.isMuted())) && !forgetLeastLandedOn(spare))
		{
			forget(leastLandedOn(other));
		}
	}
}
