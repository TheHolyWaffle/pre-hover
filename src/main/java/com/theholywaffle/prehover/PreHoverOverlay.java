package com.theholywaffle.prehover;

import com.theholywaffle.prehover.landing.LandingArea;
import com.theholywaffle.prehover.route.Style;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.List;
import javax.inject.Inject;
import lombok.AllArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.util.ColorUtil;

class PreHoverOverlay extends Overlay
{
	private static final float[] DASHES = {6f, 4f};
	private static final BasicStroke OUTLINE = outline(2f, null);
	private static final BasicStroke AIMED_OUTLINE = outline(2.5f, null);
	private static final BasicStroke FLEETING_OUTLINE = outline(2f, DASHES);
	private static final BasicStroke AIMED_FLEETING_OUTLINE = outline(2.5f, DASHES);
	private static final BasicStroke READY_GLOW = new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final Color READY_GLOW_COLOR = new Color(255, 255, 255, 110);
	/** The countdown's outline: this far from the highlight as it should be over, and farther per tick left, in px. */
	private static final double COUNTDOWN_GAP = 5;
	private static final double COUNTDOWN_TICK_GAP = 14;
	/** How far its corners may be off from round, in px. */
	private static final double CORNER_FLATNESS = 2;
	/** Ticks left as it starts to fade in, and at which it has. */
	private static final double COUNTDOWN_FADE_FROM = 3.6;
	static final int COUNTDOWN_TICKS = 3;
	/** Gap between a highlight's edge and its label, in px. */
	private static final int LABEL_GAP = 4;
	/** A label kept in view this far from its edge, with its arrow this far beyond the text, in px. */
	private static final int EDGE_GAP = 4;
	private static final int ARROW_GAP = 4;
	private static final int ARROW_SIZE = 7;

	/**
	 * Of the highlight colour's alpha, one copy at full strength: faint alone, dense where several overlap (four make
	 * about two thirds of the colour's alpha).
	 */
	private static final double COPY_ALPHA = 0.25;
	private static final int MAX_STACKS = 16;

	private final PreHoverPlugin plugin;
	/** Stacks drawn lately, by the copies they show: each is only drawn once per recompute. */
	private final Map<List<LandingArea.Copy>, Stack> stacks = new IdentityHashMap<>();
	private final PreHoverConfig config;
	private final Client client;

	@Inject
	PreHoverOverlay(PreHoverPlugin plugin, PreHoverConfig config, Client client)
	{
		this.plugin = plugin;
		this.config = config;
		this.client = client;
		setPosition(OverlayPosition.DYNAMIC);
		// Must draw over the loading/fade screen, not under it.
		setLayer(OverlayLayer.ALWAYS_ON_TOP);
		setPriority(PRIORITY_HIGH);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		List<Prediction> predictions = plugin.predict();
		if (predictions.isEmpty())
		{
			return null;
		}
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		Point mouse = client.getMouseCanvasPosition();
		for (Prediction p : predictions)
		{
			draw(graphics, p, aimed(p, mouse));
		}
		CountdownStyle style = config.countdown();
		Countdown countdown = style == CountdownStyle.OFF ? null : plugin.countdown();
		Prediction counted = countdown == null ? null : counted(predictions, mouse);
		if (counted != null && style.isOutline())
		{
			closeIn(graphics, shown(counted), countdown.getLeft());
		}
		// Labels last, so no highlight covers one.
		for (Prediction p : predictions)
		{
			label(graphics, p, p == counted && counts(style, countdown) ? countdown.getTicks() : 0);
		}
		return null;
	}

	/** Whether the number shows: not while the outline does. */
	static boolean counts(CountdownStyle style, Countdown countdown)
	{
		return style.isNumber() && (!style.isOutline() || countdown.getTicks() > COUNTDOWN_TICKS);
	}

	/**
	 * The one highlight the countdown goes with, as clicks start to work on all of them at once: the one under the
	 * cursor, else the nearest to it. Null when they work already.
	 */
	static Prediction counted(List<Prediction> predictions, Point mouse)
	{
		Prediction nearest = null;
		double least = Double.MAX_VALUE;
		for (Prediction p : predictions)
		{
			if (p.isClickable())
			{
				return null;
			}
			double distance = mouse == null ? 0 : distance(shown(p), mouse);
			if (nearest == null || distance < least)
			{
				nearest = p;
				least = distance;
			}
		}
		return nearest;
	}

