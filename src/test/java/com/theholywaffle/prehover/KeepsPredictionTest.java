package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** When the prediction made before a transition stays up instead of the live clickbox. */
public class KeepsPredictionTest
{
	private final CameraState before = new CameraState(6400, 6600, -1970, 0.82f, 1.24f, 385, 0, 0, 819, 711);
	private final Prediction predicted = new Prediction(null, before, new Rectangle(100, 100, 40, 40),
		new Point2D.Double(120, 120), 1, null, null, false, false);

	private final CameraState climbing = new CameraState(6450, 6700, -1400, 0.82f, 1.24f, 385, 0, 0, 819, 711);

	@Test
	public void underWayThePredictionStaysUntilTheLiveBoxCoversIt()
	{
		// The Seers' wall: plane 1, then the roof two ticks later, the camera still below.
		assertTrue(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(100, 300, 40, 40), climbing, false));
		// On the roof, the camera half way there.
		assertTrue(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(120, 100, 60, 40), climbing, true));
		// The camera caught up: the live box holds the part that was clickable all along, and more.
		assertFalse(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(98, 95, 90, 50), climbing, true));
	}

	@Test
	public void aLiveBoxSlidingOverThePredictionOnTheWayDoesNotTakeOver()
	{
		// Mid-tightrope, the live box passes over where the target ends up.
		assertTrue(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(98, 95, 90, 50), climbing, false));
	}

	@Test
	public void turningTheCameraUnderWayShowsTheLiveBox()
	{
		CameraState turned = new CameraState(6400, 6600, -1970, 0.82f, 2.0f, 385, 0, 0, 819, 711);
		assertFalse(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(100, 300, 40, 40), turned, true));
	}

	@Test
	public void landedOrNothingPredictedShowsTheLiveBox()
	{
		assertFalse(PreHoverPlugin.keepsPrediction(predicted, new Rectangle(100, 300, 40, 40), null, true));
		assertFalse(PreHoverPlugin.keepsPrediction(null, new Rectangle(100, 300, 40, 40), before, true));
	}

	@Test
	public void aPredictionTakesAClickWhileTheLiveBoxCoversIt()
	{
		// Off a tightrope, the camera still easing: the live box slides but still holds the aim.
		assertTrue(PreHoverPlugin.clickable(predicted, new Rectangle(95, 98, 60, 44)));
		// Slid off it.
		assertFalse(PreHoverPlugin.clickable(predicted, new Rectangle(125, 98, 60, 44)));
	}
}
