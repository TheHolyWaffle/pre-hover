package com.theholywaffle.prehover.route;

import lombok.Value;

/** A world tile without the client: JSON-friendly and usable in plain tests. Instanced tiles are template tiles. */
@Value
public class Tile
{
	int x;
	int y;
	int plane;

	public int chebyshev(Tile o)
	{
		return Math.max(Math.abs(x - o.x), Math.abs(y - o.y));
	}

	/** "x,y,plane", the form tiles take as JSON map keys. */
	public String key()
	{
		return x + "," + y + "," + plane;
	}

	public static Tile parse(String key)
	{
		String[] p = key.split(",");
		return new Tile(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
	}

	static boolean isKey(String key)
	{
		try
		{
			return key != null && parse(key) != null;
		}
		catch (NumberFormatException | IndexOutOfBoundsException e)
		{
			return false;
		}
	}

	@Override
	public String toString()
	{
		return key();
	}
}
