package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import java.awt.Shape;
import lombok.Value;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;

/**
 * Where {@code target}'s clickbox will be when a click lands just after the player appears on {@code landing}, for
 * one frame. After arrival it's the live clickbox instead.
 */
@Value
public class Prediction
{
	TileObject target;
	WorldPoint landing;
	/** The camera when a typical click lands; null once arrived. */
	CameraState camera;
	Shape clickbox;
	/** Where the target stays throughout the usual click window; null when it moves too far, or once arrived. */
	Shape aim;

	public boolean isLive()
	{
		return camera == null;
	}
}
