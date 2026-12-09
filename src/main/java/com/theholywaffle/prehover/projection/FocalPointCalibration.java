package com.theholywaffle.prehover.projection;

import lombok.Getter;
import lombok.Value;

/**
 * Refines {@link FocalPointModel} from moments when both the player and the camera are still. The camera axis then
 * passes through the focal point above the player, which gives one measurement of the distance and follow height.
 */
public class FocalPointCalibration
{
	/** The axis must pass this close (local units) to the player, else the camera hasn't caught up. */
	static final double MAX_LATERAL = 4;
	/** Measurements this far off the current model (relative distance, local units of height) are outliers. */
	static final double MAX_DISTANCE_ERROR = 0.1;
	static final double MAX_FOLLOW_ERROR = 64;
	/** Measurements that agree with the model nudge it by this weight; the first few count more. */
	static final double MIN_WEIGHT = 0.2;
	/** After this many outliers in a row the model itself is wrong (e.g. other camera settings): start over. */
	static final int RESET_AFTER_OUTLIERS = 5;

	@Getter
	private FocalPointModel model;
	@Getter
	private int accepted;
	@Getter
	private int rejected;
	private int outliersInARow;

	public FocalPointCalibration(FocalPointModel start)
	{
		model = start;
	}

	@Value
	public static class Measurement
	{
		double distanceScale;
		double followBase;
		/** Distance from the player to the camera axis, horizontally. */
		double lateral;
		boolean accepted;
	}

	/**
	 * Feeds one still moment: the player at local ({@code x}, {@code y}) with {@code ground} under them. Returns the
	 * measurement, or null when the camera looks too flat to tell.
	 */
	public Measurement offer(CameraState camera, double x, double y, double ground)
	{
		double[] f = camera.forward();
		double horizontal = Math.hypot(f[0], f[1]);
		if (horizontal < 1e-3 || f[2] < 1e-3)
		{
			return null;
		}
		double dx = x - camera.getX();
		double dy = y - camera.getY();
		double along = (dx * f[0] + dy * f[1]) / (horizontal * horizontal);
		double lateral = Math.abs(dx * f[1] - dy * f[0]) / horizontal;
		double focusZ = camera.getZ() + along * f[2];
		double distanceScale = along / FocalPointModel.distanceFactor(camera.getPitch());
		double followBase = ground - focusZ - FocalPointModel.followFactor(camera.getScale());

		if (lateral > MAX_LATERAL)
		{
			rejected++;
			return new Measurement(distanceScale, followBase, lateral, false);
		}
		boolean outlier = accepted > 0 && (Math.abs(distanceScale / model.getDistanceScale() - 1) > MAX_DISTANCE_ERROR
			|| Math.abs(followBase - model.getFollowBase()) > MAX_FOLLOW_ERROR);
		if (outlier && ++outliersInARow >= RESET_AFTER_OUTLIERS)
		{
			accepted = 0;
			outlier = false;
		}
		boolean ok = !outlier;
		if (ok)
		{
			outliersInARow = 0;
			double w = Math.max(MIN_WEIGHT, 1.0 / (accepted + 1));
			model = new FocalPointModel(
				blend(model.getDistanceScale(), distanceScale, w),
				blend(model.getFollowBase(), followBase, w));
			accepted++;
		}
		else
		{
			rejected++;
		}
		return new Measurement(distanceScale, followBase, lateral, ok);
	}

	private static double blend(double from, double to, double weight)
	{
		return from + (to - from) * weight;
	}
}
