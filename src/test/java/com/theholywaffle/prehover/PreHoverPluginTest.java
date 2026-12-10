package com.theholywaffle.prehover;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class PreHoverPluginTest
{
	// loadBuiltin takes generic varargs.
	@SuppressWarnings("unchecked")
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(PreHoverPlugin.class);
		RuneLite.main(args);
	}
}
