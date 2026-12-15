package com.theholywaffle.prehover.projection;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Perspective;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

/** The camera model against a recorded Seers' rooftop lap at the lowest pitch, camera untouched. */
public class CameraReplayTest
{
	private static final String FIXTURE = "camera-seers-lowest-pitch.json";

	/** Every tick and client cycle, with the ground fields carried forward. */
	private static List<JsonObject> events;
	/** Absolute tile corner heights seen on ticks, by plane and scene tile. */
	private static Map<List<Integer>, Integer> corners;

	@BeforeClass
	public static void load() throws Exception
	{
		events = new ArrayList<>();
		corners = new HashMap<>();
		JsonObject ground = null;
		int plane = 0;
		for (JsonElement el : Fixtures.json(FIXTURE).getAsJsonArray("events"))
		{
			JsonObject e = el.getAsJsonObject();
			if (e.has("world"))
			{
				plane = e.getAsJsonArray("world").get(2).getAsInt();
			}
			if (e.has("corners") && e.get("type").getAsString().equals("tick"))
			{
				JsonArray tile = e.getAsJsonArray("tile");
				JsonArray rows = e.getAsJsonArray("corners");
				for (int dy = 0; dy < rows.size(); dy++)
				{
					JsonArray row = rows.get(dy).getAsJsonArray();
					for (int dx = 0; dx < row.size(); dx++)
					{
						if (!row.get(dx).isJsonNull())
						{
							corners.put(List.of(plane, tile.get(0).getAsInt() + dx - 6, tile.get(1).getAsInt() + dy - 6),
								e.get("ground").getAsInt() - row.get(dx).getAsInt());
						}
					}
				}
			}
			if (e.has("corners"))
			{
				ground = e;
			}
			else
			{
				for (String k : new String[]{"tile", "ground", "corners"})
				{
					e.add(k, ground.get(k));
				}
			}
			e.addProperty("plane", plane);
			events.add(e);
		}
	}

	@Test
	public void theGameHoldsALowCameraAboveTheFloorOfTheGroundNearbyCycleByCycle()
	{
		List<Double> errors = new ArrayList<>();
		JsonObject last = null;
		for (JsonObject e : events)
		{
			if (!e.get("type").getAsString().equals("cycle"))
			{
				continue;
			}
			if (last != null && e.get("ms").getAsInt() - last.get("ms").getAsInt() <= 40)
			{
				double floor = FocalPointModel.pitchFloor(focal(e)[0], focal(e)[1], ground(e));
				double next = FocalPointModel.pitchStep(radians(last.get("pitch").getAsInt()), floor);
				double predicted = Math.max(radians(e.get("pitchTarget").getAsInt()), next);
				errors.add(Math.abs(predicted / Perspective.UNIT14 - e.get("pitch").getAsInt()));
			}
			last = e;
		}
		assertTrue("cycles " + errors.size(), errors.size() > 1000);
		// The game counts in whole units: within 2 of a unit of rounding.
		assertTrue("mean " + mean(errors), mean(errors) < 0.5);
		assertTrue("98th percentile " + percentile(errors, 0.98), percentile(errors, 0.98) <= 2);
	}

	@Test
	public void theFocalPointTrailsWhereThePlayerIsDrawn()
	{
		List<Double> errors = new ArrayList<>();
		JsonObject last = null;
		for (JsonObject e : events)
		{
			if (!e.get("type").getAsString().equals("tick"))
			{
				continue;
			}
			if (last != null && e.get("tick").getAsInt() == last.get("tick").getAsInt() + 1
				&& e.get("plane").getAsInt() == last.get("plane").getAsInt())
			{
				double[] from = focal(last);
				double[] a = player(last);
				double[] b = player(e);
				double[] f = FocalPointModel.followedFocus(from[0], from[1],
					new FocalPointModel.Approach(a[0], a[1], b[0], b[1], 600), 600);
				double[] actual = focal(e);
				errors.add(Math.max(Math.abs(f[0] - actual[0]), Math.abs(f[1] - actual[1])));
			}
			last = e;
		}
		assertTrue("ticks " + errors.size(), errors.size() > 90);
		// Taking the player's drawn position as moving evenly through each tick: 2.7 and 16 off a run here.
		assertTrue("median " + percentile(errors, 0.5), percentile(errors, 0.5) <= 4);
		assertTrue("90th percentile " + percentile(errors, 0.9), percentile(errors, 0.9) <= 20);
	}

	@Test
	public void theCameraKeepsItsHeightAboveTheGroundUnderThePlayerNotUnderTheFocalPoint()
	{
		List<Double> underPlayer = new ArrayList<>();
		List<Double> underFocal = new ArrayList<>();
		for (JsonObject e : events)
		{
			if (!e.get("type").getAsString().equals("tick"))
			{
				continue;
			}
			double[] p = player(e);
			Double ground = groundAt(e.get("plane").getAsInt(), p[0], p[1]);
			if (ground != null)
			{
				double height = e.getAsJsonArray("focal").get(2).getAsDouble();
				underPlayer.add(height - ground);
				underFocal.add(height - e.get("ground").getAsDouble());
			}
		}
		assertTrue("ticks " + underPlayer.size(), underPlayer.size() > 90);
		// 7 and 22 here; the most off are mid-climb and mid-jump.
		assertTrue("spread under the player " + spread(underPlayer), spread(underPlayer) < 10);
		assertTrue("spread under the focal point " + spread(underFocal), spread(underFocal) > 2 * spread(underPlayer));
	}

