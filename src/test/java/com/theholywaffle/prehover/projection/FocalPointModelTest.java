package com.theholywaffle.prehover.projection;

import com.theholywaffle.prehover.projection.Cameras.StillSample;
import java.util.List;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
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

	/** Focal x on the ticks after a recorded climb up the Farming Guild rope ladder; it ends at 7231.7. */
	@Test
	public void easesLikeTheRecordedClimb()
	{
		double target = 7231.7;
		assertEquals(7248.6, FocalPointModel.easedFocus(7352.5, 0, target, 0, 600)[0], 1.5);
		assertEquals(7233.9, FocalPointModel.easedFocus(7248.6, 0, target, 0, 600)[0], 1.0);
	}

	@Test
	public void snapsWhenTheJumpIsLong()
	{
		assertArrayEquals(new double[]{9000, 7000}, FocalPointModel.easedFocus(7000, 7000, 9000, 7000, 0), 0);
	}

	@Test
	public void arrivalInstantKeepsTheFocusButTakesTheNewGround()
	{
		FocalPointModel model = new FocalPointModel(1.25, -164);
		CameraState now = Cameras.looking(model.focusAt(7104, 6848, -160, 500), 1.0f, 0.5f, 500, model.distance(1.0f));
		FocalPointModel.Ground upstairs = (x, y) -> -1056;

		CameraState instant = model.cameraAfterArrival(now, 7104 - 128, 6848, upstairs, 0);
		assertEquals(now.getX(), instant.getX(), 0.01);
		assertEquals(now.getY(), instant.getY(), 0.01);
		assertEquals(now.getZ() - 896, instant.getZ(), 0.01);

		CameraState settled = model.cameraAfterArrival(now, 7104 - 128, 6848, upstairs, Double.POSITIVE_INFINITY);
		CameraState expected = model.cameraAt(now, 7104 - 128, 6848, -1056);
		assertEquals(expected.getX(), settled.getX(), 0.01);
		assertEquals(expected.getY(), settled.getY(), 0.01);
		assertEquals(expected.getZ(), settled.getZ(), 0.01);
	}

	@Test
	public void followingAStillPlayerMatchesTheClosedForm()
	{
		FocalPointModel.Approach still = FocalPointModel.Approach.standingAt(7000, 7000);
		double[] f = FocalPointModel.followedFocus(7200, 6900, still, 600);
		double[] closed = FocalPointModel.easedFocus(7200, 6900, 7000, 7000, 600);
		assertArrayEquals(closed, f, 1e-6);
	}

	@Test
	public void followingAWalkTrailsBehindThePlayer()
	{
		// Running two tiles in one tick, then standing.
		FocalPointModel.Approach run = new FocalPointModel.Approach(7000, 7000, 7256, 7000, 600);
		double[] during = FocalPointModel.followedFocus(7000, 7000, run, 600);
		assertEquals(7000, during[1], 1e-9);
		assertTrue(during[0] > 7000 && during[0] < 7256 - 64);
		double[] later = FocalPointModel.followedFocus(7000, 7000, run, 3000);
		assertEquals(7256, later[0], 1);
	}

	@Test
	public void arrivalAfterWaitingStartsFromTheCaughtUpFocus()
	{
		FocalPointModel model = new FocalPointModel(1.25, -164);
		double[] trailing = model.focusAt(6900, 6848, -160, 500);
		CameraState now = Cameras.looking(trailing, 1.0f, 0.5f, 500, model.distance(1.0f));
		FocalPointModel.Ground flat = (x, y) -> -160;
		FocalPointModel.Approach standing = FocalPointModel.Approach.standingAt(7104, 6848);
		// After 5 s of standing next to the ladder the camera has caught up: same as if it had been there all along.
		CameraState waited = model.cameraAfterArrival(now, standing, 5000, 7104 - 128, 6848, flat, 150);
		CameraState settledNow = Cameras.looking(model.focusAt(7104, 6848, -160, 500), 1.0f, 0.5f, 500,
			model.distance(1.0f));
		CameraState expected = model.cameraAfterArrival(settledNow, 7104 - 128, 6848, flat, 150);
		assertEquals(expected.getX(), waited.getX(), 0.5);
		assertEquals(expected.getY(), waited.getY(), 0.5);
		assertEquals(expected.getZ(), waited.getZ(), 0.5);
	}
}
