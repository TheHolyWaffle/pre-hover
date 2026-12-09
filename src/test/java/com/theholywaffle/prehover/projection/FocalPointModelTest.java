package com.theholywaffle.prehover.projection;

import com.theholywaffle.prehover.projection.Cameras.StillSample;
import java.util.List;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class FocalPointModelTest
{
	@Test
	public void recordedStillCamerasFocusOnThePlayer() throws Exception
	{
		List<StillSample> samples = Cameras.stillFixture();
		double referenceZ = Double.NaN;
		for (StillSample s : samples)
		{
			double[] focus = FocalPointModel.DEFAULT.focus(s.camera);
			assertEquals(s.playerX, focus[0], 1.5);
			assertEquals(s.playerY, focus[1], 1.5);
			// Same tile in every sample, so the follow height alone moves the focus up and down.
			double groundZ = focus[2] + FocalPointModel.DEFAULT.followHeight(s.camera.getScale());
			if (Double.isNaN(referenceZ))
			{
				referenceZ = groundZ;
			}
			assertEquals(referenceZ, groundZ, 3);
		}
	}

	@Test
	public void cameraAtMovesTheViewWithThePlayer()
	{
		FocalPointModel model = new FocalPointModel(1.25, -40);
		double[] player = {7104, 6848};
		CameraState now = Cameras.looking(model.focusAt(player[0], player[1], -120, 512), 1.1f, 2.0f, 512,
			model.distance(1.1f));
		double[] landing = {7104 + 3 * 128, 6848 - 5 * 128};
		CameraState there = model.cameraAt(now, landing[0], landing[1], -300);

		// An object seen from the landing tile looks like the same object, offset the other way, seen from here.
		float[] object = {7400, 6400, -350};
		int[] predicted = Projector.project(there, object[0], object[1], object[2]);
		int[] equivalent = Projector.project(now, (float) (object[0] - (landing[0] - player[0])),
			(float) (object[1] - (landing[1] - player[1])), object[2] - (-300 - -120));
		assertEquals(equivalent[0], predicted[0], 1);
		assertEquals(equivalent[1], predicted[1], 1);
	}

	@Test
	public void cameraAtTheCurrentTileIsTheCurrentCamera()
	{
		FocalPointModel model = new FocalPointModel(1.25, -40);
		CameraState now = Cameras.looking(model.focusAt(7000, 7000, -100, 700), 0.9f, 4.0f, 700, model.distance(0.9f));
		CameraState same = model.cameraAt(now, 7000, 7000, -100);
		assertEquals(now.getX(), same.getX(), 0.01);
		assertEquals(now.getY(), same.getY(), 0.01);
		assertEquals(now.getZ(), same.getZ(), 0.01);
	}

	/** While walking, the focal point trails the player. The prediction must use where it is, not the player. */
	@Test
	public void laggingCameraIsShiftedFromItsOwnFocus()
	{
		FocalPointModel model = new FocalPointModel(1.25, -40);
		double[] trailing = model.focusAt(6900, 6848, -100, 512);
		CameraState now = Cameras.looking(trailing, 1.0f, 0.3f, 512, model.distance(1.0f));
		CameraState settled = Cameras.looking(model.focusAt(7104, 6848, -100, 512), 1.0f, 0.3f, 512,
			model.distance(1.0f));
		CameraState predicted = model.cameraAt(now, 7104, 6848, -100);
		assertEquals(settled.getX(), predicted.getX(), 0.01);
		assertEquals(settled.getY(), predicted.getY(), 0.01);
		assertEquals(settled.getZ(), predicted.getZ(), 0.01);
	}
}
