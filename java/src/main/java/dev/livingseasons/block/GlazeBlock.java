package dev.livingseasons.block;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.SnowPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A skin of clear ice that freezing rain leaves on everything. You slide on it unless you sneak. The first sun takes it away. */
public class GlazeBlock extends Block {
	/** It lies on a path, which is a little lower than other blocks. */
	public static final BooleanProperty LOW = BooleanProperty.create("low");
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

	public GlazeBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(LOW, false));
	}

	@Override
	protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		SeasonClock clock = SeasonClock.current;
		if (clock.ice()) return;
		// On a day below freezing it lasts a good deal longer.
		int once = SnowPhysics.warm(level, pos.getX(), pos.getY(), pos.getZ()) ? 1 : !level.isBrightOutside() ? 40 : clock.freezing(pos.getY()) ? 9 : 4;
		if (random.nextInt(once) == 0) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
	}

	@Override
	protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.getFluidState().isEmpty() && (below.isFaceSturdy(level, pos.below(), Direction.UP) || below.is(Blocks.DIRT_PATH) || below.getBlock() instanceof LeavesBlock);
	}

	@Override
	protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState its, RandomSource random) {
		return side == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, level, ticks, pos, side, other, its, random);
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return SHAPE;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(LOW);
	}
}
