package com.theholywaffle.prehover;

import com.google.common.base.Enums;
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
import com.theholywaffle.prehover.route.Style;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.SpritePixels;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.worldmap.MapElementConfig;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Pre-Hover",
	internalName = "pre-hover",
	description = "Highlights chosen objects during teleports and loading transitions",
	tags = {"teleport", "highlight", "loading", "transition", "hover"}
)
public class PreHoverPlugin extends Plugin
{
	/** Calibrate only once the camera has stopped easing for this many frames. */
	private static final int STILL_FRAMES = 15;
	private static final int STILL_TICKS = 2;
	/** A safety net: stop showing a route this long after its arrival, whatever else holds it. */
	private static final int ROUTE_TIMEOUT_TICKS = 100;
	/** How much of the prediction the live box must cover to take over while a transition is under way. */
	private static final double COVERED_SHARE = 0.9;
	private static final int COVER_SAMPLES = 12;
	/** The focal point is halfway through its ease after about eleven client cycles. */
	private static final double EASE_MIDPOINT_MS = 215;
	private static final double TICK_MS = 600;
	/** A game tick this long after the one before came after the client hung: it may have skipped some. */
	private static final int HITCH_MS = 1000;
	private static final int NAV_PRIORITY = 7;
	/** A profile switch says so right after changing the settings; wait this long to tell it from the player. */
	private static final int SOUND_SETTING_SETTLE_MS = 250;
	private static final Set<String> SOUND_KEYS = Set.of(PreHoverConfig.PLAY_SOUND_KEY, PreHoverConfig.SOUND_KEY,
		PreHoverConfig.SOUND_VOLUME_KEY);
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
	private ScheduledExecutorService executor;

	@Inject
	private KeyManager keyManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SpriteManager spriteManager;

	@Inject
	private ColorPickerManager colorPickerManager;

	@Inject
	private ReadySounds sounds;
	/** Profile switches so far, written on whichever thread switched. */
	private volatile int profileChanges;
	/** The last sound setting changed, and {@link #profileChanges} then, for {@link #soundSettingSettle}. */
	private volatile ConfigChanged soundSetting;
	private volatile int soundSettingProfile;
	/** Fires once sound settings stop changing for a moment. */
	private Timer soundSettingSettle;

	private FocalPointCalibration calibration;
	private CameraState lastFrameCamera;
	private int stillFrames;
	private WorldPoint lastTile;
	/** Where the player stood when the route's transition moved them. */
	private WorldPoint arrivedOn;
	private int stillTicks;
	private boolean calibratedThisStill;

	private Routes routes;
	private NavigationButton navButton;
	/** Whether the button shows the new-suggestions dot, and whether it should. Swing thread. */
	private boolean badged;
	private boolean wantBadge;
	/** Keys typed to pick from a menu, which sends no menu event. */
	private KeyListener keys;
	/** Decoded target pictures by their stored PNG. */
	private Map<String, Image> modelIcons;
	private PreHoverPanel panel;
	private PanelActions actions;
	private RouteBook.Route route;
	/** The route's targets, each aimed at on its own. */
	private List<Aimed> aimed;
	private WorldPoint routeLanding;
	private int routeArrivalTick;
	/** What the arrival's first click was on. */
	private ClickKey.Kind arrivalKind;
	/** When the scene first showed after arrival; 0 until then. */
	private long visibleSinceMs;
	/** A fade or loading interface covers the scene; only overlays above widgets are visible. */
	private boolean fading;
	private boolean houseLoading;
	/** Ticks from the last game tick until the transition should free the player; null when unknown. */
	private Integer ticksLeft;
	/** Tiles the player moved on the last tick: 2 when running. */
	private int stepTiles;
	long tickMs;
	/** {@link #tickMs} for the countdown, as {@link Countdown#tickCame} has it. */
	private long countedMs;
	/**
	 * The pitch, in radians, the game holds the camera at least at near higher ground, followed every client cycle by
	 * the game's rule: the camera's own pitch can't tell it from the player still turning it.
	 */
	private double heldPitch = FocalPointModel.LOWEST_PITCH;
	/** {@link FocalPointModel#topCorner} around the scene tile below, until the focal point leaves it. */
	private double floorTop;
	private int floorBaseX;
	private int floorBaseY;
	private int floorPlane = -1;
	private int floorTileX;
	private int floorTileY;

