package com.theholywaffle.prehover;

import com.theholywaffle.prehover.landing.LandingArea;
import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.route.Target;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.util.List;
import lombok.Value;
import lombok.With;

/** Where to click one of the route's targets once the player arrives, for one frame. After arrival it's the live clickbox. */
@Value
public class Prediction
{
	Target target;
	/** The camera when the click is expected to land; null once arrived. */
	CameraState camera;
	/** Before arrival: every point about as good as {@link #aim}. After: the live clickbox. */
	Shape clickbox;
	/** The point that hits from the most landings; null once arrived. */
	Point2D aim;
	/** Weighted share of landings where clicking {@link #aim} hits. */
	double coverage;
	/**
	 * Before arrival, where no spot hits from every landing: where the mouse has the least far to go on average (see
	 * {@link LandingArea.Result#leastTravel}); else null.
	 */
	Shape outline;
	/** Before arrival, where no spot hits from every landing: the target as seen from each landing; else null. */
	List<LandingArea.Copy> copies;
	/**
	 * Before arrival: no part of the target stays clickable while the camera eases after it, so this is where it is
	 * at one moment only (as clicks start to work, else once the camera settles).
	 */
	boolean fleeting;
	/** After arrival: a click on it now would work and hit the target. */
	@With
	boolean clickable;

	public boolean isLive()
	{
		return camera == null;
	}
}
