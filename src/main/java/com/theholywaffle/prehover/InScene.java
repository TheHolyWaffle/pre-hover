package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.PlacedModel;
import java.awt.Shape;
import java.util.List;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/** One of a target's objects, or its tile, in the loaded scene. Client thread only. */
final class InScene
{
	/** Null for a tile. */
	@Getter
	private final TileObject object;
	private final Client client;
	@Getter
	private final LocalPoint location;
	/** Null for an object. */
	private final PlacedModel tile;

	private InScene(TileObject object, Client client, LocalPoint location, PlacedModel tile)
	{
		this.object = object;
		this.client = client;
		this.location = location;
		this.tile = tile;
	}

	static InScene object(TileObject object)
	{
		return new InScene(object, null, object.getLocalLocation(), null);
	}

	static InScene tile(Client client, WorldView worldView, LocalPoint centre)
	{
		return new InScene(null, client, centre, SceneReader.tile(client, worldView, centre));
	}

	boolean isTile()
	{
		return object == null;
	}

	/** As {@link SceneReader#models}. */
	List<PlacedModel> models()
	{
		return object != null ? SceneReader.models(object) : List.of(tile);
	}

	/** Null when it's off screen. */
	Shape clickbox()
	{
		return object != null ? object.getClickbox() : Perspective.getCanvasTilePoly(client, location);
	}
}
