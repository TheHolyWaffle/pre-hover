package com.theholywaffle.prehover;

import com.google.inject.Provides;
import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.Clickbox;
import com.theholywaffle.prehover.projection.FocalPointCalibration;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.PlacedModel;
import java.awt.Shape;
import java.awt.geom.Area;
import java.util.List;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.Player;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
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

	@Inject
	private Client client;

	@Inject
	private PreHoverConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private PreHoverOverlay overlay;

	@Getter
	private FocalPointCalibration calibration;
	private CameraState lastFrameCamera;
	private int stillFrames;
	private WorldPoint lastTile;
	private int stillTicks;
	private boolean calibratedThisStill;

	private HardcodedRoutes.Route route;
	private TileObject routeTarget;
	private int routeClickTick;
	private int routeArrivalTick;
	/** A fade or loading interface covers the scene; only overlays above widgets are visible. */
	private boolean fading;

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
			routeTarget = null;
			lastTile = null;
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
	public void onGameTick(GameTick event)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint tile = player.getWorldLocation();
		if (tile.equals(lastTile))
		{
			stillTicks++;
		}
		else
		{
			stillTicks = 0;
			calibratedThisStill = false;
		}
		lastTile = tile;
		calibrate(player);
		updateRoute(tile);
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if (!isObjectAction(event.getMenuAction()))
		{
			return;
		}
		WorldView worldView = client.getTopLevelWorldView();
		WorldPoint clicked = WorldPoint.fromScene(worldView, event.getParam0(), event.getParam1(), worldView.getPlane());
		for (HardcodedRoutes.Route r : HardcodedRoutes.routes())
		{
			if (r.getTriggerId() == event.getId() && r.getTriggerTile().equals(clicked))
			{
				TileObject target = findObject(worldView, r.getTargetTile(), r.getTargetId());
				log.debug("Route from {} armed, target {}", clicked, target != null ? "found" : "missing");
				route = r;
				routeTarget = target;
				routeClickTick = client.getTickCount();
				routeArrivalTick = -1;
				return;
			}
		}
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

	private void updateRoute(WorldPoint tile)
	{
		if (route == null)
		{
			return;
		}
		int tick = client.getTickCount();
		if (routeArrivalTick < 0 && tile.equals(route.getLanding()))
		{
			routeArrivalTick = tick;
		}
		// The scene stays black for a few ticks after some arrivals; the marker is all the player sees then.
		boolean expired = !fading && (routeArrivalTick >= 0
			? tick - routeArrivalTick > SHOW_AFTER_ARRIVAL_TICKS
			: tick - routeClickTick > ROUTE_TIMEOUT_TICKS);
		if (expired)
		{
			clearRoute();
		}
	}

	private void clearRoute()
	{
		route = null;
		routeTarget = null;
		routeArrivalTick = -1;
	}

	/** The current route's target as it will look the moment the player arrives, for this frame. */
	public Prediction predict()
	{
		if (route == null || routeTarget == null)
		{
			return null;
		}
		WorldPoint landing = route.getLanding();
		if (routeArrivalTick >= 0)
		{
			Shape live = routeTarget.getClickbox();
			return live == null ? null : new Prediction(routeTarget, landing, null, live);
		}
		WorldView worldView = client.getTopLevelWorldView();
		LocalPoint local = SceneReader.local(worldView, landing);
		if (local == null)
		{
			return null;
		}
		CameraState now = SceneReader.camera(client);
		FocalPointModel.Ground ground = SceneReader.ground(client, worldView, landing.getPlane());
		List<PlacedModel> models = SceneReader.models(routeTarget);
		FocalPointModel model = calibration.getModel();
		if (config.aimTiming() == AimTiming.CAMERA_SETTLED)
		{
			CameraState settled = model.cameraAfterArrival(now, local.getX(), local.getY(), ground,
				Double.POSITIVE_INFINITY);
			Shape clickbox = clickbox(settled, models);
			return clickbox == null ? null : new Prediction(routeTarget, landing, settled, clickbox);
		}

		CameraState typical = null;
		Shape typicalBox = null;
		Area stays = null;
		for (double ms : new double[]{CLICK_EARLIEST_MS, CLICK_TYPICAL_MS, CLICK_LATEST_MS})
		{
			CameraState camera = model.cameraAfterArrival(now, local.getX(), local.getY(), ground, ms);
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
		return new Prediction(routeTarget, landing, typical, stays.isEmpty() ? typicalBox : stays);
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

	private static boolean isObjectAction(MenuAction action)
	{
		switch (action)
		{
			case GAME_OBJECT_FIRST_OPTION:
			case GAME_OBJECT_SECOND_OPTION:
			case GAME_OBJECT_THIRD_OPTION:
			case GAME_OBJECT_FOURTH_OPTION:
			case GAME_OBJECT_FIFTH_OPTION:
				return true;
			default:
				return false;
		}
	}

	private static TileObject findObject(WorldView worldView, WorldPoint tile, int id)
	{
		LocalPoint local = SceneReader.local(worldView, tile);
		if (local == null)
		{
			return null;
		}
		Tile t = worldView.getScene().getTiles()[tile.getPlane()][local.getSceneX()][local.getSceneY()];
		if (t == null)
		{
			return null;
		}
		for (GameObject o : t.getGameObjects())
		{
			if (o != null && o.getId() == id)
			{
				return o;
			}
		}
		for (TileObject o : new TileObject[]{t.getWallObject(), t.getDecorativeObject(), t.getGroundObject()})
		{
			if (o != null && o.getId() == id)
			{
				return o;
			}
		}
		return null;
	}

	@Provides
	PreHoverConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PreHoverConfig.class);
	}
}
