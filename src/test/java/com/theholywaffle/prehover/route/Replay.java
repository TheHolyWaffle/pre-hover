package com.theholywaffle.prehover.route;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.MenuAction;

/** Feeds a recorded transition fixture through a {@link TransitionTracker}, as the plugin would. */
final class Replay implements TransitionTracker.Listener
{
	final List<Arrival> arrived = new ArrayList<>();
	final List<Arrival> landed = new ArrayList<>();
	final TransitionTracker tracker = new TransitionTracker(this);
	/** {@link TransitionTracker#isSettlingAfterLoad()} as each arrival and landing was reported. */
	final List<Boolean> settlingOnArrival = new ArrayList<>();
	final List<Boolean> settlingOnLanding = new ArrayList<>();

	@Override
	public void arrived(Arrival arrival)
	{
		arrived.add(arrival);
		settlingOnArrival.add(tracker.isSettlingAfterLoad());
	}

	@Override
	public void landed(Arrival arrival)
	{
		landed.add(arrival);
		settlingOnLanding.add(tracker.isSettlingAfterLoad());
	}

	static Replay of(String fixture) throws Exception
	{
		Replay r = new Replay();
		JsonObject root = Fixtures.json(fixture);
		int tick = 0;
		boolean spotAnim = false;
		Tile world = null;
		for (JsonElement el : root.getAsJsonArray("events"))
		{
			JsonObject e = el.getAsJsonObject();
			switch (e.get("type").getAsString())
			{
				case "tick":
					tick = e.get("tick").getAsInt();
					world = tile(e.getAsJsonArray("world"));
					r.tracker.tick(tick, world, tile(e.getAsJsonArray("key")));
					break;
				case "click":
					r.click(e, e.has("tick") ? e.get("tick").getAsInt() : tick, world);
					break;
				case "anim":
					// Animations come before the next GameTick, so they belong to the tick after the last one seen.
					if (e.get("id").getAsInt() == -1)
					{
						r.tracker.animationEnded(tick + 1);
					}
					else
					{
						r.tracker.animationStarted(tick + 1, spotAnim);
					}
					break;
				case "spotAnim":
					spotAnim = e.getAsJsonArray("ids").size() > 0;
					r.tracker.spotAnimChanged(spotAnim);
					break;
				case "loading":
					r.tracker.loading();
					break;
				default:
					throw new IllegalArgumentException(e.toString());
			}
		}
		return r;
	}

	private void click(JsonObject e, int tick, Tile world)
	{
		MenuAction action = MenuAction.valueOf(e.get("action").getAsString());
		int param0 = e.get("param0").getAsInt();
		int param1 = e.get("param1").getAsInt();
		switch (ClickKeys.effect(action, param1))
		{
			case RESET:
				tracker.click(null, tick);
				break;
			case KEY:
				// Fixtures have scene coordinates only; they identify the object within one fixture.
				Tile location = new Tile(param0, param1, world == null ? 0 : world.getPlane());
				tracker.click(ClickKeys.key(action, e.get("id").getAsInt(), e.get("itemId").getAsInt(),
					e.get("option").getAsString(), e.get("target").getAsString(), param0, param1, location,
					e.has("npcId") ? e.get("npcId").getAsInt() : -1), tick);
				break;
			default:
				break;
		}
	}

	private static Tile tile(JsonArray a)
	{
		return new Tile(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
	}
}