	@Override
	protected void startUp()
	{
		soundSetting = null;
		soundSettingSettle = new Timer(SOUND_SETTING_SETTLE_MS, e -> soundSettingSettled());
		soundSettingSettle.setRepeats(false);
		try
		{
			sounds.setFolder(getPluginDirectory());
		}
		catch (IOException e)
		{
			log.warn("No folder for the custom sound", e);
		}
		calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		lastFrameCamera = null;
		stillFrames = 0;
		lastTile = null;
		stillTicks = 0;
		calibratedThisStill = false;
		fading = false;
		houseLoading = false;
		aimed = List.of();
		stepTiles = 0;
		tickMs = System.currentTimeMillis();
		countedMs = tickMs;
		actions = new PanelActions(gson, clientThread::invoke, SwingUtilities::invokeLater, this::clearRoute,
			this::icons, this::unseenSuggestions);
		panel = new PreHoverPanel(actions, PreHoverPanel.swing(colorPickerManager), this::defaultStyle,
			new PreHoverPanel.Sounds()
			{
				@Override
				public void preview(ReadySound sound)
				{
					clientThread.invoke(() -> sounds.play(sound, config.soundVolume()));
				}

				@Override
				public void chooseCustom(Component parent, boolean replacing, Runnable notPicked)
				{
					sounds.chooseCustom(parent, config.soundVolume(), replacing, () ->
					{
						notPicked.run();
						// The settings' Custom too, once there's no file left that plays.
						if (!sounds.hasCustom())
						{
							restoreSound(null);
						}
					});
				}
			}, config::showGuide,
			() -> configManager.setConfiguration(PreHoverConfig.GROUP, PreHoverConfig.GUIDE_KEY, false));
		badged = false;
		wantBadge = false;
		panel.setOnClose(this::badge);
		navButton = navButton(false);
		clientToolbar.addNavigation(navButton);
		modelIcons = new HashMap<>();
		loadRoutes();
		clientThread.invokeLater(() -> actions.refresh());
		clearRoute();
		overlayManager.add(overlay);
		keys = new KeyListener()
		{
			@Override
			public void keyTyped(KeyEvent e)
			{
				// Digits come only as typed: the game takes their key presses.
				char c = e.getKeyChar();
				clientThread.invoke(() ->
				{
					if (routes.keyTyped(c))
					{
						clicked();
					}
				});
			}

			@Override
			public void keyPressed(KeyEvent e)
			{
			}

			@Override
			public void keyReleased(KeyEvent e)
			{
			}
		};
		keyManager.registerKeyListener(keys);
	}

	/** Starts over with the routes stored in the profile that's on. */
	private void loadRoutes()
	{
		routes = new Routes(client, config, configManager, gson, chatMessageManager, actions::refresh, this::arrived,
			clientThread::invokeLater, executor);
		actions.attach(routes, panel);
	}

	@Override
	protected void shutDown()
	{
		soundSettingSettle.stop();
		keyManager.unregisterKeyListener(keys);
		overlayManager.remove(overlay);
		clientToolbar.removeNavigation(navButton);
		navButton = null;
		clearRoute();
		routes.storeSaved();
	}

	/** Before RuneLite writes the profile, at a lower priority. */
	@Subscribe
	public void onClientShutdown(ClientShutdown event)
	{
		routes.storeSaved();
	}

	/** Swing thread. */
	private void unseenSuggestions(boolean unseen)
	{
		wantBadge = unseen;
		if (!panel.isOpen())
		{
			badge();
		}
	}

	private NavigationButton navButton(boolean dot)
	{
		return NavigationButton.builder()
			.tooltip(dot ? "Pre-Hover: new suggestions" : "Pre-Hover")
			.icon(icon(dot))
			.priority(NAV_PRIORITY)
			.panel(panel)
			.build();
	}

	/**
	 * Marks the side panel's button while there are suggestions the player hasn't seen. Swing thread, with the panel
	 * closed: changing the button closes its panel.
	 */
	private void badge()
	{
		// Gone once the plugin stopped: a refresh still on its way, or the panel closing, mustn't bring it back.
		if (navButton == null || wantBadge == badged)
		{
			return;
		}
		clientToolbar.removeNavigation(navButton);
		navButton = navButton(wantBadge);
		clientToolbar.addNavigation(navButton);
		badged = wantBadge;
	}

	/** Pictures for the side panel's destinations and targets. */
	private Map<String, Image> icons(RouteBook book)
	{
		Map<String, Image> out = new HashMap<>();
		Set<String> usedModelIcons = new HashSet<>();
		for (Destination d : book.getDestinations())
		{
			if (d.getIcon() != null)
			{
				usedModelIcons.add(d.getIcon());
			}
			Image icon = wayInIcon(book, d);
			if (icon != null)
			{
				out.put(PreHoverPanel.iconKey(d), icon);
			}
		}
		for (Target t : book.getTargets())
		{
			Image icon = null;
			if (t.getIcon() != null)
			{
				usedModelIcons.add(t.getIcon());
				icon = modelIcon(t.getIcon());
			}
			if (icon == null && !t.getObjects().isEmpty() && !t.isTile())
			{
				icon = objectIcon(t.getObjects().get(0).getObjectId());
			}
			if (icon != null)
			{
				out.put(PreHoverPanel.iconKey(t), icon);
			}
		}
		modelIcons.keySet().retainAll(usedModelIcons);
		return out;
	}

	private Image wayInIcon(RouteBook book, Destination d)
	{
		if (d.getTriggers().isEmpty())
		{
			return null;
		}
		ClickKey root = rootClick(d);
		// Another way in through the same button (Outside on the house spell) shows what it was clicked on.
		Destination pictured = d;
		if (!d.hasIcon())
		{
			for (Destination other : book.getDestinations())
			{
				if (other.hasIcon() && !other.getTriggers().isEmpty())
				{
					ClickKey otherRoot = rootClick(other);
					if (otherRoot.getKind() == root.getKind() && otherRoot.getId() == root.getId())
					{
						pictured = other;
						break;
					}
				}
			}
		}
		if (pictured.getIconItemId() > 0)
		{
			return itemManager.getImage(pictured.getIconItemId());
		}
		if (pictured.getIconSpriteId() > 0)
		{
			return spriteManager.getSprite(pictured.getIconSpriteId(), 0);
		}
		if (pictured.getIcon() != null)
		{
			Image icon = modelIcon(pictured.getIcon());
			if (icon != null)
			{
				return icon;
			}
		}
		if (root.getKind() == ClickKey.Kind.ITEM)
		{
			return itemManager.getImage(root.getId());
		}
		if (root.getKind() == ClickKey.Kind.OBJECT)
		{
			Image icon = objectIcon(root.getId());
			if (icon != null)
			{
				return icon;
			}
		}
		for (String wayIn : d.getTriggers().keySet())
		{
			if (RouteBook.clicks(wayIn).stream().skip(1).anyMatch(c -> c.getKind() == ClickKey.Kind.PICK))
			{
				return spriteManager.getSprite(SpriteID.Mapfunction.TRANSPORTATION, 0);
			}
		}
		return null;
	}

