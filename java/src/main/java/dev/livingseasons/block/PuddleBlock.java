package dev.livingseasons.block;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Seasonal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Rain that stands on the ground until the sun has dried it. It splashes under your feet and freezes in the cold. */
public class PuddleBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 0.5, 16);

	public PuddleBlock(Properties props) {
		super(props);
	}

	@Override
	protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		if (Seasonal.rain(level, pos) > 0.3F) return;
		if (SeasonClock.current.freezing(pos.getY()) && Seasonal.is(level.getBiome(pos).value())) level.setBlock(pos, ModBlocks.GLAZE.defaultBlockState(), Block.UPDATE_CLIENTS);
		else if (random.nextInt(level.isBrightOutside() ? 3 : 9) == 0) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
	}

	@Override
	protected void entityInside(BlockState s, Level level, BlockPos pos, Entity e, InsideBlockEffectApplier effects, boolean intersects) {
		if (!level.isClientSide() || e.getDeltaMovement().horizontalDistanceSqr() < 0.004 || level.random.nextInt(2) != 0) return;
		level.addParticle(ParticleTypes.SPLASH, e.getX() + (level.random.nextDouble() - 0.5) * 0.6, pos.getY() + 0.1, e.getZ() + (level.random.nextDouble() - 0.5) * 0.6, e.getDeltaMovement().x, 0.12, e.getDeltaMovement().z);
	}

	@Override
	protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.getFluidState().isEmpty() && below.isFaceSturdy(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState its, RandomSource random) {
		return side == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, level, ticks, pos, side, other, its, random);
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return SHAPE;
	}
}
