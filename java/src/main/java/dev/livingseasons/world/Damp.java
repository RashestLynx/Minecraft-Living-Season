package dev.livingseasons.world;

import com.mojang.serialization.Codec;
import dev.livingseasons.LivingSeasons;
import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.FloodwaterBlock;
import dev.livingseasons.block.GlazeBlock;
import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.block.MuddyGroundBlock;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.core.Tempest;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** What falling water does to the land: ice where it freezes, puddles and mud where it does not, and the sea that a hurricane pushes ashore. */
public class Damp {
	/** The sea has been in this chunk. */
	private static final AttachmentType<Boolean> SURGED = AttachmentRegistry.createPersistent(LivingSeasons.id("surged"), Codec.BOOL);
	/** From this much rain on the ground gets soft. */
	private static final float SOAKS = 0.5F;

	/** Loads this class before any world does. */
	public static void init() {
	}

	/** One column of every chunk now and then: all of them have had their turn after a minute and a half. */
	static void chunk(ServerLevel level, LevelChunk chunk, int surge, float force) {
		boolean was = chunk.getAttachedOrElse(SURGED, false);
		if (was && surge == 0) {
			recede(level, chunk);
			return;
		}
		SeasonClock clock = SeasonClock.current;
		if (!level.getLevelData().isRaining() && clock.downpour() <= 0 && surge == 0 || level.random.nextInt(8) != 0) return;
		int x = chunk.getPos().getMinBlockX() + level.random.nextInt(16), z = chunk.getPos().getMinBlockZ() + level.random.nextInt(16);
		if (surge > 0) flood(level, chunk, x, z, surge);
		if (force > 0.6F) batter(level, chunk, x, z);
		soak(level, clock, chunk, x, z);
	}

	/** What one column gets of the rain. */
	public static void soak(ServerLevel level, SeasonClock clock, LevelChunk chunk, int x, int z) {
		int g = SnowPhysics.ground(level, x, z);
		if (g == SnowPhysics.NONE || g <= level.getMinY()) return;
		BlockPos at = new BlockPos(x, g, z);
		float rain = Seasonal.rain(level, at);
		if (rain <= 0 || level.getBiome(at).value().getPrecipitationAt(at, level.getSeaLevel()) != Biome.Precipitation.RAIN) return;
		if (clock.ice() && Seasonal.is(level.getBiome(at).value())) {
			glaze(level, at);
			if (SeasonConfig.INSTANCE.icicles) Icicles.hang(level, x, g, z, 0.7);
			if (level.random.nextInt(60) == 0) snap(level, chunk, x, z);
		} else if (SeasonConfig.INSTANCE.mud && rain >= SOAKS) soften(level, clock, at);
	}

	/** Clear ice on top of whatever is out in the rain. */
	public static void glaze(ServerLevel level, BlockPos at) {
		BlockState s = level.getBlockState(at), below = level.getBlockState(at.below());
		if (!s.isAir() && !s.is(ModBlocks.PUDDLE) || SnowPhysics.warm(level, at.getX(), at.getY(), at.getZ())) return;
		BlockState ice = ModBlocks.GLAZE.defaultBlockState().setValue(GlazeBlock.LOW, below.is(Blocks.DIRT_PATH));
		if (ice.canSurvive(level, at)) level.setBlock(at, ice, Block.UPDATE_CLIENTS);
	}

	/** Puddles in the hollows, mud on paths and bare earth. */
	private static void soften(ServerLevel level, SeasonClock clock, BlockPos at) {
		if (clock.freezing(at.getY())) return;
		BlockPos under = at.below();
		BlockState ground = level.getBlockState(under);
		int soil = MuddyGroundBlock.soil(ground);
		if (soil >= 0) {
			if (level.getBlockState(at).isAir()) level.setBlock(under, ModBlocks.MUDDY_GROUND.defaultBlockState().setValue(MuddyGroundBlock.SOIL, soil), Block.UPDATE_CLIENTS);
		} else if (puddles(at.getX(), at.getZ()) && level.getBlockState(at).isAir() && !(ground.getBlock() instanceof LeavesBlock) && !ground.is(ModBlocks.MUDDY_GROUND) && !ground.is(net.minecraft.tags.BlockTags.SAND)
			&& ModBlocks.PUDDLE.defaultBlockState().canSurvive(level, at) && flat(level, at)) level.setBlock(at, ModBlocks.PUDDLE.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Water gathers in the same spots every time: patches a few blocks wide. */
	public static boolean puddles(int x, int z) {
		return SeasonClock.noise(x >> 2, 23, z >> 2) < 0.3 && SeasonClock.noise(x >> 1, 27, z >> 1) < 0.55 && SeasonClock.noise(x, 31, z) < 0.85;
	}

	/** It would run off if the land went down beside it. */
	private static boolean flat(ServerLevel level, BlockPos at) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int g = SnowPhysics.ground(level, at.getX() + d.getStepX(), at.getZ() + d.getStepZ());
			if (g == SnowPhysics.NONE || g < at.getY()) return false;
		}
		return true;
	}

