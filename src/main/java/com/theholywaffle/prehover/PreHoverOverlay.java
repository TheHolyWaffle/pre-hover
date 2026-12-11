package com.theholywaffle.prehover;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Point2D;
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
	private static final BasicStroke CROSSHAIR = new BasicStroke(1f);
	private static final int CROSSHAIR_SIZE = 4;
	/** Gap between a highlight's top and its label's baseline, in px. */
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
		if (predictions.size() > 1)
		{
			for (Prediction p : predictions)
			{
				label(graphics, p);
			}
		}
		return null;
	}

	private void draw(Graphics2D graphics, Prediction prediction)
	{
		Color color = color(prediction.getCoverage());
		Shape shape = prediction.getClickbox();
		graphics.setColor(ColorUtil.colorWithAlpha(color, color.getAlpha() / 3));
		graphics.fill(shape);
		graphics.setColor(color);
		graphics.setStroke(OUTLINE);
		graphics.draw(shape);
		Point2D aim = prediction.getAim();
		if (aim != null && config.showCrosshair())
		{
			int x = (int) Math.round(aim.getX());
			int y = (int) Math.round(aim.getY());
			graphics.setStroke(CROSSHAIR);
			graphics.drawLine(x - CROSSHAIR_SIZE, y, x + CROSSHAIR_SIZE, y);
			graphics.drawLine(x, y - CROSSHAIR_SIZE, x, y + CROSSHAIR_SIZE);
		}
	}

	/** The target's name centred above its highlight. */
	private void label(Graphics2D graphics, Prediction prediction)
	{
		String name = prediction.getName();
		if (name == null || name.isEmpty())
		{
			return;
		}
		Rectangle b = prediction.getClickbox().getBounds();
		FontMetrics metrics = graphics.getFontMetrics();
		Point at = new Point((int) b.getCenterX() - metrics.stringWidth(name) / 2, b.y - LABEL_GAP);
		OverlayUtil.renderTextLocation(graphics, at, name, config.labelColor());
	}

	/** The configured colour when every landing is covered; amber, then red, as fewer are. */
	private Color color(double coverage)
	{
		Color base = config.highlightColor();
		if (coverage >= FULL_COVERAGE)
		{
			return base;
		}
		Color warn = coverage >= PARTIAL_COVERAGE ? Color.ORANGE : Color.RED;
		return ColorUtil.colorWithAlpha(warn, base.getAlpha());
	}
}
