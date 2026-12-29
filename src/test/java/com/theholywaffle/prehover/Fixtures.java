package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.ScriptEvent;
import net.runelite.api.WorldView;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import org.mockito.invocation.InvocationOnMock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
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

	/** The fixtures whose names start with {@code prefix}, sorted. */
	public static List<String> names(String prefix) throws IOException
	{
		try
		{
			Path dir = Paths.get(Fixtures.class.getResource("/fixtures").toURI());
			try (Stream<Path> files = Files.list(dir))
			{
				return files.map(f -> f.getFileName().toString()).filter(n -> n.startsWith(prefix)).sorted()
					.collect(Collectors.toList());
			}
		}
		catch (URISyntaxException e)
		{
			throw new IOException(e);
		}
	}

	/** A mocked config manager with a profile on. */
	public static ConfigManager configManager()
	{
		ConfigProfile profile = mock(ConfigProfile.class);
		ConfigManager configManager = mock(ConfigManager.class);
		when(configManager.getProfile()).thenReturn(profile);
		return configManager;
	}

	/** Routes that save and store in place, with nobody told of changes or arrivals. */
	public static Routes routes(Client client, PreHoverConfig config, ConfigManager configManager, Gson gson)
	{
		return new Routes(client, config, configManager, gson, null, copy -> { }, a -> { }, Runnable::run,
			Runnable::run);
	}

	/** A client thread that runs what it's given in place. */
	public static ClientThread clientThread()
	{
		ClientThread clientThread = mock(ClientThread.class);
		doAnswer(Fixtures::run).when(clientThread).invoke(any(Runnable.class));
		doAnswer(Fixtures::run).when(clientThread).invokeLater(any(Runnable.class));
		return clientThread;
	}

	/** RuneLite's executor, running what it's given in place. */
	public static ScheduledExecutorService executor()
	{
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		doAnswer(Fixtures::run).when(executor).execute(any(Runnable.class));
		return executor;
	}

	private static Object run(InvocationOnMock call)
	{
		call.getArgument(0, Runnable.class).run();
		return null;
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
