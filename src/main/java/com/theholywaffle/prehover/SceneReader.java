package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.ModelGeometry;
import com.theholywaffle.prehover.projection.PlacedModel;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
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
		if (local == null || tile.getPlane() < 0 || tile.getPlane() >= Constants.MAX_Z)
		{
			return null;
		}
		Scene scene = worldView.getScene();
		if (scene == null)
		{
			return null;
		}
		Tile t = scene.getTiles()[tile.getPlane()][local.getSceneX()][local.getSceneY()];
		if (t == null)
		{
			return null;
		}
		for (GameObject o : t.getGameObjects())
		{
			if (o != null && is(client, o, id))
			{
				return o;
			}
		}
		for (TileObject o : new TileObject[]{t.getWallObject(), t.getDecorativeObject(), t.getGroundObject()})
		{
			if (o != null && is(client, o, id))
			{
				return o;
			}
		}
		return null;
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
		renderables(object, (r, orientation, x, y, z) ->
		{
			Model m = model(r);
			if (m != null)
			{
				out.add(m);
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