	/** The click that starts the destination's way in. */
	private static ClickKey rootClick(Destination d)
	{
		return RouteBook.clicks(d.wayIn()).get(0);
	}

	/** A target's picture, decoded once per session. */
	private Image modelIcon(String png)
	{
		return modelIcons.computeIfAbsent(png, ModelIcon::read);
	}

	/** The object's world map icon, as for a bank booth or an altar; null for most objects. */
	private Image objectIcon(int objectId)
	{
		ObjectComposition object = client.getObjectDefinition(objectId);
		if (object != null && object.getMapIconId() < 0 && object.getImpostorIds() != null)
		{
			for (int id : object.getImpostorIds())
			{
				ObjectComposition form = client.getObjectDefinition(id);
				if (form != null && form.getMapIconId() >= 0)
				{
					object = form;
					break;
				}
			}
		}
		if (object == null || object.getMapIconId() < 0)
		{
			return null;
		}
		MapElementConfig element = client.getMapElementConfig(object.getMapIconId());
		SpritePixels sprite = element == null ? null : element.getMapIcon(false);
		return sprite == null ? null : sprite.toBufferedImage();
	}

	private Style defaultStyle()
	{
		return new Style(config.highlightColor().getRGB(), config.showLabels(), config.labelColor().getRGB(),
			config.labelPosition(), null, config.playSound(), config.sound());
	}

	/** The settings' sound, as a style for {@link Style#playedSound}. */
	private Style soundDefaults()
	{
		return new Style(null, null, null, null, null, config.playSound(), config.sound());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (PreHoverConfig.GROUP.equals(event.getGroup()) && !Routes.CONFIG_KEY.equals(event.getKey()))
		{
			SwingUtilities.invokeLater(panel::redraw);
		}
		if (PreHoverConfig.GROUP.equals(event.getGroup()) && SOUND_KEYS.contains(event.getKey()))
		{
			// A profile switch changes the settings too, then says so: only the player's own changes play. A burst
			// (a held volume arrow) plays once, for its last change.
			soundSetting = event;
			soundSettingProfile = profileChanges;
			soundSettingSettle.restart();
		}
	}

	/** Swing thread, once sound settings stopped changing. */
	private void soundSettingSettled()
	{
		ConfigChanged event = soundSetting;
		if (event != null && soundSettingProfile == profileChanges)
		{
			soundSettingChanged(event);
		}
	}

	/**
	 * Swing thread. The custom sound can't play: the setting goes back from Custom to {@code previous} (as stored), or
	 * to the default.
	 */
	private void restoreSound(String previous)
	{
		if (config.sound() != ReadySound.CUSTOM)
		{
			return;
		}
		ReadySound to = soundBefore(previous);
		if (to == null)
		{
			configManager.unsetConfiguration(PreHoverConfig.GROUP, PreHoverConfig.SOUND_KEY);
		}
		else
		{
			configManager.setConfiguration(PreHoverConfig.GROUP, PreHoverConfig.SOUND_KEY, to);
		}
	}

	/** The sound to go back to from Custom: {@code previous} as stored, or null (the default) when that's no other sound. */
	static ReadySound soundBefore(String previous)
	{
		ReadySound before = previous == null ? null : Enums.getIfPresent(ReadySound.class, previous).orNull();
		return before == ReadySound.CUSTOM ? null : before;
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		profileChanges++;
		// The plugin keeps running: the old profile's routes would be stored over this one's at the next landing.
		clientThread.invoke(() ->
		{
			// It may be the same profile, reloaded. A save still to come would also show the old routes in the panel.
			routes.saveNow();
			loadRoutes();
			clearRoute();
			actions.refresh();
		});
	}

