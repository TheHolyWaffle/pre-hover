package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.landing.Walkable;
import com.theholywaffle.prehover.projection.PlacedModel;
import com.theholywaffle.prehover.projection.Snapshot;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.ClickKeys;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.TransitionTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;

/**
 * Learns where clicks lead and which object the player wants there, and holds the route being travelled now. Client
 * thread only.
 */
@Slf4j
public class Routes implements TransitionTracker.Listener
{
	static final String CONFIG_KEY = "routes";
	/** Survey ground and walkability this many tiles beyond the landings' box. */
	private static final int SURVEY_TILES = 2;
	/** "Pre-hover all" takes in objects with the same ID this close. */
	private static final int ALIKE_TILES = 15;
	/** Away from a destination, shift-right-click still links to one arrived at this recently. */
	private static final long MANUAL_LINK_MS = 5 * 60 * 1000;
	/** Learn the first object clicked within this many ticks of arriving. */
	private static final int FIRST_CLICK_TICKS = 10;
	private static final int MAX_LABELS = 32;

	private final Client client;
	private final PreHoverConfig config;
	private final ConfigManager configManager;
	private final Gson gson;
	private final ChatMessageManager chat;

	@Getter
	private RouteBook book;
	/** Called with the stored JSON after every saved change, on the client thread. */
	private final Consumer<String> onChange;
	@Getter
	private final TransitionTracker tracker = new TransitionTracker(this);
	/** Per {@link #modelKey}. */
	private final Map<String, List<PlacedModel>> models = new HashMap<>();
	/** Menu targets of recent clicks, to name destinations and targets. */
	private final Map<ClickKey, String> labels = new LinkedHashMap<ClickKey, String>()
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<ClickKey, String> eldest)
		{
			return size() > MAX_LABELS;
		}
	};

	/** Where {@link #lastLanded} was recorded, until the routes are replaced. */
	private Destination landedAt;
	private long landedMs;
	private boolean firstClickTaken;

	/** Called on the tick a transition moves the player. */
	private final Consumer<Arrival> onArrival;
	/** The last arrival once the player stood still: the POH moves them a tick after the load. */
	private Arrival lastLanded;
	/** Learning from a click that came before the arrival it follows had landed. */
	private Runnable heldLearn;

	Routes(Client client, PreHoverConfig config, ConfigManager configManager, Gson gson, ChatMessageManager chat,
		Consumer<String> onChange, Consumer<Arrival> onArrival)
	{
		this.onChange = onChange;
		this.onArrival = onArrival;
		this.client = client;
		this.config = config;
		this.configManager = configManager;
		this.gson = gson;
		this.chat = chat;
		this.book = load();
	}

	private RouteBook load()
	{
		String json = configManager.getConfiguration(PreHoverConfig.GROUP, CONFIG_KEY);
		if (json == null)
		{
			return new RouteBook();
		}
		try
		{
			return RouteBook.fromJson(gson, json);
		}
		catch (IllegalArgumentException e)
		{
			log.warn("Unable to read the stored routes, starting over", e);
			return new RouteBook();
		}
	}

	void save()
	{
		String json = gson.toJson(book);
		configManager.setConfiguration(PreHoverConfig.GROUP, CONFIG_KEY, json);
		onChange.accept(json);
	}

	/** Replaces everything with a book from {@link RouteBook#fromJson}, e.g. an import. */
	void replace(RouteBook imported)
	{
		book = imported;
		landedAt = null;
		save();
	}

	void clicked(MenuOptionClicked event)
	{
		int tick = client.getTickCount();
		switch (ClickKeys.effect(event.getMenuAction(), event.getParam1()))
		{
			case RESET:
				tracker.click(null, tick);
				return;
			case IGNORE:
				return;
			default:
				break;
		}
		NPC npc = event.getMenuEntry().getNpc();
		Tile location = objectTile(event.getParam0(), event.getParam1());
		String name = Text.removeTags(event.getMenuTarget());
		ClickKey key = ClickKeys.key(event.getMenuAction(), event.getId(), event.getItemId(), event.getMenuOption(),
			name, event.getParam0(), event.getParam1(), location, npc == null ? -1 : npc.getId());
		labels.put(key, name.isEmpty() ? event.getMenuOption() : name + " (" + event.getMenuOption() + ")");
		// Lands an arrival still settling, so the click can count as the first one there.
		tracker.click(key, tick);
		if (tracker.isSettlingAfterLoad())
		{
			// Not landed yet: it may still move the player. Learned from once it lands.
			heldLearn = () -> learn(key, name, tick);
		}
		else
		{
			learn(key, name, tick);
		}
	}

	private void learn(ClickKey key, String name, int tick)
	{
		if (key.getKind() != ClickKey.Kind.OBJECT || landedAt == null || firstClickTaken
			|| tick - lastLanded.getTick() > FIRST_CLICK_TICKS || !config.learnTargets())
		{
			return;
		}
		firstClickTaken = true;
		Target target = book.firstClick(landedAt, key, baseId(key.getId(), key.getLocation()), name);
		if (target != null)
		{
			snapshot(target, lastLanded.getLanding());
		}
		save();
		if (target != null)
		{
			log.debug("Learned target {} at {}", target, landedAt.getName());
			chat.queue(QueuedMessage.builder()
				.type(ChatMessageType.CONSOLE)
				.runeLiteFormattedMessage("Pre-Hover will now show " + name + " when you arrive via "
					+ landedAt.getName() + ".")
				.build());
		}
	}

	@Override
	public void arrived(Arrival arrival)
	{
		log.debug("Arrived: {}", arrival);
		onArrival.accept(arrival);
	}

	@Override
	public void landed(Arrival arrival)
	{
		String before = cameFrom();
		lastLanded = arrival;
		Destination d = book.record(arrival.getTrigger(), before, arrival.getFrom(), arrival.getLanding(),
			arrival.getTailTicks());
		if (d.getName() == null)
		{
			d.setName(labels.getOrDefault(arrival.getTrigger().get(0), "Destination " + d.getId()));
		}
		if (arrival.getReason() == Arrival.Reason.LOADING)
		{
			d.setStandIn(arrival.getStandIn());
		}
		survey(d, arrival.getLanding());
		for (Target t : book.targetsAt(d))
		{
			snapshot(t, arrival.getLanding());
		}
		save();
		landedAt = d;
		landedMs = System.currentTimeMillis();
		firstClickTaken = false;
		if (heldLearn != null)
		{
			heldLearn.run();
			heldLearn = null;
		}
		log.debug("Landed at {} ({}), {} arrivals", arrival.getLanding(), d.getName(), d.arrivals());
	}

	void tick(Player player)
	{
		WorldPoint world = player.getWorldLocation();
		tracker.tick(client.getTickCount(), tile(world), keyTile(world, player.getLocalLocation()));
	}

	/** Where the clicks so far lead; null when unknown. */
	RouteBook.Route predict()
	{
		List<ClickKey> pending = tracker.getPending();
		return pending.isEmpty() ? null : book.predict(pending, cameFrom(), config.minArrivals());
	}

	/** The chain key of the last arrival: how the player got to where the next transition starts. */
	private String cameFrom()
	{
		return lastLanded == null ? null : RouteBook.chainKey(lastLanded.getTrigger());
	}

	/** The live objects of {@code target} that are in the loaded scene. */
	List<TileObject> find(Target target)
	{
		List<TileObject> out = new ArrayList<>();
		for (ObjectSnapshot s : target.getObjects())
		{
			TileObject o = find(s);
			if (o != null)
			{
				out.add(o);
			}
		}
		return out;
	}

	private TileObject find(ObjectSnapshot snapshot)
	{
		WorldView worldView = client.getTopLevelWorldView();
		for (WorldPoint p : worldTiles(snapshot.getLocation()))
		{
			TileObject o = SceneReader.object(client, worldView, p, snapshot.getObjectId());
			if (o != null)
			{
				return o;
			}
		}
		return null;
	}

	/**
	 * Keeps the shape of each of the target's objects that is in the scene, relative to {@code ref}, a landing tile,
	 * for predicting while the scene isn't loaded.
	 */
	void snapshot(Target target, Tile ref)
	{
		LocalPoint origin = ref == null ? null : standingOn(ref) ? client.getLocalPlayer().getLocalLocation() : local(ref);
		if (origin == null)
		{
			return;
		}
		for (ObjectSnapshot s : target.getObjects())
		{
			TileObject o = find(s);
			if (o == null)
			{
				continue;
			}
			List<float[]> points = Snapshot.extremePoints(Snapshot.localPoints(SceneReader.models(o)),
				Snapshot.DIRECTIONS);
			int[][] relative = new int[points.size()][];
			for (int i = 0; i < relative.length; i++)
			{
				float[] p = points.get(i);
				relative[i] = new int[]{Math.round(p[0] - origin.getX()), Math.round(p[1] - origin.getY()),
					Math.round(p[2])};
			}
			// Older stores may hold the ID of a form a multiloc showed.
			s.setObjectId(o.getId());
			s.setRef(ref);
			s.setPoints(relative);
			keep(s, o, origin);
		}
	}

	/**
	 * Keeps the models of the target's objects that are in the scene, relative to their snapshot's {@code ref}, without
	 * touching the stored snapshot: right after a load, before the player stands on the landing tile. Whether any
	 * were kept.
	 */
	boolean keepModels(Target target)
	{
		boolean kept = false;
		for (ObjectSnapshot s : target.getObjects())
		{
			LocalPoint origin = s.getRef() == null ? null : local(s.getRef());
			TileObject o = origin == null ? null : find(s);
			if (o != null)
			{
				keep(s, o, origin);
				kept = true;
			}
		}
		return kept;
	}

	private void keep(ObjectSnapshot s, TileObject o, LocalPoint origin)
	{
		List<PlacedModel> kept = new ArrayList<>();
		for (PlacedModel m : SceneReader.models(o))
		{
			kept.add(new PlacedModel(m.getGeometry().copy(), m.getOrientation(), m.getAabbCenter(),
				m.getAabbExtreme(), m.getX() - origin.getX(), m.getY() - origin.getY(), m.getZ()));
		}
		models.put(modelKey(s), kept);
	}

	/**
	 * The models of {@code s} as last seen this session, placed relative to its {@code ref} like its points; null when
	 * not seen yet. Too big to store, so after a restart the points' hull stands in until the next visit.
	 */
	List<PlacedModel> models(ObjectSnapshot s)
	{
		return models.get(modelKey(s));
	}

	private static String modelKey(ObjectSnapshot s)
	{
		return s.getObjectId() + "@" + s.getLocation().key() + "@" + (s.getRef() == null ? "" : s.getRef().key());
	}

	/**
	 * Ground heights over the box around every landing so far, and which of its tiles no landing can walk to (walls,
	 * obstacles, pockets), for predicting other landings in the same area. Stored, so it's only worked out on arrival.
	 */
	private void survey(Destination d, Tile landing)
	{
		WorldView worldView = client.getTopLevelWorldView();
		WorldPoint here = worldTile(landing);
		CollisionData[] maps = worldView.getCollisionMaps();
		// In an instance the template plane isn't the plane the tile is on today.
		int plane = here == null ? -1 : here.getPlane();
		boolean[][] reachable = plane < 0 || maps == null || maps[plane] == null ? null
			: Walkable.reachable(maps[plane].getFlags(), sceneTiles(d, worldView, plane));
		int minX = landing.getX();
		int minY = landing.getY();
		int maxX = minX;
		int maxY = minY;
		for (String key : d.getLandings().keySet())
		{
			Tile t = Tile.parse(key);
			minX = Math.min(minX, t.getX());
			minY = Math.min(minY, t.getY());
			maxX = Math.max(maxX, t.getX());
			maxY = Math.max(maxY, t.getY());
		}
		for (int x = minX - SURVEY_TILES; x <= maxX + SURVEY_TILES; x++)
		{
			for (int y = minY - SURVEY_TILES; y <= maxY + SURVEY_TILES; y++)
			{
				Tile t = new Tile(x, y, landing.getPlane());
				WorldPoint world = worldTile(t);
				LocalPoint local = world == null ? null : SceneReader.local(worldView, world);
				if (local == null)
				{
					continue;
				}
				d.getGround().put(t.key(), SceneReader.ground(client, local, world.getPlane()));
				if (reachable == null || world.getPlane() != plane)
				{
					continue;
				}
				if (reachable[local.getSceneX()][local.getSceneY()])
				{
					d.getBlocked().remove(t.key());
				}
				else
				{
					d.getBlocked().add(t.key());
				}
			}
		}
	}

	/** Scene {x, y} of the destination's landings that are in the scene on {@code plane}. */
	private List<int[]> sceneTiles(Destination d, WorldView worldView, int plane)
	{
		List<int[]> out = new ArrayList<>();
		for (String key : d.getLandings().keySet())
		{
			WorldPoint world = worldTile(Tile.parse(key));
			LocalPoint local = world == null || world.getPlane() != plane ? null : SceneReader.local(worldView, world);
			if (local != null)
			{
				out.add(new int[]{local.getSceneX(), local.getSceneY()});
			}
		}
		return out;
	}

	private boolean standingOn(Tile tile)
	{
		Player player = client.getLocalPlayer();
		return player != null && tile.equals(keyTile(player.getWorldLocation(), player.getLocalLocation()));
	}

	/** Today's local point of a stored tile, or null when it isn't in the scene. */
	LocalPoint local(Tile tile)
	{
		WorldPoint world = worldTile(tile);
		return world == null ? null : SceneReader.local(client.getTopLevelWorldView(), world);
	}

	/**
	 * Shift-right-click on an object: client-only entries above its Examine to pre-hover it (or every object like it
	 * nearby) when arriving here, or to stop. Nothing is sent to the server.
	 */
	void menuOpened()
	{
		if (!client.isKeyPressed(KeyCode.KC_SHIFT))
		{
			return;
		}
		Destination d = manualDestination();
		if (d == null)
		{
			return;
		}
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		// Last first, so inserting entries keeps the indexes still to visit.
		for (int i = entries.length - 1; i >= 0; i--)
		{
			if (entries[i].getType() == MenuAction.EXAMINE_OBJECT)
			{
				addEntries(d, entries[i], i + 1);
			}
		}
	}

	/** Inserts the entries for the object {@code examine} is for at {@code index}; the last inserted shows on top. */
	private void addEntries(Destination d, MenuEntry examine, int index)
	{
		Tile location = objectTile(examine.getParam0(), examine.getParam1());
		// Examine carries the ID of the form a multiloc shows.
		int id = baseId(examine.getIdentifier(), location);
		String target = examine.getTarget();
		Target existing = book.targetWith(d, id, location);
		if (existing != null)
		{
			addEntry(index, "Pre-hover off", target, e -> remove(existing));
			return;
		}
		String name = Text.removeTags(target);
		addEntry(index, "Pre-hover", target, e -> addManual(d, name, id, List.of(location)));
		List<Tile> alike = alike(id, location);
		if (alike.size() > 1)
		{
			addEntry(index, "Pre-hover all", target, e -> addManual(d, name, id, alike));
		}
	}

	private void addEntry(int index, String option, String target, Consumer<MenuEntry> onClick)
	{
		client.getMenu().createMenuEntry(index)
			.setOption(option)
			.setTarget(target)
			.setType(MenuAction.RUNELITE)
			.onClick(onClick);
	}

	/** The ID the scene knows the object on {@code location} by: a multiloc's base ID rather than its form's. */
	private int baseId(int id, Tile location)
	{
		TileObject o = find(new ObjectSnapshot(id, location));
		return o == null ? id : o.getId();
	}

	/** The destination the player is at, or the one they arrived at in the last few minutes. */
	private Destination manualDestination()
	{
		Player player = client.getLocalPlayer();
		if (player != null)
		{
			Destination here = book.destinationNear(keyTile(player.getWorldLocation(), player.getLocalLocation()));
			if (here != null)
			{
				return here;
			}
		}
		return landedAt != null && System.currentTimeMillis() - landedMs < MANUAL_LINK_MS ? landedAt : null;
	}

	/** Tiles of every object with {@code id} within {@link #ALIKE_TILES} of {@code location}. */
	private List<Tile> alike(int id, Tile location)
	{
		WorldView worldView = client.getTopLevelWorldView();
		List<Tile> out = new ArrayList<>();
		for (int dx = -ALIKE_TILES; dx <= ALIKE_TILES; dx++)
		{
			for (int dy = -ALIKE_TILES; dy <= ALIKE_TILES; dy++)
			{
				Tile t = new Tile(location.getX() + dx, location.getY() + dy, location.getPlane());
				for (WorldPoint p : worldTiles(t))
				{
					if (SceneReader.object(client, worldView, p, id) != null)
					{
						out.add(t);
						break;
					}
				}
			}
		}
		return out;
	}

	private void addManual(Destination d, String name, int id, List<Tile> tiles)
	{
		List<ObjectSnapshot> objects = new ArrayList<>();
		for (Tile t : tiles)
		{
			objects.add(new ObjectSnapshot(id, t));
		}
		Target target = book.addManual(d, name, objects);
		snapshot(target, d.mostLanded());
		save();
		log.debug("Manual target {} at {}", target, d.getName());
	}

	private void remove(Target target)
	{
		book.remove(target);
		save();
	}

	/**
	 * The world tiles a stored tile stands for: itself, or its copies in the current instance, nearest to the player
	 * first. A POH can use the same template chunk for more than one room.
	 */
	List<WorldPoint> worldTiles(Tile tile)
	{
		WorldPoint p = new WorldPoint(tile.getX(), tile.getY(), tile.getPlane());
		WorldView worldView = client.getTopLevelWorldView();
		if (!worldView.isInstance())
		{
			return List.of(p);
		}
		List<WorldPoint> copies = new ArrayList<>(WorldPoint.toLocalInstance(worldView, p));
		Player player = client.getLocalPlayer();
		if (player != null)
		{
			WorldPoint at = player.getWorldLocation();
			copies.sort(Comparator.comparingInt(at::distanceTo2D));
		}
		return copies;
	}

	/** The first of {@link #worldTiles}, or null when the tile has no copy in the current instance. */
	WorldPoint worldTile(Tile tile)
	{
		List<WorldPoint> tiles = worldTiles(tile);
		return tiles.isEmpty() ? null : tiles.get(0);
	}

	private Tile objectTile(int sceneX, int sceneY)
	{
		WorldView worldView = client.getTopLevelWorldView();
		int plane = worldView.getPlane();
		WorldPoint world = WorldPoint.fromScene(worldView, sceneX, sceneY, plane);
		if (worldView.isInstance())
		{
			world = WorldPoint.fromLocalInstance(client, LocalPoint.fromScene(sceneX, sceneY, worldView), plane);
		}
		return tile(world);
	}

	private Tile keyTile(WorldPoint world, LocalPoint local)
	{
		return client.getTopLevelWorldView().isInstance() && local != null
			? tile(WorldPoint.fromLocalInstance(client, local))
			: tile(world);
	}

	private static Tile tile(WorldPoint p)
	{
		return new Tile(p.getX(), p.getY(), p.getPlane());
	}
}
