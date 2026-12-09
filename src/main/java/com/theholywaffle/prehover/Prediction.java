package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.route.Tile;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.util.Set;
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
	/** Before arrival: every point about as good as {@link #aim}. After: the live clickbox. */
	Shape clickbox;
	/** The point that hits from the most landings; null once arrived. */
	Point2D aim;
	/** Weighted share of landings where clicking {@link #aim} hits. */
	double coverage;
	/** Landing tiles (template tiles in instances) from which clicking {@link #aim} hits. */
	Set<Tile> covered;

	public boolean isLive()
	{
		return camera == null;
	}
}