	/** From {@code mouse} to the edge of {@code shape}, in px; negative on the shape itself. */
	private static double distance(Shape shape, Point mouse)
	{
		if (shape.contains(mouse.getX(), mouse.getY()))
		{
			return -1;
		}
		double least = Double.MAX_VALUE;
		double[] to = new double[6];
		double startX = 0;
		double startY = 0;
		double x = 0;
		double y = 0;
		for (PathIterator edges = shape.getPathIterator(null, 1); !edges.isDone(); edges.next())
		{
			int kind = edges.currentSegment(to);
			if (kind == PathIterator.SEG_MOVETO)
			{
				startX = to[0];
				startY = to[1];
			}
			else
			{
				double toX = kind == PathIterator.SEG_CLOSE ? startX : to[0];
				double toY = kind == PathIterator.SEG_CLOSE ? startY : to[1];
				least = Math.min(least, Line2D.ptSegDist(x, y, toX, toY, mouse.getX(), mouse.getY()));
				to[0] = toX;
				to[1] = toY;
			}
			x = to[0];
			y = to[1];
		}
		return least;
	}

	/** The countdown's outline round {@code shape}, {@code left} ticks before clicks should work; none too early. */
	static void closeIn(Graphics2D graphics, Shape shape, double left)
	{
		double shown = Math.min(1, (COUNTDOWN_FADE_FROM - left) / (COUNTDOWN_FADE_FROM - COUNTDOWN_TICKS));
		if (shown <= 0)
		{
			return;
		}
		graphics.setColor(ColorUtil.colorWithAlpha(Color.WHITE, (int) Math.round(255 * shown)));
		graphics.setStroke(AIMED_OUTLINE);
		graphics.draw(grown(shape, COUNTDOWN_GAP + COUNTDOWN_TICK_GAP * left));
	}

	/** The outline {@code gap} px outside {@code shape} all round, also between its parts and in its hollows. */
	static Shape grown(Shape shape, double gap)
	{
		// Its round corners as straight pieces: joining curves takes up to 100 ms on a large object, this a few at most.
		Path2D band = new Path2D.Double();
		band.append(outline((float) (2 * gap), null).createStrokedShape(shape).getPathIterator(null, CORNER_FLATNESS), false);
		Area out = new Area(shape);
		out.add(new Area(band));
		return out;
	}

	/**
	 * Before arrival with landings spread out: the object as seen from every landing, stacked and translucent, and solid
	 * on top the spot the mouse has the least far to go from on average. Otherwise, and after arrival,
	 * the object itself.
	 */
	private void draw(Graphics2D graphics, Prediction prediction, boolean aimed)
	{
		Style style = prediction.getTarget().getStyle();
		Color color = or(style.getHighlightColor(), config.highlightColor());
		if (prediction.getCopies() != null)
		{
			stack(graphics, prediction.getCopies(), color);
		}
		highlight(graphics, shown(prediction), color, aimed, prediction.isClickable(), prediction.isFleeting());
	}

	/**
	 * Denser, with a bolder edge, while the cursor is already on it before arrival ({@code aimed}). With a glow round
	 * it once a click on it would work ({@code ready}), aimed or not. A dashed edge when it's only right for a moment
	 * ({@code fleeting}).
	 */
	static void highlight(Graphics2D graphics, Shape shape, Color color, boolean aimed, boolean ready,
		boolean fleeting)
	{
		if (ready)
		{
			graphics.setColor(READY_GLOW_COLOR);
			graphics.setStroke(READY_GLOW);
			graphics.draw(shape);
		}
		graphics.setColor(ColorUtil.colorWithAlpha(color, color.getAlpha() * (aimed ? 2 : 1) / 3));
		graphics.fill(shape);
		graphics.setColor(aimed ? ColorUtil.colorWithAlpha(color, 255) : color);
		graphics.setStroke(fleeting ? aimed ? AIMED_FLEETING_OUTLINE : FLEETING_OUTLINE
			: aimed ? AIMED_OUTLINE : OUTLINE);
		graphics.draw(shape);
	}

