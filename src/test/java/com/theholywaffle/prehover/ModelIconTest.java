package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Model;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.TextureProvider;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ModelIconTest
{
	/** A 64-unit cube standing on the ground (model y up is negative), its top red and its sides grey. */
	private static ModelIcon.Mesh cube(boolean hidden)
	{
		float[] x = {-32, 32, 32, -32, -32, 32, 32, -32};
		float[] y = {0, 0, 0, 0, -64, -64, -64, -64};
		float[] z = {-32, -32, 32, 32, -32, -32, 32, 32};
		int[][] quads = {{4, 5, 6, 7}, {0, 1, 5, 4}, {1, 2, 6, 5}, {2, 3, 7, 6}, {3, 0, 4, 7}};
		int[] a = new int[10];
		int[] b = new int[10];
		int[] c = new int[10];
		int[] colour = new int[10];
		int[] flat = new int[10];
		for (int q = 0; q < quads.length; q++)
		{
			int[] v = quads[q];
			a[2 * q] = v[0];
			b[2 * q] = v[1];
			c[2 * q] = v[2];
			a[2 * q + 1] = v[0];
			b[2 * q + 1] = v[2];
			c[2 * q + 1] = v[3];
			// Hue 0, saturation 7, lightness 64: red. Saturation 0: grey.
			colour[2 * q] = colour[2 * q + 1] = q == 0 ? 7 << 7 | 64 : 64;
			flat[2 * q] = flat[2 * q + 1] = hidden ? -2 : -1;
		}
		return new ModelIcon.Mesh(x, y, z, a, b, c, colour, colour, flat, null, null, a.length);
	}

	@Test
	public void drawsTheModelInItsColoursWithAnOutline()
	{
		BufferedImage image = ModelIcon.render(List.of(cube(false)), id -> 0);
		assertNotNull(image);
		assertEquals(ModelIcon.SIZE, image.getWidth());
		int opaque = 0;
		int red = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				int argb = image.getRGB(x, y);
				opaque += (argb >>> 24) == 0xFF ? 1 : 0;
				red += (argb >>> 24) == 0xFF && (argb >> 16 & 0xFF) > 2 * (argb >> 8 & 0xFF) ? 1 : 0;
			}
		}
		assertTrue("opaque " + opaque, opaque > 200);
		assertTrue("red " + red, red > 50);
		// The outline: dark, part see-through pixels around the picture.
		int outline = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				outline += image.getRGB(x, y) >>> 24 == 200 ? 1 : 0;
			}
		}
		assertTrue("outline " + outline, outline > 20);
	}

	@Test
	public void hiddenFacesDrawNothing()
	{
		assertNull(ModelIcon.render(List.of(cube(true)), id -> 0));
	}

	@Test
	public void storedAsTextAndBack()
	{
		assertNull(ModelIcon.read("not a picture"));
		Model model = model(cube(false));
		assertNotNull(ModelIcon.read(ModelIcon.pngOfModels(List.of(model), null)));
	}

	@Test
	public void texturedFacesUseTheirMaterialColour()
	{
		Model model = model(cube(false));
		short[] ids = new short[10];
		when(model.getFaceTextures()).thenReturn(ids);
		when(model.getFaceColors1()).thenReturn(new int[]{96, 96, 96, 96, 96, 96, 96, 96, 96, 96});
		TextureProvider textures = mock(TextureProvider.class);
		when(textures.load(0)).thenReturn(new int[]{0, 0x208030, 0x409050});
		BufferedImage image = ModelIcon.read(ModelIcon.pngOfModels(List.of(model), textures));
		assertEquals(0xFF246630, image.getRGB(ModelIcon.SIZE / 2, ModelIcon.SIZE / 2));
	}

	@Test
	public void aMountedTeleportLearnsItsPictureOnceAndReusesItForOtherDestinations()
	{
		Client client = mock(Client.class);
		WorldView view = Fixtures.worldView(client, 1900, 7000, 0);
		Scene scene = mock(Scene.class);
		when(view.getScene()).thenReturn(scene);
		net.runelite.api.Tile[][][] tiles = new net.runelite.api.Tile[Constants.MAX_Z]
			[Constants.SCENE_SIZE][Constants.SCENE_SIZE];
		when(scene.getTiles()).thenReturn(tiles);
		net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
		tiles[0][50][51] = tile;
		DecorativeObject pendant = mock(DecorativeObject.class);
		when(tile.getDecorativeObject()).thenReturn(pendant);
		when(tile.getGameObjects()).thenReturn(new GameObject[0]);
		int mountedPendant = 33417;
		when(pendant.getId()).thenReturn(mountedPendant);
		ModelIcon.Mesh source = cube(false);
		Model model = model(source);
		when(pendant.getRenderable()).thenReturn(model);

		Gson gson = new Gson();
		Routes routes = new Routes(client, mock(PreHoverConfig.class), mock(ConfigManager.class), gson, null,
			json -> { }, a -> { });
		Tile from = new Tile(1950, 7051, 0);
		Tile landing = new Tile(3764, 3880, 0);
		ClickKey root = new ClickKey(ClickKey.Kind.OBJECT, mountedPendant, "Fossil Island", from);
		Destination saved = routes.getBook().record(List.of(root), null, from, landing, 1);
		assertNull(saved.getIcon());

		MenuEntry click = mock(MenuEntry.class);
		when(click.getType()).thenReturn(MenuAction.GAME_OBJECT_SECOND_OPTION);
		when(click.getIdentifier()).thenReturn(mountedPendant);
		when(click.getOption()).thenReturn("Fossil Island");
		when(click.getTarget()).thenReturn("Digsite Pendant");
		when(click.getParam0()).thenReturn(50);
		when(click.getParam1()).thenReturn(51);
		routes.clicked(new MenuOptionClicked(click));

		Arrays.fill(source.colour3, -2);
		when(view.getScene()).thenReturn(null);
		routes.sceneLoading();
		routes.landed(new Arrival(List.of(root), from, landing, 1, Arrival.Reason.LOADING, 1, null));
		assertNotNull(ModelIcon.read(saved.getIcon()));
		ConfigManager restarted = mock(ConfigManager.class);
		when(restarted.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY))
			.thenReturn(gson.toJson(routes.getBook()));
		routes = new Routes(client, mock(PreHoverConfig.class), restarted, gson, null, json -> { }, a -> { });
		RouteBook copy = routes.getBook();
		assertEquals(saved.getIcon(), copy.destination(saved.getId()).getIcon());

		when(view.getScene()).thenReturn(scene);
		routes.clicked(new MenuOptionClicked(click));
		routes.landed(new Arrival(List.of(root), from, landing, 2, Arrival.Reason.LOADING, 1, null));
		assertEquals(saved.getIcon(), copy.destination(saved.getId()).getIcon());

		when(click.getOption()).thenReturn("Digsite");
		routes.clicked(new MenuOptionClicked(click));
		ClickKey digsite = new ClickKey(ClickKey.Kind.OBJECT, mountedPendant, "Digsite", from);
		Tile digsiteLanding = new Tile(3342, 3445, 0);
		routes.landed(new Arrival(List.of(digsite), from, digsiteLanding, 3, Arrival.Reason.LOADING, 1, null));
		assertEquals(saved.getIcon(), copy.destinationFor(List.of(digsite), digsiteLanding).getIcon());
		verify(pendant).getRenderable();
	}

	@Test
	public void aLoadedBirdhouseUpdatesItsSavedPictureWhenItChangesForm()
	{
		Client client = mock(Client.class);
		WorldView view = Fixtures.worldView(client, 3700, 3700, 0);
		Scene scene = mock(Scene.class);
		Player player = mock(Player.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getLocalPlayer()).thenReturn(player);
		when(view.getScene()).thenReturn(scene);
		when(player.getWorldLocation()).thenReturn(new WorldPoint(3750, 3751, 0));
		net.runelite.api.Tile[][][] tiles = new net.runelite.api.Tile[Constants.MAX_Z]
			[Constants.SCENE_SIZE][Constants.SCENE_SIZE];
		net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
		tiles[0][50][51] = tile;
		when(scene.getTiles()).thenReturn(tiles);
		GameObject birdhouse = mock(GameObject.class);
		when(birdhouse.getId()).thenReturn(ObjectID.BIRDHOUSE_4);
		when(tile.getGameObjects()).thenReturn(new GameObject[]{birdhouse});
		ObjectComposition definition = mock(ObjectComposition.class);
		ObjectComposition hole = mock(ObjectComposition.class);
		ObjectComposition built = mock(ObjectComposition.class);
		when(client.getObjectDefinition(ObjectID.BIRDHOUSE_4)).thenReturn(definition);
		when(definition.getImpostorIds()).thenReturn(new int[]{ObjectID.BIRDHOUSE_NOT_BUILT, ObjectID.BIRDHOUSE_REDWOOD_BUILT});
		when(hole.getId()).thenReturn(ObjectID.BIRDHOUSE_NOT_BUILT);
		when(built.getId()).thenReturn(ObjectID.BIRDHOUSE_REDWOOD_BUILT);
		when(definition.getImpostor()).thenReturn(hole);
		Model first = model(cube(false));
		when(birdhouse.getRenderable()).thenReturn(first);
		List<String> saves = new ArrayList<>();
		Routes routes = new Routes(client, mock(PreHoverConfig.class), mock(ConfigManager.class), new Gson(), null,
			saves::add, a -> { });
		Tile at = new Tile(3750, 3751, 0);
		Destination d = routes.getBook().record(List.of(new ClickKey(ClickKey.Kind.ITEM, 1, "Teleport", null)),
			null, null, at, 1);
		Target target = routes.getBook().addManual(d, "Redwood birdhouse", List.of(new ObjectSnapshot(birdhouse.getId(), at)));
		target.setIcon("legacy icon");
		routes.tick(player);
		String old = target.getIcon();
		assertNotNull(ModelIcon.read(old));
		assertEquals(1, saves.size());
		routes.tick(player);
		assertEquals(1, saves.size());
		routes.sceneLoading();
		routes.tick(player);
		// Its form hasn't changed, so the scene load doesn't draw it again.
		verify(client, times(1)).getTextureProvider();

		when(definition.getImpostor()).thenReturn(built);
		when(birdhouse.getRenderable()).thenReturn(null);
		routes.tick(player);
		assertEquals(old, target.getIcon());
		Model second = model(cube(false));
		when(second.getFaceColors1()).thenReturn(new int[10]);
		when(birdhouse.getRenderable()).thenReturn(second);
		routes.tick(player);
		assertNotEquals(old, target.getIcon());
		assertNotNull(ModelIcon.read(target.getIcon()));
		assertEquals(2, saves.size());
	}

	private static Model model(ModelIcon.Mesh mesh)
	{
		Model model = mock(Model.class);
		when(model.getFaceCount()).thenReturn(mesh.faceCount);
		when(model.getVerticesX()).thenReturn(mesh.x);
		when(model.getVerticesY()).thenReturn(mesh.y);
		when(model.getVerticesZ()).thenReturn(mesh.z);
		when(model.getFaceIndices1()).thenReturn(mesh.a);
		when(model.getFaceIndices2()).thenReturn(mesh.b);
		when(model.getFaceIndices3()).thenReturn(mesh.c);
		when(model.getFaceColors1()).thenReturn(mesh.colour1);
		when(model.getFaceColors2()).thenReturn(mesh.colour2);
		when(model.getFaceColors3()).thenReturn(mesh.colour3);
		return model;
	}

	@Test
	public void packedHslBecomesRgb()
	{
		int grey = ModelIcon.rgb(64);
		int r = grey >> 16 & 0xFF;
		assertTrue(Integer.toHexString(grey), r > 110 && r < 150 && Math.abs(r - (grey & 0xFF)) < 20);
		int red = ModelIcon.rgb(7 << 7 | 64);
		assertTrue(Integer.toHexString(red), (red >> 16 & 0xFF) > 200 && (red >> 8 & 0xFF) < 40);
	}
}