	/**
	 * Swing thread. Lets the player hear what they picked, or pick the custom sound: when that leaves none to play,
	 * the sound they had before comes back.
	 */
	private void soundSettingChanged(ConfigChanged event)
	{
		String key = event.getKey();
		if (PreHoverConfig.SOUND_KEY.equals(key) && config.sound() == ReadySound.CUSTOM)
		{
			sounds.chooseCustom(null, config.soundVolume(), false, () -> restoreSound(event.getOldValue()));
		}
		else if (!PreHoverConfig.PLAY_SOUND_KEY.equals(key) || config.playSound())
		{
			clientThread.invoke(() -> sounds.play(config.sound(), config.soundVolume()));
		}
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
			routes.sceneLoading();
			routes.getTracker().loading();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		// Scripts fill a menu in after it loads; a fast key can come before the next tick reads it.
		if (routes.widgetLoaded(event.getGroupId()))
		{
			clientThread.invokeLater(routes::readOpenedMenus);
		}
		if (event.getGroupId() == InterfaceID.FADE_OVERLAY)
		{
			fading = true;
		}
		else if (event.getGroupId() == InterfaceID.POH_LOADING)
		{
			houseLoading = true;
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		routes.widgetClosed(event.getGroupId());
		if (event.getGroupId() == InterfaceID.FADE_OVERLAY)
		{
			fading = false;
		}
		else if (event.getGroupId() == InterfaceID.POH_LOADING)
		{
			houseLoading = false;
		}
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
			routes.getTracker().animationStarted(client.getTickCount(), player.getSpotAnims().iterator().hasNext(),
				player.getAnimation());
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
		long now = System.currentTimeMillis();
		if (now - tickMs >= HITCH_MS)
		{
			routes.hitch(client.getTickCount());
		}
		tickMs = now;
		countedMs = Countdown.tickCame(countedMs, tickMs);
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
		if (routes.getTracker().getFreeTick() == client.getTickCount())
		{
			int[] focus = focusFrom(player);
			if (focus != null)
			{
				routes.freed(focus, player.getWorldLocation());
			}
		}
		updateRoute();
		updateCountdown(client.getTickCount());
	}

	/**
	 * The camera at the pitch the player set it to. Near higher ground the game holds a low camera higher for a while;
	 * predictions add that where the camera will be.
	 */
	private CameraState camera()
	{
		CameraState actual = SceneReader.camera(client);
		float set = (float) (client.getCameraPitchTarget() * Perspective.UNIT14);
		return actual.getPitch() > set ? calibration.getModel().withPitch(actual, set) : actual;
	}

	/** The camera now, as {@link Destination#getFreeFocus()} has it; null when unknown. */
	private int[] focusFrom(Player player)
	{
		LocalPoint tile = SceneReader.local(client.getTopLevelWorldView(), player.getWorldLocation());
		if (tile == null)
		{
			return null;
		}
		double[] focus = calibration.getModel().focus(SceneReader.camera(client));
		return new int[]{(int) Math.round(focus[0] - tile.getX()), (int) Math.round(focus[1] - tile.getY()),
			(int) Math.round(heldPitch / Perspective.UNIT)};
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		WorldView worldView = client.getTopLevelWorldView();
		if (client.getGameState() != GameState.LOGGED_IN || worldView == null)
		{
			return;
		}
		// The API's focal point is (x, height, y).
		double x = client.getCameraFocalPointX();
		double y = client.getCameraFocalPointZ();
		LocalPoint at = new LocalPoint((int) x, (int) y, worldView);
		if (!worldView.contains(at))
		{
			return;
		}
		int plane = worldView.getPlane();
		int tileX = FocalPointModel.tile(x);
		int tileY = FocalPointModel.tile(y);
		if (tileX != floorTileX || tileY != floorTileY || plane != floorPlane || worldView.getBaseX() != floorBaseX
			|| worldView.getBaseY() != floorBaseY)
		{
			floorTop = FocalPointModel.topCorner(tileX, tileY, SceneReader.ground(client, worldView, plane));
			floorTileX = tileX;
			floorTileY = tileY;
			floorPlane = plane;
			floorBaseX = worldView.getBaseX();
			floorBaseY = worldView.getBaseY();
		}
		heldPitch = FocalPointModel.pitchStep(heldPitch,
			FocalPointModel.pitchFloor(SceneReader.ground(client, at, plane), floorTop));
	}

	/**
	 * After every other plugin: Menu Entry Swapper inserts at the indexes the event's snapshot gave, so entries added
	 * before it would push its own in among another object's. Run last, ours go above each object's Examine in the
	 * menu as it ends up.
	 */
	@Subscribe(priority = -1)
	public void onMenuOpened(MenuOpened event)
	{
		routes.menuOpened();
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		routes.clicked(event);
		clicked();
	}

	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (routes.scriptedMenuPick(event))
		{
			clicked();
		}
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		routes.menuRowCreated(event.getScriptId());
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
		if (route == null)
		{
			// The clicks didn't tell where they lead, but where they did is known now: show its targets from here.
			RouteBook.Route r = routes.routeOf(arrival);
			if (r != null)
			{
				follow(r);
			}
		}
		if (route != null)
		{
			routeArrivalTick = arrival.getTick();
			arrivalKind = arrival.getTrigger().isEmpty() ? null : arrival.getTrigger().get(0).getKind();
			Player player = client.getLocalPlayer();
			arrivedOn = player == null ? null : player.getWorldLocation();
		}
	}

