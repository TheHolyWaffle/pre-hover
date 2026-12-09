package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import java.awt.Shape;
import lombok.Value;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;

/**
 * Where {@code target}'s clickbox will be the moment the player appears on {@code landing}, for one frame. After
 * arrival it's the live clickbox instead.
 */
@Value
public class Prediction
{
	TileObject target;
	WorldPoint landing;
	/** The camera at the moment of arrival; null once arrived. */
	CameraState camera;
	Shape clickbox;

	public boolean isLive()
	{
		return camera == null;
	}
}
