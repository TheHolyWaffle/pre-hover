package com.theholywaffle.prehover;

import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.ModelGeometry;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import lombok.AllArgsConstructor;
import net.runelite.api.Actor;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.TextureProvider;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;

/**
 * A small picture of an object, drawn from its models the way item sprites look: seen from above at an angle, each
 * face in its lit colour, back to front, with a dark outline. Scenery has no sprite of its own.
 */
final class ModelIcon
{
	static final int SIZE = 32;
	private static final double YAW = Math.PI / 4;
	private static final double PITCH = Math.toRadians(25);
	private static final Color OUTLINE = new Color(0, 0, 0, 200);
	/** A floor colour the client doesn't draw. */
	private static final int HIDDEN_FLOOR = 12345678;

	private ModelIcon()
	{
	}

	/** One model's faces: corners and lit colours (packed HSL; colour 3 is -1 for a flat face, -2 for none). */
	@AllArgsConstructor
	static final class Mesh
	{
		final float[] x;
		final float[] y;
		final float[] z;
		final int[] a;
		final int[] b;
		final int[] c;
		final int[] colour1;
		final int[] colour2;
		final int[] colour3;
		final byte[] transparency;
		final short[] textures;
		final int faceCount;

		static Mesh of(Model m)
		{
			return new Mesh(m.getVerticesX(), m.getVerticesY(), m.getVerticesZ(), m.getFaceIndices1(),
				m.getFaceIndices2(), m.getFaceIndices3(), m.getFaceColors1(), m.getFaceColors2(), m.getFaceColors3(),
				m.getFaceTransparencies(), m.getFaceTextures(), m.getFaceCount());
		}

		/**
		 * Turned by {@code orientation} (0-2047) as the scene turns a model, then moved; with vertices of its own.
		 * {@code dy} is height.
		 */
		Mesh moved(int orientation, float dx, float dy, float dz)
		{
			float sin = Perspective.SINE[orientation] / 65536.0f;
			float cos = Perspective.COSINE[orientation] / 65536.0f;
			float[] mx = new float[x.length];
			float[] my = new float[y.length];
			float[] mz = new float[z.length];
			for (int v = 0; v < x.length; v++)
			{
				mx[v] = x[v] * cos + z[v] * sin + dx;
				my[v] = y[v] + dy;
				mz[v] = z[v] * cos - x[v] * sin + dz;
			}
			return new Mesh(mx, my, mz, a, b, c, colour1, colour2, colour3, transparency, textures, faceCount);
		}

		Mesh copy()
		{
			return new Mesh(x.clone(), y.clone(), z.clone(), a.clone(), b.clone(), c.clone(), colour1.clone(),
				colour2.clone(), colour3.clone(), transparency == null ? null : transparency.clone(),
				textures == null ? null : textures.clone(), faceCount);
		}
	}

	/** The picture as a PNG in Base64, to keep with a target; null when there's nothing to draw. */
	static String pngOfModels(List<Model> models, TextureProvider textures)
	{
		List<Mesh> meshes = new ArrayList<>();
		for (Model m : models)
		{
			meshes.add(Mesh.of(m));
		}
		return png(meshes, textures);
	}

	/** Model data from the departure scene, which can disappear before a route is learned. */
	static List<Mesh> snapshot(List<Model> models)
	{
		List<Mesh> meshes = new ArrayList<>(models.size());
		for (Model model : models)
		{
			if (model.getFaceCount() > 0)
			{
				meshes.add(Mesh.of(model).copy());
			}
		}
		return meshes;
	}

