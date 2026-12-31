package dev.livingseasons.block;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Icicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Hangs from the edge of a roof, grows while it freezes, drips when it is mild, and falls on whoever is below. */
public class IcicleBlock extends Block implements Fallable {
	public static final IntegerProperty SIZE = IntegerProperty.create("size", 1, 3);
	private static final VoxelShape[] SHAPES = {Block.box(5, 11, 5, 11, 16, 11), Block.box(4, 6, 4, 12, 16, 12), Block.box(4, 1, 4, 12, 16, 12)};

	public IcicleBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(SIZE, 1));
	}

	/** Lets go of it. */
	public static void drop(ServerLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		if (!s.is(ModBlocks.ICICLE)) return;
		level.playSound(null, pos, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, 1, 1.6F);
		FallingBlockEntity f = FallingBlockEntity.fall(level, pos, s);
		f.disableDrop();
		f.setHurtsEntities(1, 2 + 2 * s.getValue(SIZE));
	}

	@Override
	public void onBrokenAfterFall(Level level, BlockPos pos, FallingBlockEntity e) {
		if (level instanceof ServerLevel l) l.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, e.getBlockState()), e.getX(), e.getY() + 0.2, e.getZ(), 25, 0.25, 0.1, 0.25, 0.1);
		level.playSound(null, pos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.8F, 1.4F);
	}

	@Override
	public DamageSource getFallDamageSource(Entity e) {
		return e.damageSources().fallingStalactite(e);
	}

	@Override
	protected void onProjectileHit(Level level, BlockState s, BlockHitResult hit, Projectile shot) {
		if (level instanceof ServerLevel l) drop(l, hit.getBlockPos());
	}

	@Override
	protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
		int size = s.getValue(SIZE);
		SeasonClock clock = SeasonClock.current;
		boolean cold = clock.ice() || clock.freezing(pos.getY()) || level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel());
		if (cold && !Icicles.mild(level, pos)) {
			if (size < 3 && random.nextInt(clock.ice() ? 1 : 5) == 0) level.setBlock(pos, s.setValue(SIZE, size + 1), Block.UPDATE_CLIENTS);
		} else if (!cold && random.nextInt(2) == 0) {
			if (size == 3 && random.nextInt(3) == 0) drop(level, pos);
			else if (size == 1) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			else level.setBlock(pos, s.setValue(SIZE, size - 1), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(4) == 0 && Icicles.mild(level, pos)) level.addParticle(ParticleTypes.DRIPPING_WATER, pos.getX() + 0.5, pos.getY() + 1 - s.getValue(SIZE) * 0.31, pos.getZ() + 0.5, 0, 0, 0);
	}

	@Override
	protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
		BlockState over = level.getBlockState(pos.above());
		return over.getBlock() instanceof LeavesBlock || over.isFaceSturdy(level, pos.above(), Direction.DOWN, SupportType.CENTER);
	}

	@Override
	protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState its, RandomSource random) {
		return side == Direction.UP && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, level, ticks, pos, side, other, its, random);
	}

	@Override
	protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
		return SHAPES[s.getValue(SIZE) - 1];
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(SIZE);
	}
}
