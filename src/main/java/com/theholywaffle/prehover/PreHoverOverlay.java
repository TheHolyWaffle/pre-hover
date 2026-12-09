package com.theholywaffle.prehover;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Point2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

class PreHoverOverlay extends Overlay
{
	private static final BasicStroke OUTLINE = new BasicStroke(2f);
	private static final BasicStroke CROSSHAIR = new BasicStroke(1f);
	private static final int CROSSHAIR_SIZE = 4;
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
		Prediction prediction = plugin.predict();
		if (prediction == null)
		{
			return null;
		}
		Color color = color(prediction.getCoverage());
		Shape shape = prediction.getClickbox();
		graphics.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha() / 3));
		graphics.fill(shape);
		graphics.setColor(color);
		graphics.setStroke(OUTLINE);
		graphics.draw(shape);
		Point2D aim = prediction.getAim();
		if (aim != null)
		{
			int x = (int) Math.round(aim.getX());
			int y = (int) Math.round(aim.getY());
			graphics.setStroke(CROSSHAIR);
			graphics.drawLine(x - CROSSHAIR_SIZE, y, x + CROSSHAIR_SIZE, y);
			graphics.drawLine(x, y - CROSSHAIR_SIZE, x, y + CROSSHAIR_SIZE);
		}
		return null;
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
		return new Color(warn.getRed(), warn.getGreen(), warn.getBlue(), base.getAlpha());
	}
}
