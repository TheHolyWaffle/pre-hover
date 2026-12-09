package com.theholywaffle.prehover;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

class PreHoverOverlay extends Overlay
{
	private static final BasicStroke OUTLINE = new BasicStroke(2f);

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
		Color color = config.highlightColor();
		Shape fill = prediction.getAim() != null ? prediction.getAim() : prediction.getClickbox();
		graphics.setColor(prediction.getAim() != null ? color
			: new Color(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha() / 3));
		graphics.fill(fill);
		graphics.setColor(color);
		graphics.setStroke(OUTLINE);
		graphics.draw(prediction.getClickbox());
		return null;
	}
}
