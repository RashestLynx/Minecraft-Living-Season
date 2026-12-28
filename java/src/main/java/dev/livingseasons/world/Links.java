package dev.livingseasons.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What other mods of ours may ask or tell. Living Furniture has the heaters and the fridges, and finds these by name,
 * so neither mod needs the other. Do not rename anything here.
 */
public class Links {
	/** How far a heater warms indoors, sideways and up or down, alone and as a pair. Out in the wind no farther than a campfire, or a little. */
	private static final double[] INDOORS = {8.5, 14.5}, UP = {4.5, 6.5}, OUTDOORS = {3.5, 5.5};

	private record Heat(boolean roof, int two, long at) {
	}

	private static final Map<Level, Map<BlockPos, Heat>> HOT = new WeakHashMap<>();

	/** How hard winter is on people: 0 off, 1 easy, 2 normal, 3 hard. */
	public static int harsh() {
		return Winter.harsh();
	}

	/** A heater burns here. It has to say so again at least once a second. Two is a pair side by side. */
	public static void glow(Level level, BlockPos pos, boolean two) {
		boolean roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + 1;
		HOT.computeIfAbsent(level, l -> new HashMap<>()).put(pos.immutable(), new Heat(roof, two ? 1 : 0, level.getGameTime()));
	}

	/** Brings the dates in a cold place up to date, before its food goes somewhere else. */
	public static void settle(Container c) {
		Spoilage.settle(c);
	}

	/** Is a heater warming this spot? Farther away than a campfire reaches it takes a roof over both. */
	public static boolean warms(Level level, double x, double y, double z, boolean indoors) {
		var hot = HOT.get(level);
		if (hot == null) return false;
		long now = level.getGameTime();
		hot.values().removeIf(h -> now - h.at > 30 || h.at > now);
		for (var e : hot.entrySet()) {
			BlockPos p = e.getKey();
			double far = Math.hypot(p.getX() + 0.5 - x, p.getZ() + 0.5 - z), high = Math.abs(p.getY() - y);
			int two = e.getValue().two;
			if (far <= OUTDOORS[two] && high <= 2.5 || e.getValue().roof && indoors && far <= INDOORS[two] && high <= UP[two]) return true;
		}
		return false;
	}
}
