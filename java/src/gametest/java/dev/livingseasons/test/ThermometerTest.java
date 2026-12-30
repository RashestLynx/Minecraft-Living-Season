package dev.livingseasons.test;

import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.block.ThermometerBlock;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;

/** The thermometer on the wall. */
public class ThermometerTest {
	private static void check(GameTestHelper h, boolean ok, String claim) {
		if (!ok) h.fail(Component.literal("not true: " + claim));
	}

	@GameTest(maxTicks = 200)
	public void aFireDrivesItUpAndItNeedsItsWall(GameTestHelper h) {
		BlockPos wall = new BlockPos(4, 2, 4), at = wall.north();
		h.setBlock(wall, Blocks.STONE);
		h.setBlock(at, ModBlocks.THERMOMETER.defaultBlockState().setValue(ThermometerBlock.FACING, Direction.NORTH));
		// All at once: other tests turn the seasons meanwhile.
		BlockPos here = h.absolutePos(at);
		double before = ThermometerBlock.measure(h.getLevel(), here);
		int low = reads(h, at);
		check(h, low == Math.clamp(Math.round((before + 20) / 5), 0, 12), "it shows how warm it is: " + low + " at " + before);
		h.setBlock(at.north(2), Blocks.CAMPFIRE);
		double after = ThermometerBlock.measure(h.getLevel(), here);
		check(h, after > before + 5, "a fire warms the air: " + before + " to " + after);
		check(h, reads(h, at) > low, "the red climbs");
		h.setBlock(wall, Blocks.AIR);
		h.runAfterDelay(3, () -> {
			h.assertBlockPresent(Blocks.AIR, at);
			h.succeed();
		});
	}

	private static int reads(GameTestHelper h, BlockPos at) {
		BlockPos here = h.absolutePos(at);
		h.getLevel().getBlockState(here).tick(h.getLevel(), here, h.getLevel().random);
		return h.getBlockState(at).getValue(ThermometerBlock.HEAT);
	}
}
