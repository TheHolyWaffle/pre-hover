package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.PlacedModel;
import com.theholywaffle.prehover.projection.Snapshot;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class SceneReaderTest
{
	private static final int BASE = 29150;
	private static final int FORM = 31858;
	private static final WorldPoint ALTAR = new WorldPoint(3210, 3220, 1);

	private final Client client = mock(Client.class);
	private final WorldView worldView = mock(WorldView.class);
	private GameObject altar;

	@Before
	public void setUp()
	{
		when(worldView.getBaseX()).thenReturn(3200);
		when(worldView.getBaseY()).thenReturn(3200);
		when(worldView.getSizeX()).thenReturn(Constants.SCENE_SIZE);
		when(worldView.getSizeY()).thenReturn(Constants.SCENE_SIZE);
		Scene scene = mock(Scene.class);
		Tile[][][] tiles = new Tile[Constants.MAX_Z][Constants.SCENE_SIZE][Constants.SCENE_SIZE];
		Tile tile = mock(Tile.class);
		altar = mock(GameObject.class);
		when(altar.getId()).thenReturn(BASE);
		when(tile.getGameObjects()).thenReturn(new GameObject[]{null, altar});
		tiles[1][10][20] = tile;
		when(scene.getTiles()).thenReturn(tiles);
		when(worldView.getScene()).thenReturn(scene);
		ObjectComposition multiloc = mock(ObjectComposition.class);
		when(multiloc.getImpostorIds()).thenReturn(new int[]{FORM - 1, FORM});
		when(client.getObjectDefinition(BASE)).thenReturn(multiloc);
	}

	@Test
	public void findsAnObjectByItsBaseId()
	{
		assertSame(altar, SceneReader.object(client, worldView, ALTAR, BASE));
	}

	@Test
	public void findsAMultilocByTheIdOfAFormExamineShows()
	{
		assertSame(altar, SceneReader.object(client, worldView, ALTAR, FORM));
	}

	@Test
	public void otherIdsAndTilesMiss()
	{
		assertNull(SceneReader.object(client, worldView, ALTAR, 12345));
		assertNull(SceneReader.object(client, worldView, ALTAR.dx(1), BASE));
	}

	@Test
	public void aTileIsAFlatModelOnItsCorners()
	{
		int[][][] heights = new int[Constants.MAX_Z][Constants.SCENE_SIZE + 1][Constants.SCENE_SIZE + 1];
		heights[1][10][20] = -100;
		heights[1][11][20] = -120;
		heights[1][11][21] = -140;
		heights[1][10][21] = -100;
		when(worldView.getTileHeights()).thenReturn(heights);
		when(worldView.getTileSettings()).thenReturn(new byte[Constants.MAX_Z][Constants.SCENE_SIZE][Constants.SCENE_SIZE]);
		when(client.getWorldView(anyInt())).thenReturn(worldView);

		when(worldView.getPlane()).thenReturn(1);
		PlacedModel tile = SceneReader.tile(client, worldView, new LocalPoint(10 * 128 + 64, 20 * 128 + 64, worldView));
		List<float[]> corners = Snapshot.localPoints(List.of(tile));
		assertEquals(4, corners.size());
		assertArrayEquals(new float[]{1280, 2560, -100}, corners.get(0), 0);
		assertArrayEquals(new float[]{1408, 2560, -120}, corners.get(1), 0);
		assertArrayEquals(new float[]{1408, 2688, -140}, corners.get(2), 0);
		assertArrayEquals(new float[]{1280, 2688, -100}, corners.get(3), 0);
		// The bounding box spans the corners' heights.
		assertEquals(-140, tile.getZ() + tile.getAabbCenter()[1] - tile.getAabbExtreme()[1]);
		assertEquals(-100, tile.getZ() + tile.getAabbCenter()[1] + tile.getAabbExtreme()[1]);
	}
}
