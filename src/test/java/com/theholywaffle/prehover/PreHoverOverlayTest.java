package com.theholywaffle.prehover;

import java.awt.Canvas;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import net.runelite.api.Point;
import static org.junit.Assert.assertEquals;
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
}
