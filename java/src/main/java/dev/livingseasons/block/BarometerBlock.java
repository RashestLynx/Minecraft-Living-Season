package dev.livingseasons.block;

import com.mojang.serialization.MapCodec;
import dev.livingseasons.world.SeasonEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** Hangs on a wall. Its needle falls long before the clouds gather. */
public class BarometerBlock extends HorizontalDirectionalBlock {
	/** 0 is a hurricane, 8 the finest weather there is. */
	public static final IntegerProperty NEEDLE = IntegerProperty.create("needle", 0, 8);
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Block.box(3, 3, 14, 13, 13, 16));
	private static final int EVERY = 40;

	public BarometerBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(NEEDLE, 6));
	}

	/** 1020 millibars and more is 8, and every step down is four. The last one is for hurricanes. */
	public static int needle(double millibars) {
		return Mth.clamp((int) Math.round((millibars - 988) / 4), 0, 8);
	}

	@Override
	protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!old.is(this)) level.scheduleTick(pos, this, 1);
	}

	@Override
	protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		int now = needle(SeasonEngine.pressure(level, pos, 0));
		if (now != s.getValue(NEEDLE)) {
			level.setBlock(pos, s.setValue(NEEDLE, now), Block.UPDATE_CLIENTS);
			level.updateNeighbourForOutputSignal(pos, this);
		}
		level.scheduleTick(pos, this, EVERY);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel l) {
			double now = SeasonEngine.pressure(l, pos, 0), turn = SeasonEngine.pressure(l, pos, 1200) - now;
			String how = turn < -3 ? "falling_fast" : turn < -0.4 ? "falling" : turn > 0.4 ? "rising" : "steady";
			player.displayClientMessage(Component.translatable("message.living_seasons.barometer", Math.round(now), Component.translatable("message.living_seasons.barometer." + how)), true);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState s) {
		return true;
	}

	/** The worse the weather, the stronger the signal. */
	@Override
	protected int getAnalogOutputSignal(BlockState s, Level level, BlockPos pos, Direction side) {
		return 8 - s.getValue(NEEDLE);
	}

	@Override
	protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
		Direction out = s.getValue(FACING);
		return level.getBlockState(pos.relative(out.getOpposite())).isFaceSturdy(level, pos.relative(out.getOpposite()), out);
	}

	@Override
	protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState its, RandomSource random) {
		return side == s.getValue(FACING).getOpposite() && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, level, ticks, pos, side, other, its, random);
	}

	/** On the wall you point at, or else on the first one in sight. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext c) {
		for (Direction d : c.getNearestLookingDirections()) {
			if (d.getAxis().isVertical()) continue;
			BlockState s = defaultBlockState().setValue(FACING, d.getOpposite());
			if (canSurvive(s, c.getLevel(), c.getClickedPos())) return s;
		}
		return null;
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return SHAPES.get(s.getValue(FACING));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(BarometerBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING, NEEDLE);
	}
}
