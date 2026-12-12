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
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import lombok.Getter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.GameState;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.ScriptEvent;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/**
 * Learns where clicks lead and which object the player wants there, and holds the route being travelled now. Client
 * thread only.
 */
@Slf4j
public class Routes implements TransitionTracker.Listener
{
	static final String CONFIG_KEY = "routes";
	/** The cache script that resumes a dialog at a given widget and child index. */
	static final int RESUME_PAUSE_BUTTON_SCRIPT = 1437;
	/** The cache scripts that create teleport menu rows. */
	static final int MENU_CREATE_ENTRY = 218;
	static final int MENU_NEW_CREATE_ENTRY = 9143;
	static final int NEXUS_CREATE_ROW = 2675;
	static final int JEWELLERY_BOX_CREATE_BUTTON = 1688;
	/** Survey ground and walkability this many tiles beyond the landings' box. */
	private static final int SURVEY_TILES = 2;
	/** "Pre-hover all" takes in objects with the same ID this close. */
	private static final int ALIKE_TILES = 15;
	/** Away from a destination, shift-right-click still links to one arrived at this recently. */
	private static final long MANUAL_LINK_MS = 5 * 60 * 1000;
	/** Learn the first object clicked within this many ticks of arriving. */
	private static final int FIRST_CLICK_TICKS = 10;
	private static final int MAX_LABELS = 32;
	private static final Color WAY_IN_COLOR = new Color(0xa0a0a0);
	/** Options that say no more than the item or spell they're on. */
	private static final Set<String> PLAIN_OPTIONS = Set.of("Cast", "Teleport", "Break", "Rub", "Use", "Enter",
		"Travel");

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
	private final Map<Integer, IconSource> iconSources = new HashMap<>();
	/** Per target ID, the form its picture was drawn from this session. Kept across scene loads. */
	private final Map<Integer, Integer> picturedForms = new HashMap<>();
	private boolean findIconSources = true;
	/** What recent clicks were on, to name and picture destinations. */
	private final Map<ClickKey, Label> labels = new LinkedHashMap<ClickKey, Label>()
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<ClickKey, Label> eldest)
		{
			return size() > MAX_LABELS;
		}
	};
	/**
	 * Entries of the menus open now, by key, as last read: the game hides a menu as it takes the key, before the key
	 * reaches the plugin.
	 */
	private final Map<Integer, Map<Character, String>> menuEntries = new HashMap<>();
	private final Set<Integer> pendingMenuReads = new LinkedHashSet<>();
	/** The displayed caption for each widget that resumes a teleport menu row. */
	private final Map<Widget, Widget> scriptedRows = new IdentityHashMap<>();
	/** Interface → tick it opened, for the menus a key can pick from. */
	private final Map<Integer, Integer> opened = new LinkedHashMap<Integer, Integer>()
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, Integer> eldest)
		{
			return size() > MAX_LABELS;
		}
	};

	@Value
	private static class Label
	{
		/** The menu target without colours: an object, item or spell; empty for some buttons. */
		String target;
		String option;
		/** Item or sprite to picture it by; 0 when none. */
		int itemId;
		int spriteId;
		String objectIcon;
		List<ModelIcon.Mesh> iconModels;
	}

	private static final class IconSource
	{
		final TileObject object;
		/** A multiloc's base definition, whose current form may change in place. */
		final ObjectComposition multiloc;

		IconSource(TileObject object, ObjectComposition definition)
		{
			this.object = object;
			multiloc = definition != null && definition.getImpostorIds() != null ? definition : null;
		}
	}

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
		Widget widget = event.getMenuEntry().getWidget();
		if (widget == null && event.getParam1() > 0xFFFF)
		{
			Widget parent = client.getWidget(event.getParam1());
			widget = event.getParam0() >= 0 && parent != null ? parent.getChild(event.getParam0()) : parent;
		}
		String picked = key.continuesChain() ? MenuPicks.clicked(client, widget) : null;
		if (picked != null)
		{
			// The same as picking it by key.
			key = new ClickKey(ClickKey.Kind.PICK, WidgetUtil.componentToInterface(widget.getId()), picked, null);
		}
		int itemId = event.getItemId() > 0 ? event.getItemId() : shownOn(widget, Widget::getItemId);
		int spriteId = itemId > 0 ? 0 : shownOn(widget, Widget::getSpriteId);
		boolean objectPicture = key.getKind() == ClickKey.Kind.OBJECT && itemId <= 0 && spriteId <= 0;
		String objectIcon = objectPicture ? savedObjectIcon(key.getId()) : null;
		List<ModelIcon.Mesh> iconModels = objectPicture && objectIcon == null ? triggerModels(key) : List.of();
		labels.put(key, new Label(name, event.getMenuOption(), itemId, spriteId, objectIcon, iconModels));
		clicked(key, name, tick);
	}

	/** All destinations from the same source object can reuse the picture it already has. */
	private String savedObjectIcon(int objectId)
	{
		for (Destination destination : book.getDestinations())
		{
			if (destination.getIcon() == null)
			{
				continue;
			}
			for (String trigger : destination.getTriggers().keySet())
			{
				ClickKey root = RouteBook.clicks(trigger).get(0);
				if (root.getKind() == ClickKey.Kind.OBJECT && root.getId() == objectId)
				{
					return destination.getIcon();
				}
			}
		}
		return null;
	}

	/** Keep the clicked object's geometry long enough to learn whether the click led somewhere. */
	private List<ModelIcon.Mesh> triggerModels(ClickKey key)
	{
		TileObject object = find(new ObjectSnapshot(key.getId(), key.getLocation()));
		return object == null ? List.of() : ModelIcon.snapshot(SceneReader.rawModels(object));
	}

	/**
	 * The item or sprite a button or one of its children shows, as a worn-equipment slot or a spell; 0 for none.
	 */
	private static int shownOn(Widget w, ToIntFunction<Widget> id)
	{
		if (w == null)
		{
			return 0;
		}
		int own = id.applyAsInt(w);
		if (own > 0)
		{
			return own;
		}
		Widget[] children = w.getDynamicChildren();
		for (Widget c : children == null ? new Widget[0] : children)
		{
			int shown = id.applyAsInt(c);
			if (shown > 0)
			{
				return shown;
			}
		}
		return 0;
	}

	/** Returns whether to queue a read once the scripts finish populating the newly opened interfaces. */
	boolean widgetLoaded(int group)
	{
		opened.remove(group);
		opened.put(group, client.getTickCount());
		menuEntries.remove(group);
		if (tracker.getPending().isEmpty())
		{
			return false;
		}
		boolean schedule = pendingMenuReads.isEmpty();
		pendingMenuReads.add(group);
		return schedule;
	}

	void widgetClosed(int group)
	{
		scriptedRows.keySet().removeIf(row -> WidgetUtil.componentToInterface(row.getId()) == group);
	}

	/** Remember which widget displays the chosen row when the game builds a teleport menu. */
	void menuRowCreated(int scriptId)
	{
		Widget caption;
		Widget resume;
		switch (scriptId)
		{
			case MENU_CREATE_ENTRY:
			case MENU_NEW_CREATE_ENTRY:
				caption = client.getScriptActiveWidget();
				resume = caption;
				break;
			case NEXUS_CREATE_ROW:
			case JEWELLERY_BOX_CREATE_BUTTON:
				caption = client.getScriptActiveWidget();
				resume = client.getScriptDotWidget();
				break;
			default:
				return;
		}
		if (resume != null && caption != null)
		{
			scriptedRows.put(resume, caption);
		}
	}

	/** Refreshes menus after their load scripts run, in one batch for a burst of widget events. */
	void readOpenedMenus()
	{
		if (!tracker.getPending().isEmpty())
		{
			int since = tracker.getPendingClickTick();
			for (int group : pendingMenuReads)
			{
				readMenu(group, since);
			}
		}
		pendingMenuReads.clear();
	}

	/** Refresh the visible entries on a tick or keypress, since scripts can also change an open menu in place. */
	void readMenus()
	{
		menuEntries.clear();
		if (tracker.getPending().isEmpty())
		{
			return;
		}
		int since = tracker.getPendingClickTick();
		for (int group : opened.keySet())
		{
			readMenu(group, since);
		}
	}

	private void readMenu(int group, int since)
	{
		if (opened.getOrDefault(group, -1) < since)
		{
			return;
		}
		Map<Character, String> entries = MenuPicks.entries(client, group);
		if (!entries.isEmpty())
		{
			menuEntries.put(group, entries);
		}
	}

	/**
	 * A key typed while a menu opened by the clicks so far is up, as "1" for "1: Varrock": a pick no menu event
	 * reports.
	 */
	boolean keyTyped(char c)
	{
		if (tracker.getPending().isEmpty())
		{
			return false;
		}
		Map<Integer, Map<Character, String>> read = new HashMap<>(menuEntries);
		readMenus();
		read.putAll(menuEntries);
		for (Map.Entry<Integer, Map<Character, String>> e : read.entrySet())
		{
			String picked = e.getValue().get(Character.toLowerCase(c));
			if (picked != null && opened.getOrDefault(e.getKey(), -1) >= tracker.getPendingClickTick())
			{
				return pick(e.getKey(), picked);
			}
		}
		return false;
	}

	/** A custom hotkey can resume a menu row directly, before replacing its caption with "Please wait...". */
	boolean scriptedMenuPick(ScriptPreFired event)
	{
		if (event.getScriptId() != RESUME_PAUSE_BUTTON_SCRIPT)
		{
			return false;
		}
		ScriptEvent script = event.getScriptEvent();
		Object[] args = script == null ? null : script.getArguments();
		if (args == null || args.length != 3 || !(args[1] instanceof Integer) || !(args[2] instanceof Integer)
			|| (int) args[2] < 0)
		{
			return false;
		}
		int component = (int) args[1];
		int group = WidgetUtil.componentToInterface(component);
		if (tracker.getPending().isEmpty() || opened.getOrDefault(group, -1) < tracker.getPendingClickTick())
		{
			return false;
		}
		Widget parent = client.getWidget(component);
		Widget caption = parent == null ? null : scriptedRows.get(parent.getChild((int) args[2]));
		if (caption == null || caption.isHidden())
		{
			return false;
		}
		String destination = MenuPicks.destination(caption);
		if (destination.isEmpty() || !pick(group, destination))
		{
			return false;
		}
		log.debug("Observed scripted teleport menu selection: {}", destination);
		return true;
	}

	private boolean pick(int group, String picked)
	{
		ClickKey key = new ClickKey(ClickKey.Kind.PICK, group, picked, null);
		List<ClickKey> pending = tracker.getPending();
		if (!pending.isEmpty() && key.equals(pending.get(pending.size() - 1)))
		{
			return false;
		}
		labels.put(key, new Label(picked, picked, 0, 0, null, List.of()));
		clicked(key, picked, client.getTickCount());
		return true;
	}

	private void clicked(ClickKey key, String name, int tick)
	{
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
		LearnMode mode = config.learning();
		if (key.getKind() != ClickKey.Kind.OBJECT || landedAt == null || firstClickTaken
			|| tick - lastLanded.getTick() > FIRST_CLICK_TICKS || mode == LearnMode.OFF)
		{
			return;
		}
		firstClickTaken = true;
		Target target = book.firstClick(landedAt, key, baseId(key.getId(), key.getLocation()), name,
			mode == LearnMode.SUGGEST, System.currentTimeMillis());
		if (target != null)
		{
			snapshot(target, lastLanded.getLanding());
			log.debug("Learned target {} at {}", target, landedAt.getName());
			if (target.getState() == Target.State.SUGGESTED)
			{
				mention(target);
			}
			else
			{
				say("Pre-Hover will now show " + name + " when you arrive via " + landedAt.getName() + ".");
			}
		}
		save();
	}

	/** Tells the player, who is at its destination, how to take up a suggestion. */
	private void mention(Target suggestion)
	{
		if (!config.suggestInChat())
		{
			return;
		}
		suggestion.setMentions(suggestion.getMentions() + 1);
		say("Pre-Hover: you usually click " + suggestion.getName() + " first here. Add it under New in the"
			+ " Pre-Hover side panel.");
	}

	private void say(String message)
	{
		chat.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(message)
			.build());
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
		List<ClickKey> unpicked = new ArrayList<>(arrival.getTrigger());
		unpicked.removeIf(k -> k.getKind() == ClickKey.Kind.PICK);
		if (d.getName() == null || unpicked.size() < arrival.getTrigger().size() && d.getName().equals(name(unpicked)))
		{
			// New, or named before its pick was seen.
			d.setName(name(arrival.getTrigger()));
		}
		Label root = labels.get(arrival.getTrigger().get(0));
		if (root != null && d.getIconItemId() == 0 && d.getIconSpriteId() == 0)
		{
			d.setIconItemId(root.getItemId());
			d.setIconSpriteId(root.getSpriteId());
			if (d.getIconItemId() == 0 && d.getIconSpriteId() == 0 && d.getIcon() == null)
			{
				if (root.getObjectIcon() != null)
				{
					d.setIcon(root.getObjectIcon());
				}
				else if (!root.getIconModels().isEmpty())
				{
					d.setIcon(ModelIcon.png(root.getIconModels(), client.getTextureProvider()));
				}
			}
		}
		if (arrival.getReason() == Arrival.Reason.LOADING)
		{
			d.setStandIn(arrival.getStandIn());
		}
		survey(d, arrival.getLanding());
		book.expireSuggestions(System.currentTimeMillis());
		for (Target t : book.targetsOf(d))
		{
			if (book.shown(t))
			{
				snapshot(t, arrival.getLanding());
			}
			else if (t.getState() == Target.State.SUGGESTED && t.getMentions() == 1)
			{
				// Once more, the first time back.
				mention(t);
			}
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

	/** "Portal Nexus > Varrock", "Teleport to House", "Ardougne cloak 4 (Farm Teleport)". The panel's font has no arrows. */
	private String name(List<ClickKey> chain)
	{
		ClickKey root = chain.get(0);
		Label label = labels.get(root);
		String thing = label == null || label.getTarget().isEmpty() ? null : label.getTarget();
		StringBuilder name = new StringBuilder(thing == null ? root.getOption() : thing);
		boolean picked = false;
		for (ClickKey k : chain)
		{
			if (k.getKind() == ClickKey.Kind.PICK)
			{
				name.append(" > ").append(k.getOption());
				picked = true;
			}
		}
		if (!picked && thing != null && !PLAIN_OPTIONS.contains(label.getOption()))
		{
			name.append(" (").append(label.getOption()).append(')');
		}
		return name.toString();
	}

	void tick(Player player)
	{
		readMenus();
		WorldPoint world = player.getWorldLocation();
		tracker.tick(client.getTickCount(), tile(world), keyTile(world, player.getLocalLocation()));
		if (client.getGameState() == GameState.LOGGED_IN && refreshIcons())
		{
			save();
		}
	}

	void sceneLoading()
	{
		iconSources.clear();
		scriptedRows.clear();
		findIconSources = true;
	}

	/** Find representative objects once per scene, then check the current form of the ones that can morph. */
	private boolean refreshIcons()
	{
		boolean changed = false;
		for (Target target : book.getTargets())
		{
			IconSource source = iconSources.get(target.getId());
			if (source == null && findIconSources)
			{
				for (ObjectSnapshot snapshot : target.getObjects())
				{
					TileObject object = find(snapshot);
					if (object != null)
					{
						source = iconSource(target, object);
						break;
					}
				}
			}
			if (source != null)
			{
				changed |= refreshIcon(target, source);
			}
		}
		findIconSources = false;
		return changed;
	}

	private IconSource iconSource(Target target, TileObject object)
	{
		IconSource source = iconSources.get(target.getId());
		if (source == null || source.object != object)
		{
			source = new IconSource(object, client.getObjectDefinition(object.getId()));
			iconSources.put(target.getId(), source);
		}
		return source;
	}

	private boolean refreshIcon(Target target, IconSource source)
	{
		ObjectComposition form = source.multiloc == null ? null : source.multiloc.getImpostor();
		int id = source.multiloc == null ? source.object.getId() : form == null ? -1 : form.getId();
		if (id < 0 || target.getIcon() != null && Integer.valueOf(id).equals(picturedForms.get(target.getId())))
		{
			return false;
		}
		String png = ModelIcon.pngOfModels(SceneReader.rawModels(source.object), client.getTextureProvider());
		if (png == null)
		{
			return false;
		}
		picturedForms.put(target.getId(), id);
		if (png.equals(target.getIcon()))
		{
			return false;
		}
		target.setIcon(png);
		return true;
	}

	/**
	 * The route of a destination an arrival turned out to be for, when the clicks before it didn't tell (a pick nobody
	 * saw, a menu several places share). Null when it has nothing to show.
	 */
	RouteBook.Route routeOf(Arrival arrival)
	{
		Destination d = book.destinationFor(arrival.getTrigger(), arrival.getLanding());
		// Where the player landed is known now.
		return d == null || book.targetsAt(d).isEmpty() ? null
			: new RouteBook.Route(d, arrival.getTailTicks(), null, Map.of(arrival.getLanding().key(), 1));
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
		boolean first = true;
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
			if (first)
			{
				refreshIcon(target, iconSource(target, o));
				first = false;
			}
			// Older stores may hold the ID of a form a multiloc showed.
			s.setObjectId(o.getId());
			s.setRef(ref);
			s.setPoints(relative);
			keep(s, o, origin);
		}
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
		if (d == null || d.isHidden())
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
		String name = Text.removeTags(examine.getTarget());
		// Which way in it's for: where several land here, each has its own targets.
		String target = d.getName() == null ? examine.getTarget()
			: examine.getTarget() + ColorUtil.prependColorTag(" (via " + RouteBook.shortName(d.getName()) + ")",
				WAY_IN_COLOR);
		Target existing = book.targetWith(d, id, location);
		if (existing != null)
		{
			if (existing.getState() == Target.State.SUGGESTED)
			{
				addEntry(index, "Pre-hover: hide", target, e -> setState(existing, Target.State.HIDDEN));
			}
			boolean on = existing.getState() == Target.State.ON;
			addEntry(index, on ? "Pre-hover off" : "Pre-hover", target,
				e -> setState(existing, on ? Target.State.OFF : Target.State.ON));
			return;
		}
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
			List<Destination> here = book.destinationsNear(keyTile(player.getWorldLocation(),
				player.getLocalLocation()));
			if (!here.isEmpty())
			{
				// Each way in has its own targets: the one the player came by.
				return here.contains(landedAt) ? landedAt : here.get(0);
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

	/** As in the side panel: off keeps it with its style, and taking up or restoring a suggestion turns it on. */
	private void setState(Target target, Target.State state)
	{
		target.setState(state);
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
