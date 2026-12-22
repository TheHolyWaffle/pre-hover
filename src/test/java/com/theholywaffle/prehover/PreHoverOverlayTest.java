package com.theholywaffle.prehover;

import com.theholywaffle.prehover.landing.LandingArea;
import com.theholywaffle.prehover.projection.CameraState;
import com.theholywaffle.prehover.route.Target;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.geometry.SimplePolygon;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
		Prediction before = new Prediction(null, camera, box, new Point2D.Double(130, 220), 1, null, null, false, false);
		Prediction after = new Prediction(null, null, box, null, 1, null, null, false, false);
		assertTrue(PreHoverOverlay.aimed(before, new Point(130, 220)));
		assertFalse(PreHoverOverlay.aimed(before, new Point(10, 10)));
		assertFalse(PreHoverOverlay.aimed(before, null));
		assertFalse(PreHoverOverlay.aimed(after, new Point(130, 220)));
	}

	@Test
	public void aHighlightThatWouldTakeAClickGlowsWhetherOrNotTheCursorIsOnIt()
	{
		for (boolean aimed : new boolean[]{false, true})
		{
			assertFalse(glowsOutside(aimed, false));
			assertTrue(glowsOutside(aimed, true));
		}
	}

	/** Whether drawing {@link #box} leaves paint a few px outside it. */
	private boolean glowsOutside(boolean aimed, boolean ready)
	{
		BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		PreHoverOverlay.highlight(g, box, new Color(0, 255, 255, 160), aimed, ready, false);
		g.dispose();
		return (image.getRGB(box.x - 3, box.y + box.height / 2) >>> 24) > 0;
	}

	@Test
	public void aHighlightRightForAMomentOnlyHasADashedEdge()
	{
		assertFalse(edgeHasGaps(false));
		assertTrue(edgeHasGaps(true));
	}

	/** Whether {@link #box}'s top edge has unpainted stretches. */
	private boolean edgeHasGaps(boolean fleeting)
	{
		BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		PreHoverOverlay.highlight(g, box, new Color(0, 255, 255), false, false, fleeting);
		g.dispose();
		// Just outside the fill: only the edge paints there.
		for (int x = box.x + 2; x < box.x + box.width - 2; x++)
		{
			if ((image.getRGB(x, box.y - 1) >>> 24) == 0)
			{
				return true;
			}
		}
		return false;
	}

	@Test
	public void aSharpCornerDrawsNoSpikePastTheHighlight()
	{
		// A narrow clickbox, as a thin overlap leaves: a 15 degree corner at its tip.
		Polygon sliver = new Polygon(new int[]{100, 200, 100}, new int[]{200, 213, 226}, 3);
		for (boolean fleeting : new boolean[]{false, true})
		{
			for (boolean aimed : new boolean[]{false, true})
			{
				BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = image.createGraphics();
				PreHoverOverlay.highlight(g, sliver, new Color(0, 255, 255), aimed, true, fleeting);
				g.dispose();
				for (int x = 205; x < 400; x++)
				{
					for (int y = 190; y < 220; y++)
					{
						assertEquals("painted at " + x + "," + y, 0, image.getRGB(x, y) >>> 24);
					}
				}
			}
		}
	}

	private final PreHoverPlugin plugin = mock(PreHoverPlugin.class);
	private final PreHoverConfig config = mock(PreHoverConfig.class, CALLS_REAL_METHODS);
	private final Client client = mock(Client.class);
	/** Off to the right of {@link #box}. */
	private final Rectangle other = new Rectangle(300, 200, 40, 40);

	/** What {@code predictions} look like with the countdown at {@code style} and {@code countdown}. */
	private BufferedImage render(CountdownStyle style, Countdown countdown, Prediction... predictions)
	{
		doReturn(style).when(config).countdown();
		when(plugin.predict()).thenReturn(List.of(predictions));
		when(plugin.countdown()).thenReturn(countdown);
		when(client.getViewportWidth()).thenReturn(500);
		when(client.getViewportHeight()).thenReturn(500);
		BufferedImage image = new BufferedImage(500, 500, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		new PreHoverOverlay(plugin, config, client).render(g);
		g.dispose();
		return image;
	}

	private static Prediction prediction(Shape clickbox, Shape outline, List<LandingArea.Copy> copies, boolean clickable)
	{
		Target target = new Target(1, 1, "Altar", null, Target.Source.MANUAL, Target.State.ON, List.of());
		return new Prediction(target, new CameraState(0, 0, 0, 0, 0, 512, 0, 0, 500, 500), clickbox, null, 1, outline,
			copies, false, clickable);
	}

	private static boolean same(BufferedImage a, BufferedImage b)
	{
		return Arrays.equals(a.getRGB(0, 0, 500, 500, null, 0, 500), b.getRGB(0, 0, 500, 500, null, 0, 500));
	}

	/** Distance in px from the left edge of {@code box} out to the first white, on its middle row; -1 for none. */
	private static int whiteBeside(BufferedImage image, Rectangle box)
	{
		for (int gap = 1; gap < 90 && gap <= box.x; gap++)
		{
			int rgb = image.getRGB(box.x - gap, box.y + box.height / 2);
			if ((rgb >>> 24) > 40 && (rgb & 0xff0000) >> 16 > 200)
			{
				return gap;
			}
		}
		return -1;
	}

	@Test
	public void withTheCountdownOffNothingChangesOrIsAskedFor()
	{
		Prediction p = prediction(box, null, null, false);
		BufferedImage off = render(CountdownStyle.OFF, new Countdown(2, 1.5), p);
		verify(plugin, never()).countdown();
		// The same as with one that has nothing to tell.
		assertTrue(same(off, render(CountdownStyle.OUTLINE_AND_NUMBER, null, p)));
		assertFalse(same(off, render(CountdownStyle.OUTLINE, new Countdown(2, 1.5), p)));
	}

	@Test
	public void theOutlineClosesInAndWaitsJustOutside()
	{
		Prediction p = prediction(box, null, null, false);
		// 5 px and 14 more per tick left, less half its width.
		assertEquals(5 + 3 * 14, whiteBeside(render(CountdownStyle.OUTLINE, new Countdown(3, 3), p), box), 2);
		assertEquals(5 + 21, whiteBeside(render(CountdownStyle.OUTLINE, new Countdown(2, 1.5), p), box), 2);
		assertEquals(5, whiteBeside(render(CountdownStyle.OUTLINE, new Countdown(1, 0), p), box), 2);
	}

	@Test
	public void theOutlineFadesInJustBeforeTheLastThreeTicks()
	{
		Prediction p = prediction(box, null, null, false);
		BufferedImage none = render(CountdownStyle.OUTLINE, null, p);
		assertTrue(same(none, render(CountdownStyle.OUTLINE, new Countdown(4, 3.7), p)));
		assertFalse(same(none, render(CountdownStyle.OUTLINE, new Countdown(4, 3.3), p)));
	}

	@Test
	public void theNumberCountsAllTheWayAlsoWithTheOutline()
	{
		Prediction p = prediction(box, null, null, false);
		Countdown last = new Countdown(1, 0.5);
		BufferedImage none = render(CountdownStyle.NUMBER, null, p);
		assertFalse(same(none, render(CountdownStyle.NUMBER, last, p)));
		assertFalse(same(render(CountdownStyle.OUTLINE, last, p), render(CountdownStyle.OUTLINE_AND_NUMBER, last, p)));

		assertEquals("Tightrope 12", PreHoverOverlay.labelText("Tightrope", 12));
		assertEquals("Tightrope", PreHoverOverlay.labelText("Tightrope", 0));
		assertEquals("12", PreHoverOverlay.labelText(null, 12));
		assertEquals("", PreHoverOverlay.labelText(null, 0));
	}

	@Test
	public void aHighlightThatTakesClicksHasNoCountdownWhateverWasExpected()
	{
		Prediction ready = prediction(box, null, null, true);
		BufferedImage none = render(CountdownStyle.OUTLINE_AND_NUMBER, null, ready);
		assertTrue(same(none, render(CountdownStyle.OUTLINE_AND_NUMBER, new Countdown(1, 0.5), ready)));
		assertTrue(same(none, render(CountdownStyle.NUMBER, new Countdown(5, 4.5), ready)));
	}

	@Test
	public void ofSeveralHighlightsOnlyTheOneByTheCursorCountsDown()
	{
		Prediction a = prediction(box, null, null, false);
		Prediction b = prediction(other, null, null, false);
		assertSame(a, PreHoverOverlay.counted(List.of(a, b), null));
		assertSame(b, PreHoverOverlay.counted(List.of(a, b), new Point(310, 210)));
		assertSame(b, PreHoverOverlay.counted(List.of(a, b), new Point(260, 210)));
		assertSame(a, PreHoverOverlay.counted(List.of(a, b), new Point(180, 210)));
		// On one that lies within another's bounds.
		Prediction ring = prediction(new Polygon(new int[]{0, 400, 0}, new int[]{0, 0, 400}, 3), null, null, false);
		Prediction corner = prediction(new Rectangle(320, 320, 50, 50), null, null, false);
		assertSame(corner, PreHoverOverlay.counted(List.of(ring, corner), new Point(330, 330)));

		// Beside one, but within the bounds of the other.
		assertSame(corner, PreHoverOverlay.counted(List.of(ring, corner), new Point(315, 330)));

		when(client.getMouseCanvasPosition()).thenReturn(new Point(310, 210));
		BufferedImage image = render(CountdownStyle.OUTLINE, new Countdown(2, 1), a, b);
		assertEquals(-1, whiteBeside(image, box));
		assertEquals(19, whiteBeside(image, other), 2);
	}

	@Test
	public void theOutlineStaysOutsideEveryPartOfTheHighlight()
	{
		assertEquals(new Rectangle(95, 195, 60, 60), PreHoverOverlay.grown(new Rectangle(100, 200, 50, 50), 5)
			.getBounds());

		// The game's own shape, whose path ends in its first corner without closing.
		SimplePolygon box = new SimplePolygon(new int[]{100, 150, 150, 100}, new int[]{200, 200, 250, 250}, 4);
		Shape round = PreHoverOverlay.grown(box, 20);
		for (int[] corner : new int[][]{{88, 188}, {162, 188}, {162, 262}, {88, 262}})
		{
			assertTrue(round.contains(corner[0], corner[1]));
		}

		Area parts = new Area(new Rectangle(0, 0, 100, 100));
		parts.add(new Area(new Rectangle(200, 0, 100, 100)));
		parts.add(new Area(new Rectangle(0, 80, 300, 20)));
		Shape outline = PreHoverOverlay.grown(parts, 5);
		// In the hollow between them: 5 px off each.
		assertTrue(outline.contains(104, 40));
		assertFalse(outline.contains(106, 40));
		assertFalse(outline.contains(194, 40));
		assertTrue(outline.contains(196, 40));
		assertFalse(outline.contains(150, 74));
		assertTrue(outline.contains(150, 76));
	}

	@Test
	public void aRandomLandingClosesInOnTheSolidSpotNotTheCopies()
	{
		Prediction spread = prediction(new Rectangle(20, 100, 400, 300), box,
			List.of(new LandingArea.Copy(new Rectangle(20, 100, 200, 300), 0.1)), false);
		assertEquals(19, whiteBeside(render(CountdownStyle.OUTLINE, new Countdown(1, 1), spread), box), 2);
	}
}
