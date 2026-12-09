package com.theholywaffle.prehover;

import java.util.List;
import lombok.Value;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;

/** Stand-in for learned destinations: transitions inside one loaded scene, with the object to show on arrival. */
final class HardcodedRoutes
{
	@Value
	static class Route
	{
		int triggerId;
		WorldPoint triggerTile;
		WorldPoint landing;
		int targetId;
		WorldPoint targetTile;
	}

	static List<Route> routes()
	{
		WorldPoint bottom = new WorldPoint(1233, 3755, 0);
		WorldPoint top = new WorldPoint(1233, 3755, 1);
		return List.of(
			new Route(ObjectID.KEBOS_FARMING_GUILD_REDWOOD_LADDER_BOTTOM, bottom, new WorldPoint(1232, 3755, 1),
				ObjectID.KEBOS_FARMING_GUILD_REDWOOD_LADDER_TOP, top),
			new Route(ObjectID.KEBOS_FARMING_GUILD_REDWOOD_LADDER_TOP, top, new WorldPoint(1233, 3755, 0),
				ObjectID.KEBOS_FARMING_GUILD_REDWOOD_LADDER_BOTTOM, bottom));
	}

	private HardcodedRoutes()
	{
	}
}