	private void updateRoute()
	{
		int tick = client.getTickCount();
		if (routeArrivalTick >= 0)
		{
			if (routes.getTracker().clickedOn() || shownAfterArrival() || tick - routeArrivalTick > ROUTE_TIMEOUT_TICKS)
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
		if (next == null)
		{
			clearRoute();
			return;
		}
		if (route == null || next.getDestination() != route.getDestination()
			|| !next.getLandings().equals(route.getLandings()) || aimed.isEmpty())
		{
			follow(next);
		}
		route = next;
	}

	private void clicked()
	{
		updateRoute();
		// The tick count is already that of the game tick to come.
		updateCountdown(client.getTickCount() - 1);
	}

	/** Works out again when clicks should start to work, as known after game tick {@code tick}. */
	private void updateCountdown(int tick)
	{
		int expected = config.countdown() == CountdownStyle.OFF || route == null || aimed.isEmpty() ? -1
			: routes.expectedFreeTick(route.getDestination(), tick, sceneHidden(), stepTiles == 2);
		int left = expected - tick;
		// One that starts on the last tick is only a flash.
		ticksLeft = expected < 0 || ticksLeft == null && left <= 1 ? null : left;
	}

	/** How long until clicks on what's shown should work; null when that's unknown or they do. */
	Countdown countdown()
	{
		return ticksLeft == null ? null : Countdown.at(ticksLeft, System.currentTimeMillis() - countedMs);
	}

	/** Shows {@code next}'s targets from now on. */
	private void follow(RouteBook.Route next)
	{
		if (route == null || route.getDestination() != next.getDestination())
		{
			// Another transition: the count so far isn't its own.
			ticksLeft = null;
		}
		List<Aimed> targets = new ArrayList<>();
		for (Target t : routes.getBook().targetsAt(next.getDestination()))
		{
			targets.add(new Aimed(t, plan(next, t)));
		}
		aimed = targets;
		findRouteObjects();
		resetAim();
		routeLanding = landing(next);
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
		arrivalKind = null;
		visibleSinceMs = 0;
		ticksLeft = null;
		resetAim();
	}

	private void resetAim()
	{
		for (Aimed a : aimed)
		{
			a.clear();
		}
	}

	/**
	 * Each of the current route's targets as it will look when the player clicks it after arriving, for this frame.
	 * While the scene is hidden, keep predicting the camera overlap. Once visible, draw the scene's clickboxes.
	 */
	public List<Prediction> predict()
	{
		List<Prediction> shown = predictTargets();
		if (!shown.isEmpty())
		{
			soundWhenClickable();
		}
		return shown;
	}

	/**
	 * Once per arrival for each target, as its highlight starts to glow: one sound however many start together, the
	 * first one's that has a sound.
	 */
	private void soundWhenClickable()
	{
		ReadySound play = null;
		for (Aimed a : aimed)
		{
			if (a.lastShown == null || !a.lastShown.isClickable() || a.soundedOn == routeArrivalTick)
			{
				continue;
			}
			a.soundedOn = routeArrivalTick;
			ReadySound own = a.target.getStyle().playedSound(soundDefaults());
			if (play == null)
			{
				play = own;
			}
		}
		if (play != null)
		{
			sounds.play(play, config.soundVolume());
		}
	}

	private List<Prediction> predictTargets()
	{
		if (route == null || aimed.isEmpty())
		{
			return List.of();
		}
		if (routeArrivalTick >= 0 && shownAfterArrival())
		{
			return List.of();
		}
		boolean hop = shortHop();
		if (routeArrivalTick < 0 && !hop)
		{
			predictBeforeArrival(client.getGameState() == GameState.LOADING);
		}
		else if (!sceneHidden())
		{
			// Landed, or on a hop that barely moves the camera: the live clickbox. Under way, see keepsPrediction.
			CameraState now = routeArrivalTick >= 0 && routes.isArriving() && !hop ? camera() : null;
			boolean there = now != null && standsOnLanding();
			boolean free = interactable();
			// Not once clicks work: what's clickable then shows.
			if (!free && now != null && turnedSincePredicted(now) && (departure() != null || onLandingPlane()))
			{
				// Turned or tilted on the way: aim again for this camera, as before the transition. From where the
				// player is drawn only on the landing plane: a climb's camera height is beyond the model.
				predictBeforeArrival(false);
				return shown();
			}
			for (Aimed a : aimed)
			{
				// Off the landing tile, keeping the prediction doesn't depend on the live box.
				if (!there && !free && keepsPrediction(a.lastShown, null, now, false, false))
				{
					continue;
				}
				Shape live = liveClickbox(a);
				if (!keepsPrediction(a.lastShown, live, now, there, free))
				{
					a.lastShown = live == null ? null
						: new Prediction(a.target, null, live, null, 1, null, null, false, free);
				}
			}
		}
		return shown();
	}

	private List<Prediction> shown()
	{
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

	private boolean turnedSincePredicted(CameraState now)
	{
		for (Aimed a : aimed)
		{
			if (a.lastShown != null && !a.lastShown.isLive() && !sameView(a.lastShown.getCamera(), now))
			{
				return true;
			}
		}
		return false;
	}

	private boolean onLandingPlane()
	{
		Player player = client.getLocalPlayer();
		return player != null && routeLanding != null
			&& player.getWorldLocation().getPlane() == routeLanding.getPlane();
	}

	/**
	 * Whether {@code shown}, predicted before the transition, still shows where its target ends up better than
	 * {@code live} does: while the transition is under way ({@code now} is the camera then; null otherwise). Once the
	 * player stands on the landing tile ({@code there}), until the live box covers it: the prediction is the part that
	 * stays clickable while the camera catches up, so the highlight grows into the live box rather than jumping. Not
	 * before: a tightrope's live box slides over it on the way. Not once the camera was turned, tilted or zoomed since:
	 * it's aimed again then, or the live box shows. Not once clicks work ({@code free}): what a click hits then is the
	 * live box, which the prediction grows into.
	 */
	static boolean keepsPrediction(Prediction shown, Shape live, CameraState now, boolean there, boolean free)
	{
		return now != null && shown != null && !shown.isLive() && sameView(shown.getCamera(), now)
			&& !(free && live != null)
			&& (!there || live == null || covered(shown.getClickbox(), live) < COVERED_SHARE);
	}

	/** On the route's landing tile, and drawn there: the transition no longer moves the player. */
	private boolean standsOnLanding()
	{
		Player player = client.getLocalPlayer();
		if (player == null || routeLanding == null || !player.getWorldLocation().equals(routeLanding))
		{
			return false;
		}
		int[] offset = SceneReader.drawnOffset(client.getTopLevelWorldView(), player);
		return offset != null && offset[0] == 0 && offset[1] == 0;
	}

	/** The share of {@code inner} that {@code outer} covers, sampled on a grid. */
	static double covered(Shape inner, Shape outer)
	{
		Rectangle2D b = inner.getBounds2D();
		double step = Math.max(1, Math.max(b.getWidth(), b.getHeight()) / COVER_SAMPLES);
		int in = 0;
		int both = 0;
		for (double x = b.getMinX() + step / 2; x < b.getMaxX(); x += step)
		{
			for (double y = b.getMinY() + step / 2; y < b.getMaxY(); y += step)
			{
				if (inner.contains(x, y))
				{
					in++;
					if (outer.contains(x, y))
					{
						both++;
					}
				}
			}
		}
		return in == 0 ? 0 : (double) both / in;
	}

	private static boolean sameView(CameraState a, CameraState b)
	{
		return a.getPitch() == b.getPitch() && a.getYaw() == b.getYaw() && a.getScale() == b.getScale()
			&& a.getViewportX() == b.getViewportX() && a.getViewportY() == b.getViewportY()
			&& a.getViewportWidth() == b.getViewportWidth() && a.getViewportHeight() == b.getViewportHeight();
	}

	/** Arrived, with the highlight kept on after arrival, and the game takes clicks again. */
	private boolean interactable()
	{
		return routeArrivalTick >= 0 && config.showAfterArrival() > 0
			&& routes.getTracker().getFreeTick() >= routeArrivalTick;
	}

	/**
	 * Whether the marker has stayed long enough since landing. The scene stays black for a few ticks after some
	 * arrivals; the marker is all the player sees then, so the time only starts once the scene shows. A drop off a
	 * roof changes plane ticks before the player lands.
	 */
	private boolean shownAfterArrival()
	{
		long nowMs = System.currentTimeMillis();
		if (sceneHidden() || routes.isArriving() || stillMoving())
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
	 * The player is still drawn on the way to the tile they arrived on: a hop's animation outlasts its tick, and hops
	 * clicked in quick succession play one after another.
	 */
	private boolean stillMoving()
	{
		Player player = client.getLocalPlayer();
		if (player == null || !player.getWorldLocation().equals(arrivedOn))
		{
			return false;
		}
		int[] offset = SceneReader.drawnOffset(client.getTopLevelWorldView(), player);
		return offset != null && (offset[0] != 0 || offset[1] != 0);
	}

	private boolean sceneHidden()
	{
		return fading || houseLoading || client.getGameState() == GameState.LOADING;
	}

	/**
	 * A transition that lands in the loaded scene, on the same plane, within a tick of the click, such as a shortcut
	 * over a boulder: there's no time to aim ahead, and the live clickbox follows the camera all the way there. A
	 * tightrope moves the player on for ticks after its first step: that one is aimed ahead, as is one whose movement
	 * wasn't measured yet.
	 */
	private boolean shortHop()
	{
		Player player = client.getLocalPlayer();
		return route.getMoveTicks() != null && route.getTailTicks() + route.getMoveTicks() <= 1
			&& routeLanding != null && player != null
			&& routeLanding.getPlane() == player.getWorldLocation().getPlane()
			&& SceneReader.local(client.getTopLevelWorldView(), routeLanding) != null;
	}

	private RoutePlan plan(RouteBook.Route r, Target t)
	{
		return RoutePlan.of(r.getDestination(), r.getLandings(), t, routes::models);
	}

	private void predictBeforeArrival(boolean loading)
	{
		WorldView worldView = client.getTopLevelWorldView();
		CameraState now = camera();
		FocalPointModel model = calibration.getModel();
		boolean landingInScene = !loading && routeLanding != null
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
		List<Object> key = aimKey(now, model, lead, landingInScene);
		for (Aimed a : aimed)
		{
			List<Object> targetKey = List.of(key, a.objects.size());
			if (targetKey.equals(a.aimKey))
			{
				continue;
			}
			boolean live = landingInScene && !a.objects.isEmpty();
			List<LandingArea.Landing> landings = live ? liveLandings(a, now, model, lead)
				: snapshotLandings(a, now, model);
			LandingArea.Result result = LandingArea.solve(landings);
			if (result == null)
			{
				a.clear();
				a.aimKey = live ? null : targetKey;
				continue;
			}
			LandingArea.Pick pick = result.pick(a.lastAim, a.lastHits);
			a.lastAim = pick.getAim();
			a.lastHits = pick.getLandings();
			boolean spread = result.getCoverage() < 1;
			a.lastShown = new Prediction(a.target, now, pick.getRegion(), pick.getAim(), pick.getCoverage(),
				spread ? result.leastTravel() : null, spread ? result.copies() : null, a.fleeting, false);
			a.aimKey = targetKey;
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
		if (routeArrivalTick >= 0 && departure == null)
		{
			// Under way from a tile out of the scene now (a teleport): the camera follows from where the player is.
			LocalPoint drawn = player.getLocalLocation();
			return new Lead(FocalPointModel.Approach.standingAt(drawn.getX(), drawn.getY()), 0, true);
		}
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
	private List<Object> aimKey(CameraState now, FocalPointModel model, Lead lead, boolean landingInScene)
	{
		Destination d = route.getDestination();
		List<Object> walk = lead == null ? List.of() : List.of(coarse(lead.getApproach().getFromX()),
			coarse(lead.getApproach().getFromY()), coarse(lead.getApproach().getToX()),
			coarse(lead.getApproach().getToY()), lead.isFixed() ? 0 : Math.round(lead.getMsUntil() / AIM_KEY_MS));
		return List.of(now.getPitch(), now.getYaw(), now.getScale(), now.getViewportX(), now.getViewportY(),
			now.getViewportWidth(), now.getViewportHeight(), model, d.getId(), route.getLandings(), walk, landingInScene);
	}

	private static long coarse(double local)
	{
		return Math.round(local / AIM_KEY_UNITS);
	}

	/** One target of the route: what predicting it needs, and what was shown last. */
	private static final class Aimed
	{
		final Target target;
		final RoutePlan plan;
		/** The target's objects or tiles that are in the loaded scene. */
		List<InScene> objects = List.of();
		List<LiveTile> liveTiles = List.of();
		/** What {@link #lastShown} was worked out from. */
		List<Object> aimKey;
		/** Kept to hold the aim still. */
		Point2D lastAim;
		/** The landings {@link #lastAim} was picked for, as {@link LandingArea.Pick#getLandings}. */
		long lastHits;
		Prediction lastShown;
		/** As {@link Prediction#isFleeting()} for the landings last worked out. */
		boolean fleeting;
		/** The arrival tick its sound last played for. */
		int soundedOn = -1;

		Aimed(Target target, RoutePlan plan)
		{
			this.target = target;
			this.plan = plan;
		}

		void clear()
		{
			aimKey = null;
			lastAim = null;
			lastHits = 0;
			lastShown = null;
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
		}
	}

	/** For each landing tile in the scene, the parts of each live object's clickbox that survive the camera ease. */
	private List<LandingArea.Landing> liveLandings(Aimed a, CameraState now, FocalPointModel model, Lead lead)
	{
		WorldView worldView = client.getTopLevelWorldView();
		List<List<PlacedModel>> models = new ArrayList<>();
		for (InScene o : a.objects)
		{
			models.add(o.models());
		}
		double[] start = model.focusOnArrival(now, lead.getApproach(), lead.getMsUntil());
		int[] free = a.plan.getFreeFocus();
		float held = free != null && free.length > 2 && free[2] > 0 ? (float) (free[2] * Perspective.UNIT)
			: now.getPitch();
		a.fleeting = false;
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (LiveTile t : a.liveTiles)
		{
			FocalPointModel.Ground ground = SceneReader.ground(client, worldView, t.getPlane());
			// Clicks only work from when the player is free: the ease that matters starts there, the camera may still
			// be catching up then.
			double[] from = free == null ? start
				: new double[]{t.getLocal().getX() + free[0], t.getLocal().getY() + free[1]};
			List<CameraState> cameras = easeCameras(ms -> model.cameraAfterArrival(now, from, held,
				t.getLocal().getX(), t.getLocal().getY(), ground, ms));
			List<LandingArea.Candidate> candidates = new ArrayList<>();
			for (int j = 0; j < models.size(); j++)
			{
				List<PlacedModel> object = models.get(j);
				Eased box = eased(cameras, camera -> clickbox(camera, object), a.objects.get(j).isTile(),
					free != null);
				if (box.getShape() != null)
				{
					a.fleeting |= !box.isHolds();
					candidates.add(new LandingArea.Candidate(box.getShape(), t.getUtility()[j]));
				}
			}
			landings.add(new LandingArea.Landing(t.getWeight(), candidates));
		}
		return landings;
	}

	/** How good each live object is from a landing: the nearest is 1, farther ones need extra walking. */
	private static double[] utilities(List<InScene> objects, LocalPoint landing)
	{
		double[] tiles = new double[objects.size()];
		double nearest = Double.MAX_VALUE;
		for (int j = 0; j < tiles.length; j++)
		{
			LocalPoint o = objects.get(j).getLocation();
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

	/** The live objects' clickbox; when they're wholly off screen, where they are, for the label to point at. */
	private Shape liveClickbox(Aimed a)
	{
		List<Shape> boxes = new ArrayList<>();
		for (InScene o : a.objects)
		{
			boxes.add(o.clickbox());
		}
		Shape on = Clickbox.union(boxes);
		if (on != null || a.objects.isEmpty())
		{
			return on;
		}
		List<PlacedModel> models = new ArrayList<>();
		for (InScene o : a.objects)
		{
			models.addAll(o.models());
		}
		return clickbox(SceneReader.camera(client), models);
	}

	/**
	 * For each landing tile, the target objects from their snapshots, for a destination whose scene isn't loaded: a
	 * teleport snaps the camera onto the landing tile, so each snapshot is seen from there. Where a load leaves the
	 * player on a stand-in tile first, the clickbox has to hold through the camera's ease from that tile.
	 * The real clickbox when the models were seen this session, else the hull of the stored points.
	 */
	private List<LandingArea.Landing> snapshotLandings(Aimed a, CameraState now, FocalPointModel model)
	{
		a.fleeting = false;
		List<RoutePlan.Shape3d> snapshots = a.plan.getSnapshots();
		int[] standIn = a.plan.getStandIn();
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (RoutePlan.Landing l : a.plan.getLandings())
		{
			Tile landing = l.getTile();
			List<LandingArea.Candidate> candidates = new ArrayList<>();
			for (int j = 0; j < snapshots.size(); j++)
			{
				RoutePlan.Shape3d s = snapshots.get(j);
				double x = (landing.getX() - s.getRef().getX()) * Perspective.LOCAL_TILE_SIZE;
				double y = (landing.getY() - s.getRef().getY()) * Perspective.LOCAL_TILE_SIZE;
				List<CameraState> cameras = standIn == null ? List.of(Snapshot.viewedFrom(now, model, x, y, l.getGround()))
					: easeCameras(ms ->
					{
						double[] focus = FocalPointModel.easedFocus(x + standIn[0] * Perspective.LOCAL_TILE_SIZE,
							y + standIn[1] * Perspective.LOCAL_TILE_SIZE, x, y, ms);
						return Snapshot.viewedFrom(now, model, focus[0], focus[1], l.getGround());
					});
				Eased box = eased(cameras, camera -> s.getModels() != null ? clickbox(camera, s.getModels())
					: Snapshot.hull(camera, s.getPoints()), s.isTile(), false);
				if (box.getShape() != null)
				{
					a.fleeting |= !box.isHolds();
					candidates.add(new LandingArea.Candidate(box.getShape(), l.getUtility()[j]));
				}
			}
			landings.add(new LandingArea.Landing(l.getWeight(), candidates));
		}
		return landings;
	}

	/**
	 * Where it stays clickable through the camera's ease, so a quick click and a slow one both hit. When no part does
	 * (a jump down from a roof drops the camera far), and always for a tile, too small to stay put while the camera
	 * moves a tile or so: where it settles, or where it is as clicks start to work when the ease starts then
	 * ({@code fromFree}): the live box shows from then.
	 */
	static Eased eased(List<CameraState> cameras, Function<CameraState, Shape> project, boolean tile, boolean fromFree)
	{
		Shape overlap = tile ? null : Clickbox.overlap(cameras, project);
		if (overlap != null)
		{
			return new Eased(overlap, true);
		}
		return new Eased(project.apply(cameras.get(fromFree ? 0 : cameras.size() - 1)), tile);
	}

	@Value
	static class Eased
	{
		Shape shape;
		/** A click on it hits throughout the ease; a tile is shown where it settles either way. */
		boolean holds;
	}

	private static List<CameraState> easeCameras(DoubleFunction<CameraState> cameraAt)
	{
		CameraState first = cameraAt.apply(0);
		CameraState last = cameraAt.apply(Double.POSITIVE_INFINITY);
		if (first.equals(last))
		{
			return List.of(first);
		}
		return List.of(first, cameraAt.apply(EASE_MIDPOINT_MS), last);
	}

	/**
	 * Where the player stood when this route's transition moved them last time, if it's in the scene. Only for an
	 * object or NPC, which the player walks up to; a spell or item starts wherever they are.
	 */
	private LocalPoint departure()
	{
		Tile tile = route.getDeparture();
		List<ClickKey> pending = routes.getTracker().getPending();
		ClickKey.Kind kind = routeArrivalTick >= 0 ? arrivalKind : pending.isEmpty() ? null : pending.get(0).getKind();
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

	/** The models' clickbox; for models wholly off screen, their bounding box, so a label can still point at them. */
	private static Shape clickbox(CameraState camera, List<PlacedModel> models)
	{
		List<Shape> boxes = new ArrayList<>();
		for (PlacedModel m : models)
		{
			boxes.add(Clickbox.of(camera, m));
		}
		Shape on = Clickbox.union(boxes);
		if (on != null)
		{
			return on;
		}
		boxes.clear();
		for (PlacedModel m : models)
		{
			boxes.add(Clickbox.offScreen(camera, m));
		}
		return Clickbox.union(boxes);
	}

	/** A mouse pointer with its tip at the centre of the blue highlight. */
	private static BufferedImage icon(boolean dot)
	{
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0, 195, 235, 155));
		g.fillRoundRect(0, 0, 13, 11, 6, 6);
		g.setColor(new Color(70, 226, 255));
		g.drawRoundRect(0, 0, 12, 10, 6, 6);
		Polygon pointer = new Polygon(new int[]{6, 6, 9, 11, 13, 11, 15},
			new int[]{5, 14, 12, 15, 14, 11, 11}, 7);
		g.setColor(Color.WHITE);
		g.fillPolygon(pointer);
		g.setColor(new Color(23, 35, 44));
		g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawPolygon(pointer);
		if (dot)
		{
			g.setColor(ColorScheme.BRAND_ORANGE);
			g.fillOval(10, 0, 6, 6);
		}
		g.dispose();
		return image;
	}

	@Provides
	PreHoverConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PreHoverConfig.class);
	}
}
