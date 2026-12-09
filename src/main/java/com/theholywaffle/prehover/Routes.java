package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.ClickKeys;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.TransitionTracker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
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
	/** Learn the first object clicked within this many ticks of arriving. */
	private static final int FIRST_CLICK_TICKS = 10;
	private static final int MAX_LABELS = 32;

	private final Client client;
	private final PreHoverConfig config;
	private final ConfigManager configManager;
	private final Gson gson;
	private final ChatMessageManager chat;

	@Getter
	private final RouteBook book;
	@Getter
	private final TransitionTracker tracker = new TransitionTracker(this);
	/** Menu targets of recent clicks, to name destinations and targets. */
	private final Map<ClickKey, String> labels = new LinkedHashMap<ClickKey, String>()
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<ClickKey, String> eldest)
		{
			return size() > MAX_LABELS;
		}
	};

	private Destination landedAt;
	private int landedTick;
	private boolean firstClickTaken;

	@Getter
	private Arrival lastArrival;

	Routes(Client client, PreHoverConfig config, ConfigManager configManager, Gson gson, ChatMessageManager chat)
	{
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
			RouteBook loaded = gson.fromJson(json, RouteBook.class);
			return loaded == null ? new RouteBook() : loaded;
		}
		catch (JsonParseException e)
		{
			log.warn("Unable to read the stored routes, starting over", e);
			return new RouteBook();
		}
	}

	void save()
	{
		configManager.setConfiguration(PreHoverConfig.GROUP, CONFIG_KEY, gson.toJson(book));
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
		ClickKey key = ClickKeys.key(event.getMenuAction(), event.getId(), event.getItemId(), event.getMenuOption(),
			Text.removeTags(event.getMenuTarget()), event.getParam0(), event.getParam1(), location,
			npc == null ? -1 : npc.getId());
		String name = Text.removeTags(event.getMenuTarget());
		labels.put(key, name.isEmpty() ? event.getMenuOption() : name + " (" + event.getMenuOption() + ")");
		// Lands an arrival still settling, so the click can count as the first one there.
		tracker.click(key, tick);
		learn(key, name, tick);
	}

	private void learn(ClickKey key, String name, int tick)
	{
		if (key.getKind() != ClickKey.Kind.OBJECT || landedAt == null || firstClickTaken
			|| tick - landedTick > FIRST_CLICK_TICKS || !config.learnTargets())
		{
			return;
		}
		firstClickTaken = true;
		Target target = book.firstClick(landedAt, key, name);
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
		lastArrival = arrival;
		log.debug("Arrived: {}", arrival);
	}

	@Override
	public void landed(Arrival arrival)
	{
		Destination d = book.record(arrival.getTrigger(), arrival.getFrom(), arrival.getLanding(), arrival.getTailTicks());
		if (d.getName() == null)
		{
			d.setName(labels.getOrDefault(arrival.getTrigger().get(0), "Destination " + d.getId()));
		}
		save();
		landedAt = d;
		landedTick = arrival.getTick();
		firstClickTaken = false;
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
		return pending.isEmpty() ? null : book.predict(pending, config.minArrivals());
	}

	/** The live object of {@code target}, when it's in the loaded scene. */
	TileObject find(Target target)
	{
		WorldView worldView = client.getTopLevelWorldView();
		for (WorldPoint p : worldTiles(target.getLocation()))
		{
			TileObject o = SceneReader.object(worldView, p, target.getObjectId());
			if (o != null)
			{
				return o;
			}
		}
		return null;
	}

	/** The world tiles a stored tile stands for: itself, or its copies in the current instance. */
	List<WorldPoint> worldTiles(Tile tile)
	{
		WorldPoint p = new WorldPoint(tile.getX(), tile.getY(), tile.getPlane());
		return client.isInInstancedRegion() ? List.copyOf(WorldPoint.toLocalInstance(client, p)) : List.of(p);
	}

	private Tile objectTile(int sceneX, int sceneY)
	{
		WorldView worldView = client.getTopLevelWorldView();
		int plane = worldView.getPlane();
		WorldPoint world = WorldPoint.fromScene(worldView, sceneX, sceneY, plane);
		if (client.isInInstancedRegion())
		{
			world = WorldPoint.fromLocalInstance(client, LocalPoint.fromScene(sceneX, sceneY, worldView), plane);
		}
		return tile(world);
	}

	private Tile keyTile(WorldPoint world, LocalPoint local)
	{
		return client.isInInstancedRegion() && local != null
			? tile(WorldPoint.fromLocalInstance(client, local))
			: tile(world);
	}

	private static Tile tile(WorldPoint p)
	{
		return new Tile(p.getX(), p.getY(), p.getPlane());
	}
}
