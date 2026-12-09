package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.Provides;
import com.theholywaffle.prehover.landing.LandingArea;
import com.theholywaffle.prehover.landing.LandingWeights;
import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.Clickbox;
import com.theholywaffle.prehover.projection.FocalPointCalibration;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.PlacedModel;
import com.theholywaffle.prehover.projection.Snapshot;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Pre-Hover",
	description = "Highlights chosen objects during teleports and loading transitions",
	tags = {"teleport", "highlight", "loading", "transition", "hover"}
)
public class PreHoverPlugin extends Plugin
{
	/** Calibrate only once the camera has stopped easing for this many frames. */
	private static final int STILL_FRAMES = 15;
	private static final int STILL_TICKS = 2;
	/** Give up on a route that hasn't arrived within this many ticks of the click. */
	private static final int ROUTE_TIMEOUT_TICKS = 30;
	/** Keep drawing this long after arrival, so the click can land. */
	private static final int SHOW_AFTER_ARRIVAL_TICKS = 3;
	/**
	 * When fast clicks land after arrival, in ms. The camera is still sliding then, so aim where the target stays
	 * from the earliest to the latest, or at the typical one when it moves further than that.
	 */
	private static final double CLICK_EARLIEST_MS = 50;
	private static final double CLICK_TYPICAL_MS = 150;
	private static final double CLICK_LATEST_MS = 300;
	private static final double TICK_MS = 600;
	private static final int NAV_PRIORITY = 7;
	/** Local units per ms, walking and running. */
	private static final double WALK_SPEED = 128 / TICK_MS;
	private static final double RUN_SPEED = 256 / TICK_MS;

	@Inject
	private Client client;

	@Inject
	private PreHoverConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private PreHoverOverlay overlay;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Gson gson;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ClientThread clientThread;

	@Getter
	private FocalPointCalibration calibration;
	private CameraState lastFrameCamera;
	private int stillFrames;
	private WorldPoint lastTile;
	private int stillTicks;
	private boolean calibratedThisStill;

	@Getter
	private Routes routes;
	private PreHoverPanel panel;
	private NavigationButton navButton;
	/** The routes as JSON at the last change, for export from the Swing thread. */
	private volatile String routesJson;
	private RouteBook.Route route;
	private List<Target> routeTargets;
	/** The target's objects that are in the loaded scene. */
	private List<TileObject> routeObjects;
	private WorldPoint routeLanding;
	private int routeArrivalTick;
	private Prediction lastShown;
	/** What the last aim was worked out from, and the aim, to keep it still. */
	private List<Object> aimKey;
	private Point2D lastAim;
	private Arrival handledArrival;
	/** A fade or loading interface covers the scene; only overlays above widgets are visible. */
	private boolean fading;
	/** Tiles the player moved on the last tick: 2 when running. */
	private int stepTiles;
	private long tickMs;

