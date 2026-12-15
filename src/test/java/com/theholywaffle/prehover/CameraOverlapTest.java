package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.projection.Clickbox;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.List;
import java.util.function.Function;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class CameraOverlapTest
{
	private final CameraState start = new CameraState(0, 0, 0, 0, 0, 512, 0, 0, 800, 600);
	private final CameraState settled = start.translate(10, 0, 0);
	private final CameraState partway = start.translate(5, 6, 0);

	@Test
	public void retainsOnlyTheOverlapOfAllCameraPositions()
	{
		Shape overlap = Clickbox.overlap(List.of(start, partway, settled),
			c -> new Rectangle((int) c.getX(), (int) c.getY(), 20, 20));
		assertEquals(new Rectangle(10, 6, 10, 14), overlap.getBounds());
	}

	@Test
	public void disjointStartAndSettledViewsHaveNoAim()
	{
		assertNull(Clickbox.overlap(List.of(start, partway, settled),
			c -> new Rectangle((int) c.getX(), 0, 5, 20)));
	}

	@Test
	public void aMissingMidpointHasNoAimEvenWhenTheStartAndEndOverlap()
	{
		assertNull(Clickbox.overlap(List.of(start, partway, settled),
			c -> c.equals(partway) ? null : new Rectangle(0, 0, 20, 20)));
	}

	@Test
	public void aTileShowsWhereItSettles()
	{
		List<CameraState> ease = List.of(start, partway, settled);
		Function<CameraState, Shape> big = c -> new Rectangle((int) c.getX(), 0, 20, 20);
		assertEquals(new Rectangle(10, 0, 20, 20), PreHoverPlugin.eased(ease, big, true).getBounds());
		assertEquals(new Rectangle(10, 0, 10, 20), PreHoverPlugin.eased(ease, big, false).getBounds());
	}

	@Test
	public void anObjectThatNoSpotHoldsThroughTheEaseShowsWhereItSettles()
	{
		// A jump down from a roof: the camera drops so far that the far-off target moves past itself.
		List<CameraState> ease = List.of(start, partway, settled);
		Function<CameraState, Shape> small = c -> new Rectangle((int) c.getX(), 0, 5, 5);
		assertEquals(new Rectangle(10, 0, 5, 5), PreHoverPlugin.eased(ease, small, false).getBounds());
	}
}