	/**
	 * A tile as it's drawn: its floor and the scenery standing on it alone, around its centre. Empty when it has
	 * neither. {@code ground}: absolute heights, as the scene's.
	 */
	static List<Mesh> tile(Tile tile, FocalPointModel.Ground ground)
	{
		LocalPoint centre = tile.getLocalLocation();
		int cx = centre.getX();
		int cy = centre.getY();
		int cz = (int) ground.at(cx, cy);
		List<Mesh> out = new ArrayList<>();
		SceneTileModel model = tile.getSceneTileModel();
		SceneTilePaint paint = tile.getSceneTilePaint();
		if (model != null)
		{
			out.add(floor(model).moved(0, -cx, -cz, -cy));
		}
		else if (paint != null && paint.getNeColor() != HIDDEN_FLOOR)
		{
			out.add(floor(paint, ground, cx, cy, cz));
		}
		for (TileObject o : scenery(tile))
		{
			for (SceneReader.RawPlaced m : SceneReader.rawPlacedModels(o))
			{
				if (m.getModel().getFaceCount() > 0)
				{
					out.add(Mesh.of(m.getModel()).moved(m.getOrientation(), m.getX() - cx, m.getZ() - cz,
						m.getY() - cy));
				}
			}
		}
		return out;
	}

	/** What stands on the tile alone: bigger objects would dwarf it, and players and NPCs only pass by. */
	static List<TileObject> scenery(Tile tile)
	{
		List<TileObject> out = SceneReader.objectsOn(tile);
		out.removeIf(o -> o instanceof GameObject && (((GameObject) o).getRenderable() instanceof Actor
			|| !((GameObject) o).getSceneMinLocation().equals(((GameObject) o).getSceneMaxLocation())));
		return out;
	}

	/** Two triangles over the tile, as the client splits it, with each corner's colour and height. */
	private static Mesh floor(SceneTilePaint paint, FocalPointModel.Ground ground, int cx, int cy, int cz)
	{
		// SW, SE, NE, NW, as the corners.
		int[] colours = {paint.getSwColor(), paint.getSeColor(), paint.getNeColor(), paint.getNwColor()};
		boolean textured = paint.getTexture() != -1;
		for (int v = 0; textured && v < 4; v++)
		{
			// A texture is lit by the colour's lightness alone.
			colours[v] &= 0x7F;
		}
		short texture = (short) paint.getTexture();
		// Triangles NE-NW-SE and SW-SE-NW.
		return new Mesh(SceneReader.CORNER_X, SceneReader.cornerHeights(ground, cx, cy, cz), SceneReader.CORNER_Y,
			new int[]{2, 0}, new int[]{3, 1}, new int[]{1, 3}, new int[]{colours[2], colours[0]},
			new int[]{colours[3], colours[1]}, new int[]{colours[1], colours[3]}, null,
			textured ? new short[]{texture, texture} : null, 2);
	}

	/** In the scene's local units, as the scene places it. */
	private static Mesh floor(SceneTileModel model)
	{
		int faces = model.getFaceX().length;
		int[] colour3 = model.getTriangleColorC().clone();
		int[] textureIds = model.getTriangleTextureId();
		short[] textures = textureIds == null ? null : new short[faces];
		for (int f = 0; f < faces; f++)
		{
			if (model.getTriangleColorA()[f] == HIDDEN_FLOOR)
			{
				colour3[f] = ModelGeometry.HIDDEN_FACE;
			}
			if (textures != null)
			{
				textures[f] = (short) textureIds[f];
			}
		}
		return new Mesh(floats(model.getVertexX()), floats(model.getVertexY()), floats(model.getVertexZ()),
			model.getFaceX(), model.getFaceY(), model.getFaceZ(), model.getTriangleColorA(), model.getTriangleColorB(),
			colour3, null, textures, faces);
	}

	private static float[] floats(int[] values)
	{
		float[] out = new float[values.length];
		for (int i = 0; i < values.length; i++)
		{
			out[i] = values[i];
		}
		return out;
	}