	@Override
	protected void startUp()
	{
		calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		lastFrameCamera = null;
		stillFrames = 0;
		lastTile = null;
		stillTicks = 0;
		calibratedThisStill = false;
		fading = false;
		routeObjects = List.of();
		routeTargets = List.of();
		stepTiles = 0;
		tickMs = System.currentTimeMillis();
		handledArrival = null;
		panel = new PreHoverPanel(new PanelActions());
		navButton = NavigationButton.builder()
			.tooltip("Pre-Hover")
			.icon(icon())
			.priority(NAV_PRIORITY)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		routes = new Routes(client, config, configManager, gson, chatMessageManager, this::refreshPanel);
		clientThread.invokeLater(this::refreshPanel);
		clearRoute();
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		clientToolbar.removeNavigation(navButton);
		clearRoute();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			// TileObjects don't survive a scene load.
			routeObjects = List.of();
			lastTile = null;
			routes.getTracker().loading();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (isFade(event.getGroupId()))
		{
			fading = true;
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		if (isFade(event.getGroupId()))
		{
			fading = false;
		}
	}

	private static boolean isFade(int group)
	{
		return group == InterfaceID.FADE_OVERLAY || group == InterfaceID.POH_LOADING;
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		CameraState camera = SceneReader.camera(client);
		if (camera.equals(lastFrameCamera))
		{
			stillFrames++;
		}
		else
		{
			stillFrames = 0;
			calibratedThisStill = false;
		}
		lastFrameCamera = camera;
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		Player player = client.getLocalPlayer();
		if (event.getActor() != player || player == null)
		{
			return;
		}
		if (player.getAnimation() == -1)
		{
			routes.getTracker().animationEnded(client.getTickCount());
		}
		else
		{
			routes.getTracker().animationStarted(client.getTickCount(), player.getSpotAnims().iterator().hasNext());
		}
	}

	@Subscribe
	public void onGraphicChanged(GraphicChanged event)
	{
		Player player = client.getLocalPlayer();
		if (event.getActor() == player && player != null)
		{
			routes.getTracker().spotAnimChanged(player.getSpotAnims().iterator().hasNext());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		tickMs = System.currentTimeMillis();
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint tile = player.getWorldLocation();
		if (tile.equals(lastTile))
		{
			stillTicks++;
			stepTiles = 0;
		}
		else
		{
			stepTiles = lastTile == null || lastTile.getPlane() != tile.getPlane() ? 0 : lastTile.distanceTo2D(tile);
			stillTicks = 0;
			calibratedThisStill = false;
		}
		lastTile = tile;
		calibrate(player);
		routes.tick(player);
		updateRoute();
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		routes.menuEntryAdded(event);
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		routes.clicked(event);
		updateRoute();
	}

	private void calibrate(Player player)
	{
		LocalPoint local = player.getLocalLocation();
		if (calibratedThisStill || stillTicks < STILL_TICKS || stillFrames < STILL_FRAMES || local == null)
		{
			return;
		}
		calibratedThisStill = true;
		int ground = SceneReader.ground(client, local, client.getTopLevelWorldView().getPlane());
		FocalPointCalibration.Measurement m = calibration.offer(lastFrameCamera, local.getX(), local.getY(), ground);
		if (m != null)
		{
			log.debug("Calibration {}: {}", m.isAccepted() ? "accepted" : "rejected", calibration.getModel());
		}
	}

	private void updateRoute()
	{
		int tick = client.getTickCount();
		Arrival arrival = routes.getLastArrival();
		if (arrival != null && arrival != handledArrival)
		{
			handledArrival = arrival;
			if (route != null)
			{
				routeArrivalTick = arrival.getTick();
			}
		}
		if (routeArrivalTick >= 0)
		{
			boolean clickedOn = !routes.getTracker().getPending().isEmpty()
				&& routes.getTracker().getPendingClickTick() > routeArrivalTick;
			// The scene stays black for a few ticks after some arrivals; the marker is all the player sees then.
			if (clickedOn || !fading && tick - routeArrivalTick > SHOW_AFTER_ARRIVAL_TICKS)
			{
				clearRoute();
			}
			else
			{
				if (!routeTargets.isEmpty() && routeObjects.isEmpty())
				{
					// After a scene load the target is only now in the scene.
					routeObjects = find(routeTargets);
					routeLanding = landing(route.getDestination());
				}
				return;
			}
		}

		RouteBook.Route next = routes.predict();
		if (next == null || tick - routes.getTracker().getPendingClickTick() > ROUTE_TIMEOUT_TICKS)
		{
			clearRoute();
			return;
		}
		if (route == null || next.getDestination() != route.getDestination() || routeTargets.isEmpty())
		{
			List<Target> targets = routes.getBook().targetsAt(next.getDestination());
			routeTargets = targets;
			routeObjects = find(targets);
			lastShown = null;
			aimKey = null;
			lastAim = null;
			routeLanding = landing(next.getDestination());
		}
		route = next;
	}

	/** The tile most arrivals at {@code d} landed on, in today's world coordinates. */
	private WorldPoint landing(Destination d)
	{
		String best = null;
		int bestCount = 0;
		for (Map.Entry<String, Integer> e : d.getLandings().entrySet())
		{
			if (e.getValue() > bestCount)
			{
				best = e.getKey();
				bestCount = e.getValue();
			}
		}
		List<WorldPoint> tiles = best == null ? List.of() : routes.worldTiles(Tile.parse(best));
		return tiles.isEmpty() ? null : tiles.get(0);
	}

	private void clearRoute()
	{
		route = null;
		routeTargets = List.of();
		routeObjects = List.of();
		routeLanding = null;
		routeArrivalTick = -1;
		lastShown = null;
		aimKey = null;
		lastAim = null;
	}

	/**
	 * The current route's target as it will look when the player clicks it after arriving, for this frame. When it
	 * can't be worked out for a moment (the game is loading, the live object isn't drawn yet) the last one stays.
	 */
	public Prediction predict()
	{
		if (route == null || routeTargets.isEmpty())
		{
			return null;
		}
		Prediction p = computePrediction();
		if (p != null)
		{
			lastShown = p;
		}
		return lastShown;
	}

	private Prediction computePrediction()
	{
		if (route == null || routeTargets.isEmpty())
		{
			return null;
		}
		TileObject first = routeObjects.isEmpty() ? null : routeObjects.get(0);
		if (routeArrivalTick >= 0)
		{
			Arrival landed = routes.getLastLanded();
			Arrival arrival = routes.getLastArrival();
			boolean loaded = arrival != null && arrival.getReason() == Arrival.Reason.LOADING;
			if (loaded && (landed == null || landed.getTick() != routeArrivalTick))
			{
				// After a load the player may still be moved (the POH settles a tick later), so the box from
				// before arrival stays until they stand still.
				return null;
			}
			Shape live = liveClickbox();
			return live == null ? null : new Prediction(first, routeLanding, null, live, null, 1, Set.of());
		}
		WorldView worldView = client.getTopLevelWorldView();
		CameraState now = SceneReader.camera(client);
		FocalPointModel model = calibration.getModel();
		boolean live = !routeObjects.isEmpty() && routeLanding != null
			&& SceneReader.local(worldView, routeLanding) != null;
		FocalPointModel.Approach approach = null;
		double msUntil = 0;
		boolean departureKnown = false;
		if (live)
		{
			Player player = client.getLocalPlayer();
			if (player == null)
			{
				return null;
			}
			LocalPoint departure = departure(worldView);
			departureKnown = departure != null;
			if (departureKnown)
			{
				// The camera settles on the tile the transition starts from while it plays. Predicting from there
				// keeps the box still while the player walks up to it.
				approach = FocalPointModel.Approach.standingAt(departure.getX(), departure.getY());
				msUntil = route.getTailTicks() * TICK_MS;
			}
			else
			{
				approach = approach(player);
				msUntil = msUntilArrival(approach);
				if (approach.getWalkMs() <= 0)
				{
					// Casting where they stand: the camera settles on their tile before the transition moves them,
					// so predict from there. Counting down the time left instead makes the box drift every frame.
					LocalPoint tile = SceneReader.local(worldView, player.getWorldLocation());
					if (tile != null)
					{
						approach = FocalPointModel.Approach.standingAt(tile.getX(), tile.getY());
						msUntil = route.getTailTicks() * TICK_MS;
						departureKnown = true;
					}
				}
			}
		}

		// Snapshots and predictions from a fixed tile don't depend on where the camera is, only how it's turned.
		List<Object> key = List.of(now.getPitch(), now.getYaw(), now.getScale(), now.getViewportX(),
			now.getViewportY(), now.getViewportWidth(), now.getViewportHeight(), model, live, config.aimTiming(),
			route.getDestination().getId(), route.getDestination().arrivals(), routeTargets.size(), routeObjects.size(),
			live ? List.of(Math.round(approach.getFromX()), Math.round(approach.getFromY()),
				Math.round(approach.getToX()), Math.round(approach.getToY()),
				departureKnown ? 0 : Math.round(msUntil / 20)) : List.of());
		if (key.equals(aimKey) && lastShown != null && !lastShown.isLive())
		{
			return lastShown;
		}
		List<Tile> tiles = new ArrayList<>();
		List<LandingArea.Landing> landings = live ? liveLandings(worldView, now, model, approach, msUntil, tiles)
			: snapshotLandings(now, model, tiles);
		LandingArea.Result result = LandingArea.solve(landings);
		if (result == null)
		{
			return null;
		}
		Point2D aim = result.getAim();
		// Hold the aim still unless the new one is clearly better.
		List<LandingArea.Landing> aimable = result.getAimable();
		if (lastAim != null && LandingArea.score(aimable, lastAim.getX(), lastAim.getY())
			>= LandingArea.SAFE_SHARE * LandingArea.score(aimable, aim.getX(), aim.getY()))
		{
			aim = lastAim;
		}
		lastAim = aim;
		aimKey = key;
		return new Prediction(routeObjects.isEmpty() ? null : routeObjects.get(0), routeLanding, now,
			result.getSafeRegion(), aim, result.getCoverage(), covered(landings, tiles, aim));
	}

	/** The landing tiles from which clicking {@code aim} hits a target at most click moments. */
	private static Set<Tile> covered(List<LandingArea.Landing> landings, List<Tile> tiles, Point2D aim)
	{
		Map<Tile, int[]> votes = new LinkedHashMap<>();
		for (int i = 0; i < landings.size(); i++)
		{
			int[] v = votes.computeIfAbsent(tiles.get(i), t -> new int[2]);
			v[1]++;
			for (LandingArea.Candidate c : landings.get(i).getCandidates())
			{
				if (c.getShape().contains(aim))
				{
					v[0]++;
					break;
				}
			}
		}
		Set<Tile> out = new LinkedHashSet<>();
		votes.forEach((t, v) ->
		{
			if (2 * v[0] > v[1])
			{
				out.add(t);
			}
		});
		return out;
	}

	/** The click moments to aim for after arrival: fast clicks land 50-300 ms in, or wait for the camera. */
	private double[] clickMoments()
	{
		return config.aimTiming() == AimTiming.CAMERA_SETTLED
			? new double[]{Double.POSITIVE_INFINITY}
			: new double[]{CLICK_EARLIEST_MS, CLICK_TYPICAL_MS, CLICK_LATEST_MS};
	}

	/**
	 * For each landing tile in the scene and each click moment, where every live target object will be. The click
	 * moments share the tile's weight, so a spot that holds through all of them counts fully.
	 */
	private List<LandingArea.Landing> liveLandings(WorldView worldView, CameraState now, FocalPointModel model,
		FocalPointModel.Approach approach, double msUntil, List<Tile> tilesOut)
	{
		Destination d = route.getDestination();
		List<List<PlacedModel>> models = new ArrayList<>();
		for (TileObject o : routeObjects)
		{
			models.add(SceneReader.models(o));
		}
		double[] moments = clickMoments();
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (Map.Entry<Tile, Double> e : LandingWeights.of(d.getLandings(), d.getBlocked(), d.getGround().keySet())
			.entrySet())
		{
			List<WorldPoint> tiles = routes.worldTiles(e.getKey());
			LocalPoint local = tiles.isEmpty() ? null : SceneReader.local(worldView, tiles.get(0));
			if (local == null)
			{
				continue;
			}
			FocalPointModel.Ground ground = SceneReader.ground(client, worldView, tiles.get(0).getPlane());
			double[] utility = utilities(local);
			for (double ms : moments)
			{
				CameraState camera = model.cameraAfterArrival(now, approach, msUntil, local.getX(), local.getY(),
					ground, ms);
				List<LandingArea.Candidate> candidates = new ArrayList<>();
				for (int j = 0; j < routeObjects.size(); j++)
				{
					Shape box = clickbox(camera, models.get(j));
					if (box != null)
					{
						candidates.add(new LandingArea.Candidate(box, utility[j]));
					}
				}
				landings.add(new LandingArea.Landing(e.getValue() / moments.length, candidates));
				tilesOut.add(e.getKey());
			}
		}
		return landings;
	}

	/** How good each live object is from a landing: the nearest is 1, farther ones need extra walking. */
	private double[] utilities(LocalPoint landing)
	{
		double[] tiles = new double[routeObjects.size()];
		double nearest = Double.MAX_VALUE;
		for (int j = 0; j < tiles.length; j++)
		{
			LocalPoint o = routeObjects.get(j).getLocalLocation();
			tiles[j] = Math.max(Math.abs(o.getX() - landing.getX()), Math.abs(o.getY() - landing.getY()))
				/ (double) Perspective.LOCAL_TILE_SIZE;
			nearest = Math.min(nearest, tiles[j]);
		}
		double[] utility = new double[tiles.length];
		for (int j = 0; j < tiles.length; j++)
		{
			utility[j] = 1 / (1 + 0.5 * (tiles[j] - nearest) / 2);
		}
		return utility;
	}

	private List<TileObject> find(List<Target> targets)
	{
		List<TileObject> out = new ArrayList<>();
		for (Target t : targets)
		{
			out.addAll(routes.find(t));
		}
		return out;
	}

	private List<ObjectSnapshot> snapshots()
	{
		List<ObjectSnapshot> out = new ArrayList<>();
		for (Target t : routeTargets)
		{
			out.addAll(t.getObjects());
		}
		return out;
	}

	private Shape liveClickbox()
	{
		Area union = null;
		for (TileObject o : routeObjects)
		{
			Shape s = o.getClickbox();
			if (s == null)
			{
				continue;
			}
			if (union == null)
			{
				union = new Area(s);
			}
			else
			{
				union.add(new Area(s));
			}
		}
		return union;
	}

	/**
	 * For each landing tile, the target objects from their snapshots, for a destination whose scene isn't loaded: a
	 * teleport snaps the camera onto the landing tile, so each snapshot is seen from there.
	 */
	private List<LandingArea.Landing> snapshotLandings(CameraState now, FocalPointModel model, List<Tile> tilesOut)
	{
		Destination d = route.getDestination();
		List<ObjectSnapshot> objects = new ArrayList<>();
		for (ObjectSnapshot o : snapshots())
		{
			if (o.hasShape())
			{
				objects.add(o);
			}
		}
		List<LandingArea.Landing> landings = new ArrayList<>();
		Tile mostLanded = d.mostLanded();
		for (Map.Entry<Tile, Double> e : LandingWeights.of(d.getLandings(), d.getBlocked(), d.getGround().keySet())
			.entrySet())
		{
			Tile landing = e.getKey();
			Integer ground = d.getGround().get(landing.key());
			if (ground == null)
			{
				ground = d.getGround().getOrDefault(mostLanded.key(), 0);
			}
			Tile nearest = null;
			for (ObjectSnapshot o : objects)
			{
				if (nearest == null || landing.chebyshev(o.getLocation()) < landing.chebyshev(nearest))
				{
					nearest = o.getLocation();
				}
			}
			List<LandingArea.Candidate> candidates = new ArrayList<>();
			for (ObjectSnapshot o : objects)
			{
				Tile ref = o.getRef();
				List<float[]> points = new ArrayList<>(o.getPoints().length);
				for (int[] p : o.getPoints())
				{
					points.add(new float[]{p[0], p[1], p[2]});
				}
				Shape hull = Snapshot.hull(now, Snapshot.seenFrom(points, now, model,
					(landing.getX() - ref.getX()) * Perspective.LOCAL_TILE_SIZE,
					(landing.getY() - ref.getY()) * Perspective.LOCAL_TILE_SIZE, ground));
				if (hull != null)
				{
					candidates.add(new LandingArea.Candidate(hull,
						LandingWeights.utility(landing, o.getLocation(), nearest)));
				}
			}
			landings.add(new LandingArea.Landing(e.getValue(), candidates));
			tilesOut.add(landing);
		}
		return landings;
	}

	/**
	 * Where the player stood when this route's transition moved them last time, if it's in the scene. Only for an
	 * object or NPC, which the player walks up to; a spell or item starts wherever they are.
	 */
	private LocalPoint departure(WorldView worldView)
	{
		Tile tile = route.getDeparture();
		List<ClickKey> pending = routes.getTracker().getPending();
		ClickKey.Kind kind = pending.isEmpty() ? null : pending.get(0).getKind();
		if (tile == null || kind != ClickKey.Kind.OBJECT && kind != ClickKey.Kind.NPC)
		{
			return null;
		}
		List<WorldPoint> tiles = routes.worldTiles(tile);
		return tiles.isEmpty() ? null : SceneReader.local(worldView, tiles.get(0));
	}

	/** Where the player walks before the transition starts: to the walk destination, if any. */
	private FocalPointModel.Approach approach(Player player)
	{
		LocalPoint from = player.getLocalLocation();
		LocalPoint to = client.getLocalDestinationLocation();
		// Clicking an object next to the player sets a destination on the object's tile without any walking.
		boolean moving = stepTiles > 0 || (from.getX() & 127) != 64 || (from.getY() & 127) != 64;
		if (to == null || to.equals(from) || !moving)
		{
			return FocalPointModel.Approach.standingAt(from.getX(), from.getY());
		}
		double speed = stepTiles >= 2 ? RUN_SPEED : WALK_SPEED;
		double distance = Math.hypot(to.getX() - from.getX(), to.getY() - from.getY());
		return new FocalPointModel.Approach(from.getX(), from.getY(), to.getX(), to.getY(), distance / speed);
	}

	/** Time until the transition moves the player: the walk there, then the learned delay after the last step. */
	private double msUntilArrival(FocalPointModel.Approach approach)
	{
		int tick = client.getTickCount();
		double startTick = approach.getWalkMs() > 0
			? tick + Math.ceil(approach.getWalkMs() / TICK_MS)
			: Math.max(routes.getTracker().getPendingClickTick(), routes.getTracker().getLastMoveTick());
		double ms = (startTick + route.getTailTicks() - tick) * TICK_MS - (System.currentTimeMillis() - tickMs);
		return Math.max(0, ms);
	}

	public static Shape clickbox(CameraState camera, List<PlacedModel> models)
	{
		if (models.size() == 1)
		{
			return Clickbox.of(camera, models.get(0));
		}
		Area union = null;
		for (PlacedModel m : models)
		{
			Shape s = Clickbox.of(camera, m);
			if (s != null)
			{
				if (union == null)
				{
					union = new Area(s);
				}
				else
				{
					union.add(new Area(s));
				}
			}
		}
		return union;
	}

	/** Sends a copy of the routes to the panel. Client thread. */
	private void refreshPanel()
	{
		String json = gson.toJson(routes.getBook());
		routesJson = json;
		SwingUtilities.invokeLater(() -> panel.show(gson.fromJson(json, RouteBook.class)));
	}

	/** The panel's changes, carried out on the client thread. */
	private class PanelActions implements PreHoverPanel.Actions
	{
		@Override
		public void rename(int destinationId, String name)
		{
			clientThread.invoke(() ->
			{
				Destination d = routes.getBook().destination(destinationId);
				if (d != null && !name.isBlank())
				{
					d.setName(name.trim());
					routes.save();
				}
			});
		}

		@Override
		public void setEnabled(int target, boolean enabled)
		{
			clientThread.invoke(() ->
			{
				List<Target> targets = routes.getBook().getTargets();
				if (target < targets.size())
				{
					targets.get(target).setEnabled(enabled);
					clearRoute();
					routes.save();
				}
			});
		}

		@Override
		public void removeTarget(int target)
		{
			clientThread.invoke(() ->
			{
				List<Target> targets = routes.getBook().getTargets();
				if (target < targets.size())
				{
					routes.getBook().remove(targets.get(target));
					clearRoute();
					routes.save();
				}
			});
		}

		@Override
		public void resetLandings(int destinationId)
		{
			clientThread.invoke(() ->
			{
				Destination d = routes.getBook().destination(destinationId);
				if (d != null)
				{
					routes.getBook().resetLandings(d);
					clearRoute();
					routes.save();
				}
			});
		}

		@Override
		public void forget(int destinationId)
		{
			clientThread.invoke(() ->
			{
				Destination d = routes.getBook().destination(destinationId);
				if (d != null)
				{
					routes.getBook().forget(d);
					clearRoute();
					routes.save();
				}
			});
		}

		@Override
		public String export()
		{
			return routesJson == null ? "{}" : routesJson;
		}

		@Override
		public String importJson(String json)
		{
			RouteBook imported;
			try
			{
				imported = gson.fromJson(json, RouteBook.class);
			}
			catch (JsonParseException e)
			{
				return "That isn't a Pre-Hover export.";
			}
			if (imported == null || imported.getDestinations() == null || imported.getTargets() == null)
			{
				return "That isn't a Pre-Hover export.";
			}
			clientThread.invoke(() ->
			{
				clearRoute();
				routes.replace(imported);
			});
			return null;
		}
	}

	/** A small target with a crosshair, drawn here so the plugin ships no image. */
	private static BufferedImage icon()
	{
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0, 220, 220));
		g.setStroke(new BasicStroke(1.5f));
		g.drawRect(2, 3, 11, 9);
		g.drawLine(8, 0, 8, 15);
		g.drawLine(0, 8, 15, 8);
		g.dispose();
		return image;
	}

	@Provides
	PreHoverConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PreHoverConfig.class);
	}
}
