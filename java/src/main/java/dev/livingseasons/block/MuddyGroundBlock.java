package dev.livingseasons.block;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Seasonal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Earth soaked by the rain. It holds your feet, and turns back into what it was once the sun has dried it. */
public class MuddyGroundBlock extends Block {
	/** What it was: 0 dirt, 1 coarse dirt, 2 a path. */
	public static final IntegerProperty SOIL = IntegerProperty.create("soil", 0, 2);
	private static final Block[] WAS = {Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.DIRT_PATH};
	private static final VoxelShape PATH = Block.box(0, 0, 0, 16, 15, 16);

	public MuddyGroundBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(SOIL, 0));
	}

	/** Which kind of ground this is, or -1 if it does not turn to mud. */
	public static int soil(BlockState s) {
		for (int i = 0; i < WAS.length; i++) if (s.is(WAS[i])) return i;
		return -1;
	}

	@Override
	protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos up = pos.above();
		boolean covered = level.getBlockState(up).isSolidRender();
		if (!covered && Seasonal.rain(level, up) > 0.3F) return;
		// Under a roof, or frozen hard, it is ordinary ground again at once.
		if (covered || SeasonClock.current.freezing(up.getY()) || random.nextInt(level.isBrightOutside() ? 4 : 12) == 0) level.setBlockAndUpdate(pos, WAS[s.getValue(SOIL)].defaultBlockState());
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return s.getValue(SOIL) == 2 ? PATH : super.getShape(s, level, pos, c);
	}

	@Override
	protected boolean useShapeForLightOcclusion(BlockState s) {
		return s.getValue(SOIL) == 2;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(SOIL);
	}
}
