package dev.livingseasons.world;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.IcicleBlock;
import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.core.SeasonClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Where icicles form, and when one comes down on somebody. */
public class Icicles {
	/** How far down from the top of a roof its underside may be, and how much lower the land beside it has to lie. */
	private static final int THICK = 3, DROP = 2;

	/** Lets one form under the edge of a roof, a rock or a branch in this column. g: the first free block above it. */
	public static boolean hang(ServerLevel level, int x, int g, int z, double chance) {
		if (level.random.nextDouble() >= chance || SeasonClock.noise(x, 37, z) > 0.6) return false;
		boolean edge = false;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int n = SnowPhysics.ground(level, x + d.getStepX(), z + d.getStepZ());
			if (n != SnowPhysics.NONE && n <= g - DROP - 1) edge = true;
		}
		if (!edge) return false;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, g - 1, z);
		for (int i = 0; i < THICK; i++, p.move(Direction.DOWN)) {
			if (!level.getBlockState(p.below()).isAir()) continue;
			BlockPos at = p.below();
			if (!level.getBlockState(at.below()).isAir() || !ModBlocks.ICICLE.defaultBlockState().canSurvive(level, at) || SnowPhysics.warm(level, x, at.getY(), z)) return false;
			level.setBlock(at, ModBlocks.ICICLE.defaultBlockState(), Block.UPDATE_CLIENTS);
			return true;
		}
		return false;
	}

	/** Now and then a long one lets go as somebody walks by underneath, most easily while it thaws. */
	static void tick(ServerLevel level) {
		if (!SeasonConfig.INSTANCE.icicles || level.getGameTime() % 10 != 0) return;
		for (ServerPlayer p : level.players()) {
			if (p.isCreative() || p.isSpectator()) continue;
			BlockPos over = above(level, p);
			if (over == null || level.random.nextInt(mild(level, over) ? 6 : 14) != 0) continue;
			IcicleBlock.drop(level, over);
		}
	}

	/** The long icicle over somebody's head, or null. */
	public static BlockPos above(ServerLevel level, ServerPlayer p) {
		BlockPos eye = BlockPos.containing(p.getEyePosition());
		for (int i = 1; i <= 12; i++) {
			BlockState s = level.getBlockState(eye.above(i));
			if (s.is(ModBlocks.ICICLE)) return s.getValue(IcicleBlock.SIZE) == 3 ? eye.above(i) : null;
			if (!s.isAir()) return null;
		}
		return null;
	}

	/** Do icicles drip here? In spring, and on sunny days of a warm spell. */
	public static boolean mild(net.minecraft.world.level.Level level, BlockPos at) {
		SeasonClock clock = SeasonClock.current;
		long time = Math.floorMod(level.getDayTime(), 24000L);
		boolean cold = level.getBiome(at).value().coldEnoughToSnow(at, level.getSeaLevel());
		return !cold && (!clock.freezing(at.getY()) || clock.chill() > 2 && clock.cover() < 0.5F && time > 3000 && time < 9500) && !clock.ice();
	}
}