	static String png(List<Mesh> meshes, TextureProvider textures)
	{
		Map<Integer, Integer> colours = new HashMap<>();
		BufferedImage image = render(meshes, id -> colours.computeIfAbsent(id, key -> textureColour(textures, key)));
		if (image == null)
		{
			return null;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out))
		{
			ImageIO.write(image, "png", stream);
		}
		catch (IOException e)
		{
			return null;
		}
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	/** Null for text that isn't a picture {@link #png} made. */
	static BufferedImage read(String png)
	{
		try (MemoryCacheImageInputStream stream = new MemoryCacheImageInputStream(
			new ByteArrayInputStream(Base64.getDecoder().decode(png))))
		{
			// ImageIO.read(ImageInputStream) owns and closes the stream when it finds a reader.
			Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
			if (!readers.hasNext())
			{
				return null;
			}
			ImageReader reader = readers.next();
			try
			{
				reader.setInput(stream);
				return reader.read(0);
			}
			finally
			{
				reader.dispose();
			}
		}
		catch (IOException | IllegalArgumentException e)
		{
			return null;
		}
	}

	/** Null when no face is drawn. */
	static BufferedImage render(List<Mesh> meshes, IntUnaryOperator textureColours)
	{
		List<double[]> faces = new ArrayList<>();
		double minX = Double.MAX_VALUE;
		double minY = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE;
		double maxY = -Double.MAX_VALUE;
		for (Mesh m : meshes)
		{
			for (int f = 0; f < m.faceCount; f++)
			{
				int alpha = m.transparency == null ? 255 : 255 - Byte.toUnsignedInt(m.transparency[f]);
				if (m.colour3[f] == ModelGeometry.HIDDEN_FACE || alpha <= 1)
				{
					continue;
				}
				double[] face = new double[8];
				double depth = 0;
				int[] corners = {m.a[f], m.b[f], m.c[f]};
				for (int k = 0; k < 3; k++)
				{
					int v = corners[k];
					// Turned and tilted; model y points down, which screen y does too.
					double rx = m.x[v] * Math.cos(YAW) - m.z[v] * Math.sin(YAW);
					double rz = m.x[v] * Math.sin(YAW) + m.z[v] * Math.cos(YAW);
					double sy = m.y[v] * Math.cos(PITCH) - rz * Math.sin(PITCH);
					depth += m.y[v] * Math.sin(PITCH) + rz * Math.cos(PITCH);
					face[2 * k] = rx;
					face[2 * k + 1] = sy;
					minX = Math.min(minX, rx);
					maxX = Math.max(maxX, rx);
					minY = Math.min(minY, sy);
					maxY = Math.max(maxY, sy);
				}
				face[6] = depth;
				face[7] = alpha << 24 | colour(m, f, textureColours);
				faces.add(face);
			}
		}
		if (faces.isEmpty())
		{
			return null;
		}
		// Far faces first, so near ones cover them.
		faces.sort((p, q) -> Double.compare(q[6], p[6]));
		double scale = (SIZE - 4) / Math.max(1, Math.max(maxX - minX, maxY - minY));
		double offX = (SIZE - (maxX - minX) * scale) / 2 - minX * scale;
		double offY = (SIZE - (maxY - minY) * scale) / 2 - minY * scale;
		BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		for (double[] face : faces)
		{
			Polygon p = new Polygon();
			for (int k = 0; k < 3; k++)
			{
				p.addPoint((int) Math.round(face[2 * k] * scale + offX), (int) Math.round(face[2 * k + 1] * scale + offY));
			}
			Color colour = new Color((int) face[7], true);
			g.setColor(colour);
			g.fillPolygon(p);
			if (colour.getAlpha() == 255)
			{
				g.drawPolygon(p);
			}
		}
		g.dispose();
		outline(image);
		return image;
	}