	@Test
	public void aPitchHeldUpAfterTheGapJumpFallsBackAsModelled()
	{
		// The gap jump onto the plane-3 roof: free on the tick its animation ends, the pitch still held up from the
		// roof edge the focal point passed.
		JsonObject free = null;
		for (JsonObject e : events)
		{
			if (e.get("type").getAsString().equals("tick") && e.get("tick").getAsInt() > 840 && e.get("anim").getAsInt() == -1)
			{
				free = e;
				break;
			}
		}
		assertTrue(free != null && free.get("pitch").getAsInt() > free.get("pitchTarget").getAsInt() + 200);
		int freeTick = free.get("tick").getAsInt();
		double[] start = focal(free);
		double[] landing = player(free);
		FocalPointModel.Ground ground = groundOn(free.get("plane").getAsInt());
		float held = (float) radians(free.get("pitch").getAsInt());
		for (JsonObject e : events)
		{
			int ticks = e.get("type").getAsString().equals("tick") ? e.get("tick").getAsInt() - freeTick : 0;
			if (ticks < 1 || ticks > 5)
			{
				continue;
			}
			double predicted = Math.max(radians(e.get("pitchTarget").getAsInt()),
				FocalPointModel.heldPitch(held, start, landing[0], landing[1], ground, ticks * 600.0));
			double error = Math.abs(predicted / Perspective.UNIT14 - e.get("pitch").getAsInt());
			assertTrue(ticks + " ticks after: off by " + error, error <= 8);
		}
	}

	private static double radians(int pitch)
	{
		return pitch * Perspective.UNIT14;
	}

	private static double[] focal(JsonObject e)
	{
		JsonArray f = e.getAsJsonArray("focal");
		return new double[]{f.get(0).getAsDouble(), f.get(1).getAsDouble()};
	}

	private static double[] player(JsonObject e)
	{
		JsonArray p = e.getAsJsonArray("player");
		return new double[]{p.get(0).getAsDouble(), p.get(1).getAsDouble()};
	}

	/** The ground as {@code e} recorded it: corners around its focal tile, and under the focal point between them. */
	private static FocalPointModel.Ground ground(JsonObject e)
	{
		JsonArray tile = e.getAsJsonArray("tile");
		JsonArray rows = e.getAsJsonArray("corners");
		double under = e.get("ground").getAsDouble();
		return (x, y) ->
		{
			if (x % Perspective.LOCAL_TILE_SIZE != 0 || y % Perspective.LOCAL_TILE_SIZE != 0)
			{
				return under;
			}
			int dx = (int) x / Perspective.LOCAL_TILE_SIZE - tile.get(0).getAsInt() + 6;
			int dy = (int) y / Perspective.LOCAL_TILE_SIZE - tile.get(1).getAsInt() + 6;
			JsonElement rise = dy >= 0 && dy < rows.size() && dx >= 0 && dx < rows.get(dy).getAsJsonArray().size()
				? rows.get(dy).getAsJsonArray().get(dx) : null;
			return rise == null || rise.isJsonNull() ? under : under - rise.getAsInt();
		};
	}

	/** The ground on {@code plane} from every corner seen, as the game interpolates it. */
	private static FocalPointModel.Ground groundOn(int plane)
	{
		return (x, y) ->
		{
			Double h = groundAt(plane, x, y);
			return h == null ? 0 : h;
		};
	}

	private static Double groundAt(int plane, double x, double y)
	{
		int tx = (int) x / Perspective.LOCAL_TILE_SIZE;
		int ty = (int) y / Perspective.LOCAL_TILE_SIZE;
		Integer sw = corners.get(List.of(plane, tx, ty));
		Integer se = corners.get(List.of(plane, tx + 1, ty));
		Integer nw = corners.get(List.of(plane, tx, ty + 1));
		Integer ne = corners.get(List.of(plane, tx + 1, ty + 1));
		if (sw == null || se == null || nw == null || ne == null)
		{
			return null;
		}
		double fx = (x % Perspective.LOCAL_TILE_SIZE) / Perspective.LOCAL_TILE_SIZE;
		double fy = (y % Perspective.LOCAL_TILE_SIZE) / Perspective.LOCAL_TILE_SIZE;
		double south = sw * (1 - fx) + se * fx;
		double north = nw * (1 - fx) + ne * fx;
		return south * (1 - fy) + north * fy;
	}

	private static double mean(List<Double> values)
	{
		return values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
	}

	private static double spread(List<Double> values)
	{
		double mean = mean(values);
		return Math.sqrt(values.stream().mapToDouble(v -> (v - mean) * (v - mean)).average().orElse(Double.NaN));
	}

	private static double percentile(List<Double> values, double share)
	{
		List<Double> sorted = new ArrayList<>(values);
		Collections.sort(sorted);
		return sorted.get((int) Math.min(sorted.size() - 1, share * sorted.size()));
	}
}
