package com.theholywaffle.prehover;

import java.awt.Canvas;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import net.runelite.api.Point;
import com.theholywaffle.prehover.projection.CameraState;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class PreHoverOverlayTest
{
	private final FontMetrics metrics = new Canvas().getFontMetrics(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
	private final Rectangle box = new Rectangle(100, 200, 60, 40);

	private Point at(LabelPosition position)
	{
		return PreHoverOverlay.labelAt(metrics, "Altar", box, position);
	}

	@Test
	public void labelsSitOutsideTheHighlightOnTheirSide()
	{
		int width = metrics.stringWidth("Altar");
		assertTrue(at(LabelPosition.TOP).getY() < box.y);
		assertTrue(at(LabelPosition.BOTTOM).getY() - metrics.getAscent() > box.y + box.height);
		assertTrue(at(LabelPosition.LEFT).getX() + width < box.x);
		assertTrue(at(LabelPosition.RIGHT).getX() > box.x + box.width);
		assertEquals(at(LabelPosition.TOP).getX(), at(LabelPosition.CENTER).getX());
		assertTrue(box.contains(at(LabelPosition.CENTER).getX(), at(LabelPosition.CENTER).getY()));
	}

	private final Rectangle view = new Rectangle(0, 0, 800, 600);

	@Test
	public void aLabelInViewHasNoArrow()
	{
		PreHoverOverlay.Placement p = PreHoverOverlay.place(metrics, "Altar", box, LabelPosition.TOP, view);
		assertEquals(at(LabelPosition.TOP), p.text);
		assertTrue(Double.isNaN(p.arrow));
	}

	@Test
	public void anObjectPartlyOffTheRightEdgeKeepsItsLabelInViewWithAnArrowThatWay()
	{
		Rectangle off = new Rectangle(780, 300, 60, 40);
		PreHoverOverlay.Placement p = PreHoverOverlay.place(metrics, "Altar", off, LabelPosition.CENTER, view);
		// The label, and the arrow beyond it, both in view.
		assertTrue(p.text.getX() + metrics.stringWidth("Altar") + 4 + 7 <= view.width);
		assertTrue(Math.cos(p.arrow) > 0.9);
	}

	@Test
	public void anObjectAboveTheViewGetsItsLabelAtTheTopPointingUp()
	{
		Rectangle above = new Rectangle(300, -200, 60, 40);
		PreHoverOverlay.Placement p = PreHoverOverlay.place(metrics, "Altar", above, LabelPosition.TOP, view);
		assertTrue(p.text.getY() - metrics.getAscent() - 4 - 7 >= 0);
		assertTrue(Math.sin(p.arrow) < -0.9);
	}

	@Test
	public void aLabelThatStaysInViewHasNoArrowEvenIfItsObjectIsPartlyOff()
	{
		Rectangle big = new Rectangle(300, 400, 200, 400);
		PreHoverOverlay.Placement p = PreHoverOverlay.place(metrics, "Portal", big, LabelPosition.TOP, view);
		assertEquals(PreHoverOverlay.labelAt(metrics, "Portal", big, LabelPosition.TOP), p.text);
		assertTrue(Double.isNaN(p.arrow));
	}

	@Test
	public void theCursorOnThePredictionCountsAsAimedOnlyBeforeArrival()
	{
		CameraState camera = new CameraState(0, 0, 0, 0, 0, 512, 0, 0, 800, 600);
		Prediction before = new Prediction(null, camera, box, new Point2D.Double(130, 220), 1, null, null);
		Prediction after = new Prediction(null, null, box, null, 1, null, null);
		assertTrue(PreHoverOverlay.aimed(before, new Point(130, 220)));
		assertFalse(PreHoverOverlay.aimed(before, new Point(10, 10)));
		assertFalse(PreHoverOverlay.aimed(before, null));
		assertFalse(PreHoverOverlay.aimed(after, new Point(130, 220)));
	}
}
