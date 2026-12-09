package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import java.awt.Shape;
import lombok.Value;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;

/**
 * Where to click {@code target} after the player appears on {@code landing}, for one frame. After arrival it's the
 * live clickbox.
 */
@Value
public class Prediction
{
	TileObject target;
	WorldPoint landing;
	/** The camera when the click is expected to land; null once arrived. */
	CameraState camera;
	Shape clickbox;

	public boolean isLive()
	{
		return camera == null;
	}
}
