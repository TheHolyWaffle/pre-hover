package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.ModelGeometry;
import com.theholywaffle.prehover.projection.PlacedModel;
import java.util.ArrayList;
import java.util.List;
import lombok.Value;
import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** Turns live client state into the plain data the projection works on. Client thread only. */
public final class SceneReader
{
	/** A tile's corners from its centre in local units, SW, SE, NE, NW. Never write to them. */
	static final float[] CORNER_X = {-Perspective.LOCAL_HALF_TILE_SIZE, Perspective.LOCAL_HALF_TILE_SIZE,
		Perspective.LOCAL_HALF_TILE_SIZE, -Perspective.LOCAL_HALF_TILE_SIZE};
	static final float[] CORNER_Y = {-Perspective.LOCAL_HALF_TILE_SIZE, -Perspective.LOCAL_HALF_TILE_SIZE,
		Perspective.LOCAL_HALF_TILE_SIZE, Perspective.LOCAL_HALF_TILE_SIZE};

	private SceneReader()
	{
	}

	public static CameraState camera(Client client)
	{
		return new CameraState(client.getCameraFpX(), client.getCameraFpY(), client.getCameraFpZ(),
			client.getCameraFpPitch(), client.getCameraFpYaw(), client.getScale(), client.getViewportXOffset(),
			client.getViewportYOffset(), client.getViewportWidth(), client.getViewportHeight());
	}

	/** Local point of a tile on any plane, or null when it's outside the loaded scene. */
	/**
	 * Where the player is drawn from the centre of their tile, in local units: non-zero while a move still plays.
	 * Null when unknown.
	 */
	public static int[] drawnOffset(WorldView worldView, Player player)
	{
		LocalPoint drawn = player.getLocalLocation();
		LocalPoint tile = LocalPoint.fromWorld(worldView, player.getWorldLocation());
		return drawn == null || tile == null ? null
			: new int[]{drawn.getX() - tile.getX(), drawn.getY() - tile.getY()};
	}

	public static LocalPoint local(WorldView worldView, WorldPoint tile)
	{
		// The WorldPoint overload returns null for tiles on another plane than the player's.
		return LocalPoint.fromWorld(worldView, tile.getX(), tile.getY());
	}

	/**
	 * The object on {@code tile} that is {@code id}, or null. An object that changes form (a multiloc) also matches
	 * the IDs of its forms: Examine menu entries carry the form's ID, the scene the base one.
	 */
	public static TileObject object(Client client, WorldView worldView, WorldPoint tile, int id)
	{
		LocalPoint local = local(worldView, tile);
		Tile t = local == null ? null : sceneTile(worldView, local, tile.getPlane());
		if (t == null)
		{
			return null;
		}
		for (TileObject o : objectsOn(t))
		{
			if (is(client, o, id))
			{
				return o;
			}
		}
		return null;
	}

	/** The scene's tile at {@code local} on {@code plane}; null when there's none. */
	public static Tile sceneTile(WorldView worldView, LocalPoint local, int plane)
	{
		Scene scene = worldView.getScene();
		return scene == null || plane < 0 || plane >= Constants.MAX_Z ? null
			: scene.getTiles()[plane][local.getSceneX()][local.getSceneY()];
	}

	/** Every object on the tile, game objects first. */
	public static List<TileObject> objectsOn(Tile tile)
	{
		List<TileObject> out = new ArrayList<>();
		for (GameObject o : tile.getGameObjects())
		{
			if (o != null)
			{
				out.add(o);
			}
		}
		for (TileObject o : new TileObject[]{tile.getWallObject(), tile.getDecorativeObject(), tile.getGroundObject()})
		{
			if (o != null)
			{
				out.add(o);
			}
		}
		return out;
	}

	private static boolean is(Client client, TileObject o, int id)
	{
		if (o.getId() == id)
		{
			return true;
		}
		ObjectComposition c = client.getObjectDefinition(o.getId());
		if (c == null || c.getImpostorIds() == null)
		{
			return false;
		}
		for (int form : c.getImpostorIds())
		{
			if (form == id)
			{
				return true;
			}
		}
		return false;
	}

	/** Height of the ground the camera follows on {@code plane} at {@code point}; negative is up. */
	public static int ground(Client client, LocalPoint point, int plane)
	{
		return Perspective.getTileHeight(client, point, plane);
	}

	public static FocalPointModel.Ground ground(Client client, WorldView worldView, int plane)
	{
		return (x, y) -> ground(client, new LocalPoint((int) x, (int) y, worldView), plane);
	}

