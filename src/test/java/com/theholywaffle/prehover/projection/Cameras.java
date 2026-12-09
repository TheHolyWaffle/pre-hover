package com.theholywaffle.prehover.projection;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.util.ArrayList;
import java.util.List;

final class Cameras
{
	static final int VIEWPORT_WIDTH = 850;
	static final int VIEWPORT_HEIGHT = 617;

	private Cameras()
	{
	}

	/** A camera that has settled on {@code focus}, as the game places it. */
	static CameraState looking(double[] focus, float pitch, float yaw, int scale, double distance)
	{
		CameraState probe = new CameraState(0, 0, 0, pitch, yaw, scale, 0, 0, VIEWPORT_WIDTH, VIEWPORT_HEIGHT);
		double[] f = probe.forward();
		return probe.translate(focus[0] - distance * f[0], focus[1] - distance * f[1], focus[2] - distance * f[2]);
	}

	/** A camera that has settled on the player at ({@code x}, {@code y}) over {@code ground}, as {@code model} says. */
	static CameraState settledOn(FocalPointModel model, double x, double y, double ground, float pitch, float yaw,
		int scale)
	{
		return looking(model.focusAt(x, y, ground, scale), pitch, yaw, scale, model.distance(pitch));
	}

	static class StillSample
	{
		final CameraState camera;
		final int playerX;
		final int playerY;

		StillSample(CameraState camera, int playerX, int playerY)
		{
			this.camera = camera;
			this.playerX = playerX;
			this.playerY = playerY;
		}
	}

	static List<StillSample> stillFixture() throws Exception
	{
		JsonObject root = Fixtures.json("camera-still.json");
		List<StillSample> samples = new ArrayList<>();
		for (JsonElement e : root.getAsJsonArray("samples"))
		{
			JsonObject c = e.getAsJsonObject().getAsJsonObject("camera");
			JsonObject p = e.getAsJsonObject().getAsJsonObject("player");
			JsonArray vp = c.getAsJsonArray("viewport");
			samples.add(new StillSample(new CameraState(c.get("x").getAsFloat(), c.get("y").getAsFloat(),
				c.get("z").getAsFloat(), c.get("pitch").getAsFloat(), c.get("yaw").getAsFloat(),
				c.get("scale").getAsInt(), vp.get(0).getAsInt(), vp.get(1).getAsInt(), vp.get(2).getAsInt(),
				vp.get(3).getAsInt()), p.get("x").getAsInt(), p.get("y").getAsInt()));
		}
		return samples;
	}
}
