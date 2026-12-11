package com.theholywaffle.prehover;

import com.google.gson.Gson;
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
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Value;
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
import net.runelite.api.events.MenuOpened;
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
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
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
	/** While walking, redo the aim once the player or the time left moves this far, in local units and ms. */
	private static final int AIM_KEY_UNITS = 32;
	private static final double AIM_KEY_MS = 100;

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

	@Inject
	private ColorPickerManager colorPickerManager;

	private FocalPointCalibration calibration;
	private CameraState lastFrameCamera;
	private int stillFrames;
	private WorldPoint lastTile;
	private int stillTicks;
	private boolean calibratedThisStill;

	private Routes routes;
	private NavigationButton navButton;
	private RouteBook.Route route;
	/** The route's targets, each aimed at on its own. */
	private List<Aimed> aimed;
	private WorldPoint routeLanding;
	private int routeArrivalTick;
	/** When the scene first showed after arrival; 0 until then. */
	private long visibleSinceMs;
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
		aimed = List.of();
		stepTiles = 0;
		tickMs = System.currentTimeMillis();
		PanelActions actions = new PanelActions(gson, clientThread::invoke, SwingUtilities::invokeLater, this::clearRoute);
		PreHoverPanel panel = new PreHoverPanel(actions, PreHoverPanel.swing(colorPickerManager));
		navButton = NavigationButton.builder()
			.tooltip("Pre-Hover")
			.icon(icon())
			.priority(NAV_PRIORITY)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		routes = new Routes(client, config, configManager, gson, chatMessageManager, actions::refresh, this::arrived);
		actions.attach(routes, panel);
		clientThread.invokeLater(() -> actions.refresh());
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
			// TileObjects and local points don't survive a scene load.
			for (Aimed a : aimed)
			{
				a.objects = List.of();
				a.liveTiles = List.of();
			}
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
	public void onMenuOpened(MenuOpened event)
	{
		routes.menuOpened();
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

	private void arrived(Arrival arrival)
	{
		if (route != null)
		{
			routeArrivalTick = arrival.getTick();
		}
	}

	private void updateRoute()
	{
		int tick = client.getTickCount();
		if (routeArrivalTick >= 0)
		{
			boolean clickedOn = !routes.getTracker().getPending().isEmpty()
				&& routes.getTracker().getPendingClickTick() > routeArrivalTick;
			if (clickedOn || shownAfterArrival() || tick - routeArrivalTick > ROUTE_TIMEOUT_TICKS)
			{
				clearRoute();
			}
			else
			{
				if (aimed.stream().anyMatch(a -> a.objects.isEmpty()))
				{
					// After a scene load the targets are only now in the scene.
					findRouteObjects();
					routeLanding = landing(route);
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
		if (route == null || next.getDestination() != route.getDestination()
			|| !next.getLandings().equals(route.getLandings()) || aimed.isEmpty())
		{
			List<Aimed> targets = new ArrayList<>();
			for (Target t : routes.getBook().targetsAt(next.getDestination()))
			{
				targets.add(new Aimed(t, plan(next, t)));
			}
			aimed = targets;
			findRouteObjects();
			resetAim();
			routeLanding = landing(next);
		}
		route = next;
	}

	/** The tile most of the route's arrivals landed on, in today's world coordinates. */
	private WorldPoint landing(RouteBook.Route r)
	{
		Tile t = Destination.mostLanded(r.getLandings());
		return t == null ? null : routes.worldTile(t);
	}

	private void clearRoute()
	{
		route = null;
		aimed = List.of();
		routeLanding = null;
		routeArrivalTick = -1;
		visibleSinceMs = 0;
		resetAim();
	}

	private void resetAim()
	{
		for (Aimed a : aimed)
		{
			a.aimKey = null;
			a.lastAim = null;
			a.lastShown = null;
		}
	}

	/**
	 * Each of the current route's targets as it will look when the player clicks it after arriving, for this frame.
	 * When one can't be worked out for a moment (the game is loading, the live object isn't drawn yet) its last one
	 * stays.
	 */
	public List<Prediction> predict()
	{
		if (route == null || aimed.isEmpty())
		{
			return List.of();
		}
		if (!fading)
		{
			swapInKeptModels();
		}
		if (routeArrivalTick >= 0 && shownAfterArrival())
		{
			return List.of();
		}
		if (routeArrivalTick < 0)
		{
			predictBeforeArrival(false);
		}
		else if (routes.getTracker().isSettlingAfterLoad() || aimed.stream().anyMatch(a -> a.modelsPending))
		{
			// The player stands on a stand-in tile until a load's arrival settles, and the loading screen may still be
			// up. Snapshots only depend on how the camera is turned, so keep following it.
			predictBeforeArrival(true);
		}
		else
		{
			// After arrival: the live clickbox.
			for (Aimed a : aimed)
			{
				Shape live = liveClickbox(a);
				if (live != null)
				{
					a.lastShown = new Prediction(a.target, null, live, null, 1);
				}
			}
		}
		List<Prediction> out = new ArrayList<>();
		for (Aimed a : aimed)
		{
			if (a.lastShown != null)
			{
				out.add(a.lastShown);
			}
		}
		return out;
	}

	/**
	 * Whether the marker has stayed long enough since arriving. The scene stays black for a few ticks after some
	 * arrivals; the marker is all the player sees then, so the time only starts once the scene shows.
	 */
	private boolean shownAfterArrival()
	{
		long nowMs = System.currentTimeMillis();
		if (fading)
		{
			visibleSinceMs = 0;
		}
		else if (visibleSinceMs == 0)
		{
			visibleSinceMs = nowMs;
		}
		return visibleSinceMs > 0 && nowMs - visibleSinceMs >= config.showAfterArrival();
	}

	/**
	 * Draws the clickbox instead of the hull for targets whose models were only seen during this transition. Called
	 * once no loading screen is up, so the change hides in the scene appearing.
	 */
	private void swapInKeptModels()
	{
		for (Aimed a : aimed)
		{
			if (a.modelsPending)
			{
				a.plan = plan(route, a.target);
				a.modelsPending = false;
				a.aimKey = null;
			}
		}
	}

	private RoutePlan plan(RouteBook.Route r, Target t)
	{
		return RoutePlan.of(r.getDestination(), r.getLandings(), t, routes::models);
	}

	/** {@code snapshotsOnly}: ignore the live objects, as their scene's player position isn't final yet. */
	private void predictBeforeArrival(boolean snapshotsOnly)
	{
		WorldView worldView = client.getTopLevelWorldView();
		CameraState now = SceneReader.camera(client);
		FocalPointModel model = calibration.getModel();
		boolean landingInScene = !snapshotsOnly && routeLanding != null
			&& SceneReader.local(worldView, routeLanding) != null;
		boolean anyLive = landingInScene && aimed.stream().anyMatch(a -> !a.objects.isEmpty());
		Lead lead = null;
		if (anyLive)
		{
			lead = lead(worldView);
			if (lead == null)
			{
				return;
			}
		}
		List<Object> key = aimKey(now, model, lead, snapshotsOnly);
		for (Aimed a : aimed)
		{
			List<Object> targetKey = List.of(key, a.objects.size());
			if (targetKey.equals(a.aimKey))
			{
				continue;
			}
			boolean live = landingInScene && !a.objects.isEmpty();
			LandingArea.Result result = LandingArea.solve(live ? liveLandings(a, now, model, lead)
				: snapshotLandings(a, now, model));
			// Unsolved (nothing on screen yet): tried again next frame, keeping the last one.
			if (result != null)
			{
				Point2D aim = steadyAim(a, result);
				a.lastShown = new Prediction(a.target, now, result.safeRegion(aim), aim, result.getCoverage());
				a.aimKey = targetKey;
			}
		}
	}

	/** How the player gets to where the transition moves them, and how long until it does. */
	@Value
	private static class Lead
	{
		FocalPointModel.Approach approach;
		double msUntil;
		/** Predicted from a tile the player stands on, so the time left doesn't change the prediction. */
		boolean fixed;
	}

	/** Null when there's no player. */
	private Lead lead(WorldView worldView)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return null;
		}
		double tailMs = route.getTailTicks() * TICK_MS;
		LocalPoint departure = departure();
		if (departure != null)
		{
			// The camera settles on the tile the transition starts from while it plays. Predicting from there keeps
			// the box still while the player walks up to it.
			return new Lead(FocalPointModel.Approach.standingAt(departure.getX(), departure.getY()), tailMs, true);
		}
		FocalPointModel.Approach approach = approach(player);
		if (approach.getWalkMs() <= 0)
		{
			// Casting where they stand: the camera settles on their tile before the transition moves them, so
			// predict from there. Counting down the time left instead makes the box drift every frame.
			LocalPoint tile = SceneReader.local(worldView, player.getWorldLocation());
			if (tile != null)
			{
				return new Lead(FocalPointModel.Approach.standingAt(tile.getX(), tile.getY()), tailMs, true);
			}
		}
		return new Lead(approach, msUntilArrival(approach), false);
	}

	/**
	 * What the aim is worked out from, coarse enough that walking doesn't redo it every frame. Snapshots and
	 * predictions from a fixed tile don't depend on where the camera is, only how it's turned.
	 */
	private List<Object> aimKey(CameraState now, FocalPointModel model, Lead lead, boolean snapshotsOnly)
	{
		Destination d = route.getDestination();
		List<Object> walk = lead == null ? List.of() : List.of(coarse(lead.getApproach().getFromX()),
			coarse(lead.getApproach().getFromY()), coarse(lead.getApproach().getToX()),
			coarse(lead.getApproach().getToY()), lead.isFixed() ? 0 : Math.round(lead.getMsUntil() / AIM_KEY_MS));
		return List.of(now.getPitch(), now.getYaw(), now.getScale(), now.getViewportX(), now.getViewportY(),
			now.getViewportWidth(), now.getViewportHeight(), model, config.aimTiming(), d.getId(), route.getLandings(), walk,
			snapshotsOnly);
	}

	private static long coarse(double local)
	{
		return Math.round(local / AIM_KEY_UNITS);
	}

	/** The result's aim, unless the target's last one is about as good there: holds the aim still. */
	private static Point2D steadyAim(Aimed a, LandingArea.Result result)
	{
		Point2D aim = result.getAim();
		if (a.lastAim != null && result.scoreAt(a.lastAim) >= LandingArea.SAFE_SHARE * result.scoreAt(aim))
		{
			aim = a.lastAim;
		}
		a.lastAim = aim;
		return aim;
	}

	/** The click moments to aim for after arrival: fast clicks land 50-300 ms in, or wait for the camera. */
	private double[] clickMoments()
	{
		return config.aimTiming() == AimTiming.CAMERA_SETTLED
			? new double[]{Double.POSITIVE_INFINITY}
			: new double[]{CLICK_EARLIEST_MS, CLICK_TYPICAL_MS, CLICK_LATEST_MS};
	}

	/** One target of the route: what predicting it needs, and what was shown last. */
	private static final class Aimed
	{
		final Target target;
		RoutePlan plan;
		/** The target's objects that are in the loaded scene. */
		List<TileObject> objects = List.of();
		List<LiveTile> liveTiles = List.of();
		/** What {@link #lastShown} was worked out from. */
		List<Object> aimKey;
		/** Models were kept for {@link #plan}'s hulls, to swap in once no loading screen is up. */
		boolean modelsPending;
		/** Kept to hold the aim still. */
		Point2D lastAim;
		Prediction lastShown;

		Aimed(Target target, RoutePlan plan)
		{
			this.target = target;
			this.plan = plan;
		}
	}

	/** A landing tile of the route that is in the scene. */
	@Value
	private static class LiveTile
	{
		double weight;
		LocalPoint local;
		int plane;
		/** Per {@link Aimed#objects} entry. */
		double[] utility;
	}

	/** The route's landing tiles that are in the scene, for the target's live objects found in it. */
	private List<LiveTile> liveTiles(Aimed a)
	{
		WorldView worldView = client.getTopLevelWorldView();
		List<LiveTile> out = new ArrayList<>();
		for (Map.Entry<Tile, Double> e : a.plan.getWeights().entrySet())
		{
			WorldPoint world = routes.worldTile(e.getKey());
			LocalPoint local = world == null ? null : SceneReader.local(worldView, world);
			if (local != null)
			{
				out.add(new LiveTile(e.getValue(), local, world.getPlane(), utilities(a.objects, local)));
			}
		}
		return out;
	}

	/** Finds the objects of targets that have none in the scene yet: after the route changed or the scene loaded. */
	private void findRouteObjects()
	{
		for (Aimed a : aimed)
		{
			if (!a.objects.isEmpty())
			{
				continue;
			}
			a.objects = routes.find(a.target);
			a.liveTiles = a.objects.isEmpty() ? List.of() : liveTiles(a);
			if (!a.objects.isEmpty() && a.plan.lacksModels() && routes.keepModels(a.target))
			{
				a.modelsPending = true;
			}
		}
	}

	/**
	 * For each landing tile in the scene and each click moment, where every live target object will be. The click
	 * moments share the tile's weight, so a spot that holds through all of them counts fully.
	 */
	private List<LandingArea.Landing> liveLandings(Aimed a, CameraState now, FocalPointModel model, Lead lead)
	{
		WorldView worldView = client.getTopLevelWorldView();
		List<List<PlacedModel>> models = new ArrayList<>();
		for (TileObject o : a.objects)
		{
			models.add(SceneReader.models(o));
		}
		double[] moments = clickMoments();
		double[] start = model.focusOnArrival(now, lead.getApproach(), lead.getMsUntil());
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (LiveTile t : a.liveTiles)
		{
			FocalPointModel.Ground ground = SceneReader.ground(client, worldView, t.getPlane());
			CameraState lastCamera = null;
			int same = 0;
			for (int m = 0; m <= moments.length; m++)
			{
				CameraState camera = m == moments.length ? null : model.cameraAfterArrival(now, start,
					t.getLocal().getX(), t.getLocal().getY(), ground, moments[m]);
				// A camera that jumped is the same at every moment: one landing carries their weight together.
				if (camera != null && camera.equals(lastCamera))
				{
					same++;
					continue;
				}
				if (lastCamera != null)
				{
					landings.add(new LandingArea.Landing(t.getWeight() * same / moments.length,
						candidates(a, models, lastCamera, t.getUtility())));
				}
				lastCamera = camera;
				same = 1;
			}
		}
		return landings;
	}

	private static List<LandingArea.Candidate> candidates(Aimed a, List<List<PlacedModel>> models, CameraState camera,
		double[] utility)
	{
		List<LandingArea.Candidate> out = new ArrayList<>();
		for (int j = 0; j < a.objects.size(); j++)
		{
			Shape box = clickbox(camera, models.get(j));
			if (box != null)
			{
				out.add(new LandingArea.Candidate(box, utility[j]));
			}
		}
		return out;
	}

	/** How good each live object is from a landing: the nearest is 1, farther ones need extra walking. */
	private static double[] utilities(List<TileObject> objects, LocalPoint landing)
	{
		double[] tiles = new double[objects.size()];
		double nearest = Double.MAX_VALUE;
		for (int j = 0; j < tiles.length; j++)
		{
			LocalPoint o = objects.get(j).getLocalLocation();
			tiles[j] = Math.max(Math.abs(o.getX() - landing.getX()), Math.abs(o.getY() - landing.getY()))
				/ (double) Perspective.LOCAL_TILE_SIZE;
			nearest = Math.min(nearest, tiles[j]);
		}
		double[] utility = new double[tiles.length];
		for (int j = 0; j < tiles.length; j++)
		{
			utility[j] = LandingWeights.utility(tiles[j] - nearest);
		}
		return utility;
	}

	private static Shape liveClickbox(Aimed a)
	{
		List<Shape> boxes = new ArrayList<>();
		for (TileObject o : a.objects)
		{
			boxes.add(o.getClickbox());
		}
		return Clickbox.union(boxes);
	}

	/**
	 * For each landing tile, the target objects from their snapshots, for a destination whose scene isn't loaded: a
	 * teleport snaps the camera onto the landing tile, so each snapshot is seen from there. Where a load leaves the
	 * player on a stand-in tile first, the camera eases from there, so fast clicks are aimed like after a short move.
	 * The real clickbox when the models were seen this session, else the hull of the stored points.
	 */
	private List<LandingArea.Landing> snapshotLandings(Aimed a, CameraState now, FocalPointModel model)
	{
		List<RoutePlan.Shape3d> snapshots = a.plan.getSnapshots();
		int[] standIn = a.plan.getStandIn();
		double[] moments = standIn == null ? new double[]{Double.POSITIVE_INFINITY} : clickMoments();
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (RoutePlan.Landing l : a.plan.getLandings())
		{
			Tile landing = l.getTile();
			for (double ms : moments)
			{
				List<LandingArea.Candidate> candidates = new ArrayList<>();
				for (int j = 0; j < snapshots.size(); j++)
				{
					RoutePlan.Shape3d s = snapshots.get(j);
					double x = (landing.getX() - s.getRef().getX()) * Perspective.LOCAL_TILE_SIZE;
					double y = (landing.getY() - s.getRef().getY()) * Perspective.LOCAL_TILE_SIZE;
					double[] focus = standIn == null ? new double[]{x, y} : FocalPointModel.easedFocus(
						x + standIn[0] * Perspective.LOCAL_TILE_SIZE, y + standIn[1] * Perspective.LOCAL_TILE_SIZE,
						x, y, ms);
					CameraState there = Snapshot.viewedFrom(now, model, focus[0], focus[1], l.getGround());
					Shape box = s.getModels() != null ? clickbox(there, s.getModels())
						: Snapshot.hull(there, s.getPoints());
					if (box != null)
					{
						candidates.add(new LandingArea.Candidate(box, l.getUtility()[j]));
					}
				}
				landings.add(new LandingArea.Landing(l.getWeight() / moments.length, candidates));
			}
		}
		return landings;
	}

	/**
	 * Where the player stood when this route's transition moved them last time, if it's in the scene. Only for an
	 * object or NPC, which the player walks up to; a spell or item starts wherever they are.
	 */
	private LocalPoint departure()
	{
		Tile tile = route.getDeparture();
		List<ClickKey> pending = routes.getTracker().getPending();
		ClickKey.Kind kind = pending.isEmpty() ? null : pending.get(0).getKind();
		if (tile == null || kind != ClickKey.Kind.OBJECT && kind != ClickKey.Kind.NPC)
		{
			return null;
		}
		return routes.local(tile);
	}

	/** Where the player walks before the transition starts: to the walk destination, if any. */
	private FocalPointModel.Approach approach(Player player)
	{
		LocalPoint from = player.getLocalLocation();
		LocalPoint to = client.getLocalDestinationLocation();
		// Clicking an object next to the player sets a destination on the object's tile without any walking.
		boolean moving = stepTiles > 0 || !atTileCentre(from.getX()) || !atTileCentre(from.getY());
		if (to == null || to.equals(from) || !moving)
		{
			return FocalPointModel.Approach.standingAt(from.getX(), from.getY());
		}
		double speed = stepTiles >= 2 ? RUN_SPEED : WALK_SPEED;
		double distance = Math.hypot(to.getX() - from.getX(), to.getY() - from.getY());
		return new FocalPointModel.Approach(from.getX(), from.getY(), to.getX(), to.getY(), distance / speed);
	}

	private static boolean atTileCentre(int local)
	{
		return local % Perspective.LOCAL_TILE_SIZE == Perspective.LOCAL_HALF_TILE_SIZE;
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

	private static Shape clickbox(CameraState camera, List<PlacedModel> models)
	{
		List<Shape> boxes = new ArrayList<>();
		for (PlacedModel m : models)
		{
			boxes.add(Clickbox.of(camera, m));
		}
		return Clickbox.union(boxes);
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