	/** Round joins: a mitred sharp corner of a narrow clickbox pokes a spike out past it. */
	private static BasicStroke outline(float width, float[] dashes)
	{
		return new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, dashes, 0f);
	}

	/** The cursor is on the predicted spot and the player hasn't arrived yet. */
	static boolean aimed(Prediction prediction, Point mouse)
	{
		return !prediction.isLive() && mouse != null && shown(prediction).contains(mouse.getX(), mouse.getY());
	}

	private Rectangle viewport()
	{
		return new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(), client.getViewportWidth(),
			client.getViewportHeight());
	}

	private static Shape shown(Prediction prediction)
	{
		return prediction.getOutline() != null ? prediction.getOutline() : prediction.getClickbox();
	}

	/** The object's name, and the ticks left after it unless 0. With names off the number stands alone. */
	private void label(Graphics2D graphics, Prediction prediction, int ticks)
	{
		Style style = prediction.getTarget().getStyle();
		String name = labelText(or(style.getShowLabel(), config.showLabels()) ? prediction.getTarget().label() : null,
			ticks);
		if (name.isEmpty())
		{
			return;
		}
		FontMetrics metrics = graphics.getFontMetrics();
		Placement at = place(metrics, name, shown(prediction).getBounds(),
			or(style.getLabelPosition(), config.labelPosition()), viewport());
		Color color = or(style.getLabelColor(), config.labelColor());
		OverlayUtil.renderTextLocation(graphics, at.text, name, color);
		if (!Double.isNaN(at.arrow))
		{
			arrow(graphics, metrics, name, at, color);
		}
	}

	static String labelText(String name, int ticks)
	{
		String shown = name == null ? "" : name;
		return ticks <= 0 ? shown : shown.isEmpty() ? String.valueOf(ticks) : shown + " " + ticks;
	}

	/** Where a label goes, and the direction of its arrow in radians (screen y down), NaN for none. */
	@AllArgsConstructor
	static final class Placement
	{
		final Point text;
		final double arrow;
	}

	/**
	 * The label's place beside {@code b}; when that would leave {@code view}, moved in, with an arrow from the label
	 * towards the middle of {@code b}, so an object off the edge can still be found.
	 */
	static Placement place(FontMetrics metrics, String text, Rectangle b, LabelPosition position, Rectangle view)
	{
		Point at = labelAt(metrics, text, b, position);
		int width = metrics.stringWidth(text);
		int ascent = metrics.getAscent();
		Rectangle natural = new Rectangle(at.getX(), at.getY() - ascent, width, ascent);
		Rectangle inner = new Rectangle(view.x + EDGE_GAP, view.y + EDGE_GAP, view.width - 2 * EDGE_GAP,
			view.height - 2 * EDGE_GAP);
		// Where it can stay, it needs no arrow: the label is on or beside what it names.
		if (view.isEmpty() || inner.contains(natural))
		{
			return new Placement(at, Double.NaN);
		}
		// Room for the arrow too, whichever way it points.
		int gap = EDGE_GAP + ARROW_GAP + ARROW_SIZE;
		int x = Math.max(view.x + gap, Math.min(at.getX(), view.x + view.width - gap - width));
		int y = Math.max(view.y + gap + ascent, Math.min(at.getY(), view.y + view.height - gap));
		double arrow = Math.atan2(b.getCenterY() - (y - ascent / 2.0), b.getCenterX() - (x + width / 2.0));
		return new Placement(new Point(x, y), arrow);
	}

	/** A small filled triangle beside the label, pointing along {@code at.arrow}. */
	private static void arrow(Graphics2D graphics, FontMetrics metrics, String text, Placement at, Color color)
	{
		double cx = at.text.getX() + metrics.stringWidth(text) / 2.0;
		double cy = at.text.getY() - metrics.getAscent() / 2.0;
		double dx = Math.cos(at.arrow);
		double dy = Math.sin(at.arrow);
		// From the middle of the text to just past its box, along the arrow.
		double reach = Math.min(Math.abs(dx) < 1e-9 ? Double.MAX_VALUE : metrics.stringWidth(text) / 2.0 / Math.abs(dx),
			Math.abs(dy) < 1e-9 ? Double.MAX_VALUE : metrics.getAscent() / 2.0 / Math.abs(dy)) + ARROW_GAP;
		double tipX = cx + dx * (reach + ARROW_SIZE);
		double tipY = cy + dy * (reach + ARROW_SIZE);
		double baseX = cx + dx * reach;
		double baseY = cy + dy * reach;
		Polygon triangle = new Polygon();
		triangle.addPoint((int) Math.round(tipX), (int) Math.round(tipY));
		triangle.addPoint((int) Math.round(baseX - dy * ARROW_SIZE / 2.0), (int) Math.round(baseY + dx * ARROW_SIZE / 2.0));
		triangle.addPoint((int) Math.round(baseX + dy * ARROW_SIZE / 2.0), (int) Math.round(baseY - dx * ARROW_SIZE / 2.0));
		graphics.setColor(Color.BLACK);
		graphics.setStroke(OUTLINE);
		graphics.draw(triangle);
		graphics.setColor(color);
		graphics.fill(triangle);
	}

	/**
	 * The copies stacked: each filled see-through and smoothed, so where many overlap it's dense and a lone one at the
	 * area's edge is faint. Drawn once into an image per recompute, then only copied each frame.
	 */
	private void stack(Graphics2D graphics, List<LandingArea.Copy> copies, Color base)
	{
		Stack stack = stacks.get(copies);
		if (stack == null || !base.equals(stack.color))
		{
			if (stacks.size() >= MAX_STACKS)
			{
				stacks.clear();
			}
			stack = stack(copies, base, viewport());
			stacks.put(copies, stack);
		}
		if (stack.image != null)
		{
			graphics.drawImage(stack.image, stack.x, stack.y, null);
		}
	}

	@AllArgsConstructor
	private static final class Stack
	{
		final BufferedImage image;
		final int x;
		final int y;
		final Color color;
	}

	/** Only the part in {@code view} is drawn: copies far off screen would make a huge image. */
	private static Stack stack(List<LandingArea.Copy> copies, Color base, Rectangle view)
	{
		Rectangle bounds = null;
		for (LandingArea.Copy c : copies)
		{
			Rectangle b = c.getShape().getBounds();
			bounds = bounds == null ? b : bounds.union(b);
		}
		Rectangle area = bounds == null ? new Rectangle() : bounds.intersection(view);
		if (area.isEmpty())
		{
			return new Stack(null, 0, 0, base);
		}
		BufferedImage image = new BufferedImage(area.width + 2, area.height + 2, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.translate(1 - area.x, 1 - area.y);
		for (LandingArea.Copy c : copies)
		{
			int alpha = (int) Math.round(base.getAlpha() * COPY_ALPHA * c.getStrength());
			if (alpha > 0)
			{
				g.setColor(ColorUtil.colorWithAlpha(base, Math.min(255, alpha)));
				g.fill(c.getShape());
			}
		}
		g.dispose();
		return new Stack(image, area.x - 1, area.y - 1, base);
	}

	/** A target's own setting, or the global one when it has none. */
	private static <T> T or(T own, T global)
	{
		return own == null ? global : own;
	}

	private static Color or(Integer argb, Color global)
	{
		return argb == null ? global : new Color(argb, true);
	}

	/** The text's baseline start, just outside the highlight's bounds on {@code position}'s side. */
	static Point labelAt(FontMetrics metrics, String text, Rectangle b, LabelPosition position)
	{
		int width = metrics.stringWidth(text);
		int centreX = (int) b.getCenterX() - width / 2;
		// Baseline that centres the text's capitals on the highlight's middle.
		int middleY = (int) b.getCenterY() + metrics.getAscent() / 2;
		switch (position)
		{
			case BOTTOM:
				return new Point(centreX, b.y + b.height + LABEL_GAP + metrics.getAscent());
			case LEFT:
				return new Point(b.x - LABEL_GAP - width, middleY);
			case RIGHT:
				return new Point(b.x + b.width + LABEL_GAP, middleY);
			case TOP:
				return new Point(centreX, b.y - LABEL_GAP);
			case CENTER:
			default:
				return new Point(centreX, middleY);
		}
	}
}
