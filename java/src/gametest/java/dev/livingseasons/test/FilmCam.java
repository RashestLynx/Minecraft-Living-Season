package dev.livingseasons.test;

/** Where the film camera is: x, y, z, yaw, pitch. With follow on, the position is relative to the player. */
public class FilmCam {
	public static volatile boolean on, follow;
	public static volatile double[] from = new double[5], to = new double[5];

	public static double at(int i, float partial) {
		return from[i] + (to[i] - from[i]) * partial;
	}
}
