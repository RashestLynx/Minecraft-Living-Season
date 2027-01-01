package dev.livingseasons.core;

import net.minecraft.util.RandomSource;

/** The rarer weather: hurricanes, ice storms, the rainy season of jungles and savannas, and the pressure of the air. */
public class Tempest {
	/** Ticks a hurricane lasts, and ticks before it in which the sky already gives it away. */
	public static final int HURRICANE = 30000, BREWS = 8000;
	/** Below this much force you are in the eye. */
	public static final float EYE = 0.12F;

	private static double smooth(double f) {
		f = Math.clamp(f, 0, 1);
		return f * f * (3 - 2 * f);
	}

	/** The time of year at which the hurricane of this year comes, or -1: every other year has none. Late August to the middle of October. */
	public static double hurricaneAt(long yearNumber, long seed) {
		double h = Weather.hash(yearNumber * 32452843 + seed * 17 + 5);
		return h < 0.5 ? -1 : 1.85 + 0.6 * Weather.hash(yearNumber * 49979693 + seed * 13 + 9);
	}

	/** Every one is different. How strong it is at its worst, 0.5 to 1. */
	public static float mightAt(long yearNumber, long seed) {
		return (float) (0.5 + 0.5 * Weather.hash(yearNumber * 49979693 + seed * 13 + 97));
	}

	/** And how fast it goes by. */
	public static float paceAt(long yearNumber, long seed) {
		return (float) (0.7 + 0.7 * Weather.hash(yearNumber * 49979693 + seed * 13 + 101));
	}

	/** How much of a hurricane has passed, 0 to 1. */
	private static double at(int left) {
		return 1 - left / (double) HURRICANE;
	}

	/** Without the eye: it grows for ten minutes, is at its worst, and dies down for as long. */
	private static double wall(int left) {
		double at = at(left);
		return smooth(Math.min(at, 1 - at) / 0.42);
	}

	/** How hard a hurricane blows with this many ticks left of it, 0 when there is none. More than {@link #HURRICANE}: it is still to come. In the eye it is all but still. */
	public static float force(int left) {
		return force(left, 1);
	}

	/** might: how strong this one is. */
	public static float force(int left, float might) {
		if (left <= 0 || left > HURRICANE) return 0;
		double out = smooth((Math.abs(at(left) - 0.5) - 0.045) / 0.03), eye = 0.05;
		return (float) (eye + (0.16 + 0.84 * wall(left) * might - eye) * out);
	}

	/** How hard it rains in it: in bands that come and go, and not at all in the eye. */
	public static float rain(int left) {
		return rain(left, 1);
	}

	/** might: how strong this one is. */
	public static float rain(int left, float might) {
		float force = force(left, might);
		return force < EYE ? 0 : (float) Math.clamp((0.2 + 0.9 * force) * (0.75 + 0.25 * Weather.wave(left / 420.0)), 0.25, 1);
	}

	/** Behind the eye the wind comes from the other side. In degrees. */
	public static double turn(int left) {
		return left <= 0 || left > HURRICANE ? 0 : 180 * smooth((at(left) - 0.46) / 0.08);
	}

	/** How high the sea stands above its shore, in eighths of a block. */
	public static int surge(int left) {
		return surge(left, 1);
	}

	/** might: how strong this one is. */
	public static int surge(int left, float might) {
		return left <= 0 || left > HURRICANE ? 0 : (int) Math.round(14 * might * smooth((Math.min(at(left), 1 - at(left)) - 0.12) / 0.3));
	}

	/** How far the clouds of one that is still to come have gathered. */
	public static float brewing(int left) {
		return left <= HURRICANE ? 0 : (float) smooth(1 - (left - HURRICANE) / (double) BREWS);
	}

	/** Around the first and the last frost, warm rain can fall on frozen ground. */
	public static boolean icy(SeasonClock clock) {
		double y = clock.year();
		return y > 2.8 && y < 3.12 || y > 3.7 || y < 0.1;
	}

	/** One in four storms of that time of year, but no blizzard. */
	public static boolean iceStorm(SeasonClock clock, Weather.Spell spell, RandomSource random) {
		return spell.wet() && !spell.thunder() && !spell.blizzard() && icy(clock) && random.nextInt(4) == 0;
	}

	/** From May to October it pours nearly every afternoon in jungles and savannas. */
	public static boolean rainySeason(SeasonClock clock) {
		return clock.month() >= 2 && clock.month() <= 7;
	}

	/** How hard it pours there at this time of this day, 0 when it is dry. In the dry season one day in twelve is wet. */
	public static float downpour(SeasonClock clock, long dayTime, long seed) {
		long day = Math.floorDiv(dayTime, 24000L);
		if (Weather.hash(day * 15487469 + seed + 41) >= (rainySeason(clock) ? 0.9 : 0.085)) return 0;
		double start = 5500 + 3500 * Weather.hash(day * 32452867 + seed + 43), length = 2500 + 3000 * Weather.hash(day * 86028157 + seed + 47);
		return shower((Math.floorMod(dayTime, 24000L) - start) / length, 0.7 + 0.3 * Weather.hash(day * 67867967 + seed + 53));
	}

	/** One downpour: it breaks loose fast and drips away slowly. */
	public static float shower(double at, double peak) {
		return at <= 0 || at >= 1 ? 0 : (float) (0.25 + (peak - 0.25) * smooth(Math.min(at / 0.15, (1 - at) / 0.35)));
	}

	/** How yellow the grass is there, 0 to 1: it dries out from November on, and is green again within weeks of the first rain in May. */
	public static double parch(SeasonClock clock) {
		double y = clock.year();
		return y > 1.5 ? smooth((y - 2.75) / 0.7) : 1 - smooth((y - 0.68) / 0.15);
	}

	/** Millibars, for a storm this strong: 0 = fine weather. drop: how deep the worst of it goes. */
	public static double pressure(long time, double drop) {
		return 1015 + 7 * (Weather.wave(time / 30000.0 + 300) - 0.5) - drop;
	}

	/** Pressure a hurricane takes away: it falls well before, and is lowest in the eye. */
	public static double hollow(int left) {
		return hollow(left, 1);
	}

	/** might: how strong this one is. */
	public static double hollow(int left, float might) {
		if (left <= 0) return 0;
		return left > HURRICANE ? 22 * smooth(1 - (left - HURRICANE) / (double) BREWS) : 22 * smooth(Math.min(1, left / 6000.0)) + 48 * might * smooth(1 - 2 * Math.abs(at(left) - 0.5));
	}

	/** Bright nights full of shooting stars: the middle of August and the middle of December. */
	public static boolean meteors(SeasonClock clock) {
		double y = clock.year();
		return y > 1.75 && y < 1.87 || y > 3.12 && y < 3.2;
	}

	/** Miles an hour. A hurricane blows harder than any other wind. */
	public static long mph(SeasonClock clock, double wind) {
		return Math.round(Weather.mph(wind) * (1 + 0.9 * clock.hurricane()));
	}
}
