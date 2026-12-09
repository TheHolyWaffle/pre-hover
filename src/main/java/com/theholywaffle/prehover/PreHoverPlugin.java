package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.inject.Provides;
import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.Clickbox;
import com.theholywaffle.prehover.projection.FocalPointCalibration;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.PlacedModel;
import com.theholywaffle.prehover.projection.Snapshot;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.awt.Shape;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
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
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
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

	@Getter
	private FocalPointCalibration calibration;
	private CameraState lastFrameCamera;
	private int stillFrames;
	private WorldPoint lastTile;
	private int stillTicks;
	private boolean calibratedThisStill;

	@Getter
	private Routes routes;
	private RouteBook.Route route;
	private List<Target> routeTargets;
	/** The target's objects that are in the loaded scene. */
	private List<TileObject> routeObjects;
	private WorldPoint routeLanding;
	private int routeArrivalTick;
	private Prediction lastShown;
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
		routes = new Routes(client, config, configManager, gson, chatMessageManager);
		clearRoute();
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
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
	}

	/**
	 * The current route's target as it will look when the player clicks it after arriving, for this frame. When it
	 * can't be worked out for a moment (the game is loading, the live object isn't drawn yet) the last one stays.
	 */
	public Prediction predict()
	{
		if (route == null)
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
			if (landed == null || landed.getTick() != routeArrivalTick)
			{
				// Until the player stands still the camera may still move (the POH settles a tick after the load),
				// so the box from before arrival stays.
				return null;
			}
			Shape live = liveClickbox();
			return live == null ? null : new Prediction(first, routeLanding, null, live);
		}
		WorldView worldView = client.getTopLevelWorldView();
		LocalPoint local = routeLanding == null ? null : SceneReader.local(worldView, routeLanding);
		CameraState now = SceneReader.camera(client);
		FocalPointModel model = calibration.getModel();
		if (local == null || routeObjects.isEmpty())
		{
			Shape shape = snapshotShape(now, model);
			return shape == null ? null : new Prediction(null, routeLanding, now, shape);
		}
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return null;
		}
		FocalPointModel.Ground ground = SceneReader.ground(client, worldView, routeLanding.getPlane());
		List<PlacedModel> models = new ArrayList<>();
		for (TileObject o : routeObjects)
		{
			models.addAll(SceneReader.models(o));
		}
		FocalPointModel.Approach approach;
		double msUntil;
		LocalPoint departure = departure(worldView);
		if (departure != null)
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
		}
		if (config.aimTiming() == AimTiming.CAMERA_SETTLED)
		{
			CameraState settled = model.cameraAfterArrival(now, approach, msUntil, local.getX(), local.getY(), ground,
				Double.POSITIVE_INFINITY);
			Shape clickbox = clickbox(settled, models);
			return clickbox == null ? null : new Prediction(first, routeLanding, settled, clickbox);
		}

		CameraState typical = null;
		Shape typicalBox = null;
		Area stays = null;
		for (double ms : new double[]{CLICK_EARLIEST_MS, CLICK_TYPICAL_MS, CLICK_LATEST_MS})
		{
			CameraState camera = model.cameraAfterArrival(now, approach, msUntil, local.getX(), local.getY(), ground,
				ms);
			Shape box = clickbox(camera, models);
			if (box == null)
			{
				return null;
			}
			if (ms == CLICK_TYPICAL_MS)
			{
				typical = camera;
				typicalBox = box;
			}
			if (stays == null)
			{
				stays = new Area(box);
			}
			else
			{
				stays.intersect(new Area(box));
			}
		}
		return new Prediction(first, routeLanding, typical, stays.isEmpty() ? typicalBox : stays);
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
	 * The target from its snapshots, for a destination whose scene isn't loaded: a teleport snaps the camera onto the
	 * landing tile, so each snapshot is seen from there.
	 */
	private Shape snapshotShape(CameraState now, FocalPointModel model)
	{
		Destination d = route.getDestination();
		Tile landing = d.mostLanded();
		if (landing == null)
		{
			return null;
		}
		Area union = null;
		for (ObjectSnapshot o : snapshots())
		{
			if (!o.hasShape())
			{
				continue;
			}
			Tile ref = o.getRef();
			Integer ground = d.getGround().get(landing.key());
			if (ground == null)
			{
				ground = d.getGround().getOrDefault(ref.key(), 0);
			}
			List<float[]> points = new ArrayList<>(o.getPoints().length);
			for (int[] p : o.getPoints())
			{
				points.add(new float[]{p[0], p[1], p[2]});
			}
			Shape hull = Snapshot.hull(now, Snapshot.seenFrom(points, now, model,
				(landing.getX() - ref.getX()) * Perspective.LOCAL_TILE_SIZE,
				(landing.getY() - ref.getY()) * Perspective.LOCAL_TILE_SIZE, ground));
			if (hull == null)
			{
				continue;
			}
			if (union == null)
			{
				union = new Area(hull);
			}
			else
			{
				union.add(new Area(hull));
			}
		}
		return union;
	}

	/** Where the player stood when this route's transition moved them last time, if it's in the scene. */
	private LocalPoint departure(WorldView worldView)
	{
		Tile tile = route.getDeparture();
		if (tile == null)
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

	@Provides
	PreHoverConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PreHoverConfig.class);
	}
}
