package dev.livingseasons.block;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.core.Tempest;
import dev.livingseasons.world.Gusts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** An arrow on a pole that points to where the wind comes from. Whoever touches it reads the speed as well. */
public class WeatherVaneBlock extends Block {
	/** Where the arrow points, in sixteenths of a circle: 0 is north, 4 is east. */
	public static final IntegerProperty POINTS = IntegerProperty.create("points", 0, 15);
	private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 15, 12);
	private static final int EVERY = 10;
	private static final String[] FROM = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};

	public WeatherVaneBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(POINTS, 0));
	}

	/** Where the wind comes from. */
	public static int points() {
		SeasonClock c = SeasonClock.current;
		return Math.floorMod(Math.round(Math.toDegrees(Math.atan2(-c.windX(), c.windZ())) / 22.5), 16);
	}

	/** How hard it blows just above this block. A roof over it, or a wall, keeps the wind off. */
	public static double wind(Level level, BlockPos pos) {
		return Gusts.at(level, Vec3.atCenterOf(pos).add(0, 0.6, 0));
	}

	protected BlockState blown(BlockState s, ServerLevel level, BlockPos pos) {
		return wind(level, pos) < 0.04 ? s : s.setValue(POINTS, points());
	}

	@Override
	protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!old.is(this)) level.scheduleTick(pos, this, 1);
	}

	@Override
	protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockState now = blown(s, level, pos);
		if (now != s) level.setBlock(pos, now, Block.UPDATE_CLIENTS);
		level.updateNeighbourForOutputSignal(pos, this);
		level.scheduleTick(pos, this, EVERY);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel) {
			long mph = Tempest.mph(SeasonClock.current, wind(level, pos));
			player.displayClientMessage(mph < 1 ? Component.translatable("message.living_seasons.still")
				: Component.translatable("message.living_seasons.wind", Component.translatable("living_seasons.from." + FROM[(points() + 1) / 2 % 8]), mph, Math.round(mph * 1.609)), true);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState s) {
		return true;
	}

	/** The harder it blows, the stronger the signal. */
	@Override
	protected int getAnalogOutputSignal(BlockState s, Level level, BlockPos pos, Direction side) {
		return (int) Math.round(wind(level, pos) * 15);
	}

	@Override
	protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP, SupportType.CENTER);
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
		b.add(POINTS);
	}
}
