package com.theholywaffle.prehover.projection;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Test models the size of real targets. */
final class Meshes
{
	private Meshes()
	{
	}

	/**
	 * A lumpy column about two tiles wide and 220 tall, as a latitude/longitude mesh of small adjacent faces:
	 * 1,406 vertices and 2,738 faces, about the Altar of the Occult (1,412 and 2,214).
	 */
	static ModelGeometry altar()
	{
		int rings = 38;
		int seg = 37;
		int n = rings * seg;
		float[] vx = new float[n];
		float[] vy = new float[n];
		float[] vz = new float[n];
		Random random = new Random(3);
		for (int i = 0; i < rings; i++)
		{
			for (int j = 0; j < seg; j++)
			{
				double a = 2 * Math.PI * j / seg;
				double h = (double) i / (rings - 1);
				double r = (0.7 + 0.3 * Math.sin(h * 9)) * (1 + 0.05 * random.nextGaussian());
				int v = i * seg + j;
				vx[v] = (float) (120 * r * Math.cos(a));
				vz[v] = (float) (110 * r * Math.sin(a));
				vy[v] = (float) (-220 * h);
			}
		}
		List<int[]> faces = new ArrayList<>();
		for (int i = 0; i + 1 < rings; i++)
		{
			for (int j = 0; j < seg; j++)
			{
				int a = i * seg + j;
				int b = i * seg + (j + 1) % seg;
				faces.add(new int[]{a, b, a + seg});
				faces.add(new int[]{b, b + seg, a + seg});
			}
		}
		int f = faces.size();
		int[] f1 = new int[f];
		int[] f2 = new int[f];
		int[] f3 = new int[f];
		for (int i = 0; i < f; i++)
		{
			f1[i] = faces.get(i)[0];
			f2[i] = faces.get(i)[1];
			f3[i] = faces.get(i)[2];
		}
		return new ModelGeometry(n, vx, vy, vz, f, f1, f2, f3, new int[f], false);
	}

	static PlacedModel placedAltar(int x, int y, int z)
	{
		return new PlacedModel(altar(), 0, new int[]{0, -110, 0}, new int[]{120, 110, 110}, x, y, z);
	}
}