	/** Flat colour for a face, from its lit vertices or from the texture with the face's lighting applied. */
	private static int colour(Mesh m, int f, IntUnaryOperator textureColours)
	{
		boolean flat = m.colour3[f] == -1;
		if (m.textures != null && m.textures[f] != -1)
		{
			int rgb = textureColours.applyAsInt(Short.toUnsignedInt(m.textures[f]));
			int light = flat ? m.colour1[f] : (m.colour1[f] + m.colour2[f] + m.colour3[f]) / 3;
			light = Math.max(0, Math.min(128, light));
			return (rgb >> 16 & 0xFF) * light / 128 << 16 | (rgb >> 8 & 0xFF) * light / 128 << 8
				| (rgb & 0xFF) * light / 128;
		}
		if (flat)
		{
			return rgb(m.colour1[f]);
		}
		int[] corners = {m.colour1[f], m.colour2[f], m.colour3[f]};
		int r = 0;
		int g = 0;
		int b = 0;
		for (int c : corners)
		{
			int rgb = rgb(c);
			r += rgb >> 16 & 0xFF;
			g += rgb >> 8 & 0xFF;
			b += rgb & 0xFF;
		}
		return r / 3 << 16 | g / 3 << 8 | b / 3;
	}

	/** At icon size, use the average opaque texel for each material. */
	private static int textureColour(TextureProvider textures, int id)
	{
		if (textures == null)
		{
			return 0x808080;
		}
		int[] pixels = textures.load(id);
		int r = 0;
		int g = 0;
		int b = 0;
		int count = 0;
		if (pixels != null)
		{
			for (int pixel : pixels)
			{
				if (pixel != 0)
				{
					r += pixel >> 16 & 0xFF;
					g += pixel >> 8 & 0xFF;
					b += pixel & 0xFF;
					count++;
				}
			}
		}
		return count == 0 ? rgb(textures.getDefaultColor(id)) : r / count << 16 | g / count << 8 | b / count;
	}

	/** The game's packed HSL (6 bits hue, 3 saturation, 7 lightness) as RGB. */
	static int rgb(int hsl)
	{
		double h = (hsl >> 10 & 0x3F) / 64.0 + 0.0078125;
		double s = (hsl >> 7 & 0x07) / 8.0 + 0.0625;
		double l = (hsl & 0x7F) / 128.0;
		return hslToRgb(h, s, l);
	}

	private static int hslToRgb(double h, double s, double l)
	{
		double q = l < 0.5 ? l * (1 + s) : l + s - l * s;
		double p = 2 * l - q;
		int r = (int) Math.round(255 * hue(p, q, h + 1 / 3.0));
		int g = (int) Math.round(255 * hue(p, q, h));
		int b = (int) Math.round(255 * hue(p, q, h - 1 / 3.0));
		return r << 16 | g << 8 | b;
	}

	private static double hue(double p, double q, double t)
	{
		t = t < 0 ? t + 1 : t > 1 ? t - 1 : t;
		if (t < 1 / 6.0)
		{
			return p + (q - p) * 6 * t;
		}
		if (t < 1 / 2.0)
		{
			return q;
		}
		return t < 2 / 3.0 ? p + (q - p) * (2 / 3.0 - t) * 6 : p;
	}

	/** Darkens the empty pixels beside the picture, as item sprites have. */
	private static void outline(BufferedImage image)
	{
		boolean[] edge = new boolean[SIZE * SIZE];
		for (int y = 0; y < SIZE; y++)
		{
			for (int x = 0; x < SIZE; x++)
			{
				if ((image.getRGB(x, y) >>> 24) != 0)
				{
					continue;
				}
				for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
				{
					int nx = x + d[0];
					int ny = y + d[1];
					if (nx >= 0 && ny >= 0 && nx < SIZE && ny < SIZE && (image.getRGB(nx, ny) >>> 24) != 0)
					{
						edge[y * SIZE + x] = true;
					}
				}
			}
		}
		for (int i = 0; i < edge.length; i++)
		{
			if (edge[i])
			{
				image.setRGB(i % SIZE, i / SIZE, OUTLINE.getRGB());
			}
		}
	}
}
