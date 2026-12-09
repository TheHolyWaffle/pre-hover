package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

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
}
