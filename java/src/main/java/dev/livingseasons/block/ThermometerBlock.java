package dev.livingseasons.block;

import com.mojang.serialization.MapCodec;
import dev.livingseasons.core.Thermometer;
import dev.livingseasons.item.Almanac;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** Hangs on a wall. The red in it climbs and sinks with the seasons, the hour and the fires nearby; whoever touches it reads the degrees. */
public class ThermometerBlock extends HorizontalDirectionalBlock {
	/** How high the red stands: 0 is 20 below zero and every step is five degrees. */
	public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 12);
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Block.box(5, 1, 14, 11, 15, 16));
	private static final int EVERY = 40;

	public ThermometerBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HEAT, 6));
	}

	/** In °C, the same as the almanac would say there. */
	public static double measure(ServerLevel level, BlockPos p) {
		return Almanac.temperature(level, p, Vec3.atBottomCenterOf(p));
	}

	private static int heat(double t) {
		return Mth.clamp((int) Math.round((t + 20) / 5), 0, 12);
	}

	@Override
	protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!old.is(this)) level.scheduleTick(pos, this, 1);
	}

	@Override
	protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		int now = heat(measure(level, pos));
		if (now != s.getValue(HEAT)) level.setBlock(pos, s.setValue(HEAT, now), Block.UPDATE_CLIENTS);
		level.scheduleTick(pos, this, EVERY);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel l) {
			double t = measure(l, pos);
			player.displayClientMessage(Component.translatable("message.living_seasons.thermometer", Thermometer.fahrenheit(t), Math.round(t)), true);
		}
		return InteractionResult.SUCCESS;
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
		return simpleCodec(ThermometerBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING, HEAT);
	}
}
