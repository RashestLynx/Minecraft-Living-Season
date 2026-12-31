package dev.livingseasons.block;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.core.Tornado;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Howls while a tornado is close or a hurricane is at its worst, and gives a redstone signal too. A lever or a button sets it off for a drill. */
public class StormSirenBlock extends Block {
	public static final BooleanProperty ON = BooleanProperty.create("on");
	/** Blocks from which it notices a tornado. */
	public static final double NOTICES = 300;
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);
	/** Ticks between looks, and ticks one howl lasts. */
	private static final int EVERY = 20, HOWL = 100;

	public StormSirenBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(ON, false));
	}

	/** Is there a reason to howl here? */
	public static boolean danger(Level level, BlockPos pos) {
		if (level.dimension() != Level.OVERWORLD) return false;
		Tornado t = Tornado.current;
		return t != null && Math.hypot(t.x() - pos.getX(), t.z() - pos.getZ()) < NOTICES || SeasonClock.current.hurricane() > 0.7F;
	}

	/** Its own signal does not count, or it would never stop. */
	private static boolean powered(Level level, BlockPos pos) {
		for (Direction d : Direction.values()) if (!level.getBlockState(pos.relative(d)).is(ModBlocks.STORM_SIREN) && level.getBlockState(pos.relative(d)).isSignalSource()
			&& level.getSignal(pos.relative(d), d) > 0 && !(level.getBlockState(pos.relative(d)).getBlock() instanceof net.minecraft.world.level.block.RedStoneWireBlock)) return true;
		return false;
	}

	@Override
	protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!old.is(this)) level.scheduleTick(pos, this, 1);
	}

	@Override
	protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean on = danger(level, pos) || powered(level, pos);
		if (on != s.getValue(ON)) level.setBlock(pos, s.setValue(ON, on), Block.UPDATE_ALL);
		// All sirens howl together.
		long into = level.getGameTime() % HOWL;
		if (on && (into < EVERY || !s.getValue(ON))) level.playSound(null, pos, LivingSeasons.SIREN, SoundSource.BLOCKS, 5, 1);
		level.scheduleTick(pos, this, EVERY);
	}

	@Override
	protected boolean isSignalSource(BlockState s) {
		return true;
	}

	@Override
	protected int getSignal(BlockState s, BlockGetter level, BlockPos pos, Direction side) {
		return s.getValue(ON) ? 15 : 0;
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return SHAPE;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(ON);
	}
}