	/**
	 * A tile as a flat model on the ground, so it projects like an object's models. Bounding box only: its clickbox is
	 * the tile's outline.
	 */
	public static PlacedModel tile(Client client, WorldView worldView, LocalPoint centre)
	{
		FocalPointModel.Ground ground = ground(client, worldView, worldView.getPlane());
		int z = (int) ground.at(centre.getX(), centre.getY());
		float[] heights = cornerHeights(ground, centre.getX(), centre.getY(), z);
		int low = Integer.MAX_VALUE;
		int high = Integer.MIN_VALUE;
		for (float h : heights)
		{
			low = Math.min(low, (int) h);
			high = Math.max(high, (int) h);
		}
		ModelGeometry geometry = new ModelGeometry(4, CORNER_X, heights, CORNER_Y, 2, new int[]{0, 0},
			new int[]{1, 2}, new int[]{2, 3}, new int[]{0, 0}, true);
		int half = Perspective.LOCAL_HALF_TILE_SIZE;
		return new PlacedModel(geometry, 0, new int[]{0, (low + high) / 2, 0},
			new int[]{half, (high - low + 1) / 2, half}, centre.getX(), centre.getY(), z);
	}

	/** The ground height at each of {@link #CORNER_X} / {@link #CORNER_Y}, less {@code z}. */
	static float[] cornerHeights(FocalPointModel.Ground ground, int x, int y, int z)
	{
		float[] heights = new float[4];
		for (int i = 0; i < 4; i++)
		{
			heights[i] = (float) ground.at(x + CORNER_X[i], y + CORNER_Y[i]) - z;
		}
		return heights;
	}

	/** The models {@code TileObject.getClickbox()} is made of, as {@code Perspective.getClickbox} is called with. */
	public static List<PlacedModel> models(TileObject object)
	{
		List<PlacedModel> out = new ArrayList<>(2);
		renderables(object, (r, orientation, x, y, z) -> add(out, r, orientation, x, y, z));
		return out;
	}

	/** The models an object is drawn with, as they are: to picture it. */
	public static List<Model> rawModels(TileObject object)
	{
		List<Model> out = new ArrayList<>(2);
		for (RawPlaced p : rawPlacedModels(object))
		{
			out.add(p.getModel());
		}
		return out;
	}

	/** A model as it is, with where it's drawn and how it's turned. */
	@Value
	public static class RawPlaced
	{
		Model model;
		/** 0-2047. */
		int orientation;
		int x;
		int y;
		int z;
	}

	/** The models an object is drawn with, as they are, placed: to picture it with what's around it. */
	public static List<RawPlaced> rawPlacedModels(TileObject object)
	{
		List<RawPlaced> out = new ArrayList<>(2);
		renderables(object, (r, orientation, x, y, z) ->
		{
			Model m = model(r);
			if (m != null)
			{
				out.add(new RawPlaced(m, orientation, x, y, z));
			}
		});
		return out;
	}

	private interface PlacedRenderable
	{
		void accept(Renderable renderable, int orientation, int x, int y, int z);
	}

	/** Each of the object's renderables, with where it's drawn; some may be null. */
	private static void renderables(TileObject object, PlacedRenderable to)
	{
		int x = object.getX();
		int y = object.getY();
		int z = object.getZ();
		if (object instanceof GameObject)
		{
			GameObject o = (GameObject) object;
			to.accept(o.getRenderable(), o.getModelOrientation(), x, y, z);
		}
		else if (object instanceof WallObject)
		{
			WallObject o = (WallObject) object;
			to.accept(o.getRenderable1(), 0, x, y, z);
			to.accept(o.getRenderable2(), 0, x, y, z);
		}
		else if (object instanceof DecorativeObject)
		{
			DecorativeObject o = (DecorativeObject) object;
			to.accept(o.getRenderable(), 0, x + o.getXOffset(), y + o.getYOffset(), z);
			to.accept(o.getRenderable2(), 0, x, y, z);
		}
		else if (object instanceof GroundObject)
		{
			to.accept(((GroundObject) object).getRenderable(), 0, x, y, z);
		}
	}

	private static void add(List<PlacedModel> out, Renderable renderable, int orientation, int x, int y, int z)
	{
		Model model = model(renderable);
		if (model == null)
		{
			return;
		}
		AABB aabb = model.getAABB(orientation);
		ModelGeometry geometry = new ModelGeometry(model.getVerticesCount(), model.getVerticesX(),
			model.getVerticesY(), model.getVerticesZ(), model.getFaceCount(), model.getFaceIndices1(),
			model.getFaceIndices2(), model.getFaceIndices3(), model.getFaceColors3(), model.useBoundingBox());
		out.add(new PlacedModel(geometry, orientation,
			new int[]{aabb.getCenterX(), aabb.getCenterY(), aabb.getCenterZ()},
			new int[]{aabb.getExtremeX(), aabb.getExtremeY(), aabb.getExtremeZ()}, x, y, z));
	}

	private static Model model(Renderable renderable)
	{
		if (renderable == null)
		{
			return null;
		}
		return renderable instanceof Model ? (Model) renderable : renderable.getModel();
	}
}
