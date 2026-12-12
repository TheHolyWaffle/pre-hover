package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.ScriptEvent;
import net.runelite.api.WorldView;
import net.runelite.api.events.ScriptPreFired;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class Fixtures
{
	private Fixtures()
	{
	}

	/** {@code src/test/resources/fixtures/<name>}, parsed. */
	public static JsonObject json(String name) throws IOException
	{
		try (Reader in = new InputStreamReader(Fixtures.class.getResourceAsStream("/fixtures/" + name),
			StandardCharsets.UTF_8))
		{
			return new Gson().fromJson(in, JsonObject.class);
		}
	}

	/** A mocked scene-sized top-level world view of {@code client}. */
	public static WorldView worldView(Client client, int baseX, int baseY, int plane)
	{
		WorldView view = mock(WorldView.class);
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(view.getBaseX()).thenReturn(baseX);
		when(view.getBaseY()).thenReturn(baseY);
		when(view.getPlane()).thenReturn(plane);
		when(view.getSizeX()).thenReturn(Constants.SCENE_SIZE);
		when(view.getSizeY()).thenReturn(Constants.SCENE_SIZE);
		return view;
	}

	/** The game's script that resumes a menu, for row {@code row} of {@code component}. */
	public static ScriptPreFired resumeScript(int component, int row)
	{
		ScriptEvent script = mock(ScriptEvent.class);
		when(script.getArguments()).thenReturn(new Object[]{Routes.RESUME_PAUSE_BUTTON_SCRIPT, component, row});
		ScriptPreFired event = new ScriptPreFired(Routes.RESUME_PAUSE_BUTTON_SCRIPT);
		event.setScriptEvent(script);
		return event;
	}
}
