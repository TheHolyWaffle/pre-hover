package com.theholywaffle.prehover.projection;

import com.theholywaffle.prehover.projection.Cameras.StillSample;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class FocalPointCalibrationTest
{
	private static final FocalPointModel TRUTH = new FocalPointModel(1.2, -60);

	private static CameraState settledOn(double x, double y, double ground, float pitch, float yaw, int scale)
	{
		return Cameras.looking(TRUTH.focusAt(x, y, ground, scale), pitch, yaw, scale, TRUTH.distance(pitch));
	}

	@Test
	public void convergesOnTheTrueModel()
	{
		FocalPointCalibration calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		float[] pitches = {0.5f, 0.8f, 1.1f};
		int[] scales = {300, 600, 1400};
		for (int i = 0; i < 9; i++)
		{
			double ground = -100 - 40 * i;
			assertNotNull(calibration.offer(settledOn(7000 + i, 7000, ground, pitches[i % 3], 0.3f * i, scales[i / 3]),
				7000 + i, 7000, ground));
		}
		assertEquals(TRUTH.getDistanceScale(), calibration.getModel().getDistanceScale(), 1e-4);
		assertEquals(TRUTH.getFollowBase(), calibration.getModel().getFollowBase(), 0.05);
		assertEquals(9, calibration.getAccepted());
	}

	@Test
	public void rejectsACameraThatHasNotCaughtUp()
	{
		FocalPointCalibration calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		// Facing north, the player is 100 units east of where the camera looks.
		FocalPointCalibration.Measurement m = calibration.offer(settledOn(7000, 7000, -100, 1f, 0f, 512), 7100, 7000, -100);
		assertFalse(m.isAccepted());
		assertEquals(100, m.getLateral(), 0.5);
		assertEquals(FocalPointModel.DEFAULT, calibration.getModel());
	}

	@Test
	public void ignoresAnOutlierButResetsWhenOutliersKeepComing()
	{
		FocalPointCalibration calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		calibration.offer(settledOn(7000, 7000, -100, 1f, 0f, 512), 7000, 7000, -100);
		FocalPointModel calibrated = calibration.getModel();

		// The ground under the player was read 200 units too high: the follow height looks very different.
		for (int i = 0; i < FocalPointCalibration.RESET_AFTER_OUTLIERS - 1; i++)
		{
			assertFalse(calibration.offer(settledOn(7000, 7000, -100, 1f, 0f, 512), 7000, 7000, -300).isAccepted());
			assertEquals(calibrated, calibration.getModel());
		}
		assertTrue(calibration.offer(settledOn(7000, 7000, -100, 1f, 0f, 512), 7000, 7000, -300).isAccepted());
		assertEquals(TRUTH.getFollowBase() - 200, calibration.getModel().getFollowBase(), 0.05);
	}

	@Test
	public void recordedStillCamerasGiveTheDefaultDistance() throws Exception
	{
		FocalPointCalibration calibration = new FocalPointCalibration(FocalPointModel.DEFAULT);
		for (StillSample s : Cameras.stillFixture())
		{
			assertTrue(calibration.offer(s.camera, s.playerX, s.playerY, 0).isAccepted());
		}
		assertEquals(FocalPointModel.DEFAULT_DISTANCE_SCALE, calibration.getModel().getDistanceScale(), 0.002);
	}
}
