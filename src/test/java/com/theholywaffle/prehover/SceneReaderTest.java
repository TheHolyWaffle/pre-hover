package com.theholywaffle.prehover;

import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import org.junit.Before;
import org.junit.Test;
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
}
