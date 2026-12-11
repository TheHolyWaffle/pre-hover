package com.theholywaffle.prehover;

import com.theholywaffle.prehover.route.Style;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.util.ColorUtil;

class PreHoverOverlay extends Overlay
{
	private static final BasicStroke OUTLINE = new BasicStroke(2f);
	/** Gap between a highlight's edge and its label, in px. */
	private static final int LABEL_GAP = 4;
	private static final double FULL_COVERAGE = 0.999;
	private static final double PARTIAL_COVERAGE = 0.7;

	private final PreHoverPlugin plugin;
	private final PreHoverConfig config;

	@Inject
	PreHoverOverlay(PreHoverPlugin plugin, PreHoverConfig config)
	{
		this.plugin = plugin;
		this.config = config;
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
		for (Prediction p : predictions)
		{
			draw(graphics, p);
		}
		// Labels last, so no highlight covers one.
		for (Prediction p : predictions)
		{
			label(graphics, p);
		}
		return null;
	}

	private void draw(Graphics2D graphics, Prediction prediction)
	{
		Style style = prediction.getTarget().getStyle();
		Color color = color(or(style.getHighlightColor(), config.highlightColor()), prediction.getCoverage());
		Shape shape = prediction.getClickbox();
		graphics.setColor(ColorUtil.colorWithAlpha(color, color.getAlpha() / 3));
		graphics.fill(shape);
		graphics.setColor(color);
		graphics.setStroke(OUTLINE);
		graphics.draw(shape);
	}

	private void label(Graphics2D graphics, Prediction prediction)
	{
		Style style = prediction.getTarget().getStyle();
		String name = prediction.getTarget().getName();
		if (!or(style.getShowLabel(), config.showLabels()) || name == null || name.isEmpty())
		{
			return;
		}
		OverlayUtil.renderTextLocation(graphics, labelAt(graphics.getFontMetrics(), name,
			prediction.getClickbox().getBounds(), or(style.getLabelPosition(), config.labelPosition())), name,
			or(style.getLabelColor(), config.labelColor()));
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

	/** {@code base} when every landing is covered; amber, then red, as fewer are. */
	private static Color color(Color base, double coverage)
	{
		if (coverage >= FULL_COVERAGE)
		{
			return base;
		}
		Color warn = coverage >= PARTIAL_COVERAGE ? Color.ORANGE : Color.RED;
		return ColorUtil.colorWithAlpha(warn, base.getAlpha());
	}
}
