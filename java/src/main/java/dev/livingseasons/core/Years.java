package dev.livingseasons.core;

/**
 * No two years are alike: every season begins up to 18 days before or after its day in the calendar, so it is longer or shorter too.
 * Nature goes by its own time, in seasons since the world began, and the calendar by another.
 */
public class Years {
	/** How late this season begins, in seasons. season: counted since the world began. */
	public static double late(long season, long seed) {
		return (Weather.hash(season * 15487457 + seed * 29 + 71) - 0.5) * 0.4;
	}

	/** What the calendar says at this moment of nature. */
	public static double toCalendar(double nature, long seed) {
		long k = (long) Math.floor(nature);
		double f = nature - k;
		return nature + late(k, seed) * (1 - f) + late(k + 1, seed) * f;
	}

	/** And the other way round. */
	public static double toNature(double calendar, long seed) {
		long k = (long) Math.floor(calendar) + 1;
		while (k + late(k, seed) > calendar) k--;
		double from = k + late(k, seed);
		return k + (calendar - from) / (k + 1 + late(k + 1, seed) - from);
	}
}