	/** A branch breaks under the ice: a few leaves and some sticks come down. The leaves grow back in spring. */
	public static boolean snap(ServerLevel level, LevelChunk chunk, int x, int z) {
		BlockPos top = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);
		if (!loose(level.getBlockState(top))) return false;
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(top.offset(-1, -1, -1), top.offset(1, 0, 1))) {
			LevelChunk c = SnowPhysics.chunk(level, p.getX(), p.getZ());
			if (c == null || !loose(level.getBlockState(p)) || level.random.nextInt(5) < 2) continue;
			ChunkMemory.of(c).put(p, level.getBlockState(p));
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(p)), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.05);
			// The ice on it goes too.
			if (level.getBlockState(p.above()).is(ModBlocks.GLAZE)) level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			n++;
		}
		if (n == 0) return false;
		level.playSound(null, top, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.WEATHER, 0.7F, 1.5F);
		level.playSound(null, top, SoundEvents.GLASS_BREAK, SoundSource.WEATHER, 1, 1.2F);
		Block.popResource(level, top.below(), new ItemStack(Items.STICK, 1 + level.random.nextInt(2)));
		return true;
	}

	private static boolean loose(BlockState s) {
		return s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
	}

	// ---------------------------------------------------------------- hurricanes

	/** It strips a tree now and then, and beats down crops. */
	private static void batter(ServerLevel level, LevelChunk chunk, int x, int z) {
		if (level.random.nextInt(25) == 0) FallLeaves.tear(level, x, z);
		if (level.random.nextInt(4) != 0) return;
		BlockPos p = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1, z);
		BlockState s = level.getBlockState(p);
		if (s.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.getAge(s) > 0) level.setBlock(p, crop.getStateForAge(crop.getAge(s) - 1), Block.UPDATE_CLIENTS);
	}

	/** Low land by the sea: how far up the sea comes there is the same everywhere. */
	private static boolean coast(ServerLevel level, BlockPos at) {
		if (sea(level, at)) return true;
		for (int r = 8; r <= 24; r += 8) for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos p = at.relative(d, r);
			if (level.hasChunkAt(p) && sea(level, p)) return true;
		}
		return false;
	}

	private static boolean sea(ServerLevel level, BlockPos at) {
		var biome = level.getBiome(at);
		return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH);
	}

	/** The land under the water, as if the flood were not there. */
	private static int bed(ServerLevel level, LevelChunk chunk, int x, int z) {
		int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
		while (level.getBlockState(new BlockPos(x, y - 1, z)).is(ModBlocks.FLOODWATER)) y--;
		return y;
	}

	/** Brings one column to the height of the sea. True if it had anything to do with it. */
	public static boolean flood(ServerLevel level, LevelChunk chunk, int x, int z, int surge) {
		int g = bed(level, chunk, x, z), sea = level.getSeaLevel();
		if (g < sea || g > sea + 1 || !level.getBlockState(new BlockPos(x, g - 1, z)).getFluidState().isEmpty() || Meltwater.edge(level, x, z) || !coast(level, new BlockPos(x, g, z))) return false;
		if (!chunk.getAttachedOrElse(SURGED, false)) chunk.setAttached(SURGED, true);
		fill(level, x, g, z, surge - (g - sea) * 8);
		return true;
	}

	private static void fill(ServerLevel level, int x, int g, int z, int eighths) {
		// From the top down when it falls, and from the bottom up when it rises.
		for (int i = 1; i >= 0; i--) {
			BlockPos p = new BlockPos(x, g + i, z);
			BlockState s = level.getBlockState(p);
			if (s.is(ModBlocks.FLOODWATER) && eighths - i * 8 <= 0) Meltwater.dry(level, p);
		}
		for (int i = 0; i < 2 && eighths - i * 8 > 0; i++) {
			BlockPos p = new BlockPos(x, g + i, z);
			int depth = Math.min(8, eighths - i * 8);
			BlockState s = level.getBlockState(p);
			if (s.is(ModBlocks.FLOODWATER) && s.getValue(FloodwaterBlock.DEPTH) == depth) continue;
			if (!Meltwater.floodable(level, x, g + i, z)) return;
			Meltwater.raise(level, p, depth);
		}
	}

	/** The sea is gone. Whatever it left in this chunk dries up. */
	private static void recede(ServerLevel level, LevelChunk chunk) {
		int sea = level.getSeaLevel();
		for (int i = 0; i < 256; i++) {
			int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4), g = bed(level, chunk, x, z);
			if (g >= sea && g <= sea + 1) fill(level, x, g, z, 0);
		}
		chunk.removeAttached(SURGED);
	}
}
