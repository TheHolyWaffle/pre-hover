package com.theholywaffle.prehover;

import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.Target;
import java.util.Map;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class RoutePlanTest
{
	@Test
	public void theCameraEasesFromWhereItLookedAsThePlayerBecameFreeUnlessItWouldSnap()
	{
		Destination d = new Destination();
		// Off the Seers' tightrope: the camera 340 units short of the landing as clicks start to work.
		d.setFreeFocus(new int[]{0, 340});
		assertArrayEquals(new int[]{0, 340}, plan(d).getFreeFocus());
		d.setFreeFocus(new int[]{0, 900});
		assertNull(plan(d).getFreeFocus());
		d.setFreeFocus(null);
		assertNull(plan(d).getFreeFocus());
	}

	private static RoutePlan plan(Destination d)
	{
		return RoutePlan.of(d, Map.of("2710,3480,2", 3), new Target(), o -> null);
	}
}
