package dev.livingseasons.world;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.core.SeasonClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lightning looks for the highest thing around. On a hilltop, or out on the water, that may be you. */
public class Exposed {
	/** Ticks between the hair standing on end and the bolt, long enough to run or crouch. */
	private static final int WARNING = 70;
	/** On the average, one in this many ticks out there. */
	private static final int ONCE = 2400;
	private static final int AROUND = 24, HIGHER = 5;
	private static final Map<UUID, Integer> CHARGED = new HashMap<>();

	public static void clear() {
		CHARGED.clear();
	}

	/** Is this the highest spot for a long way around, or open water? A roof, or crouching down, is safe. */
	public static boolean is(ServerLevel level, ServerPlayer p) {
		BlockPos at = p.blockPosition();
		if (p.isCreative() || p.isSpectator() || p.isShiftKeyDown() || level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) > p.getEyeY() || Seasonal.rain(level, at) < 0.3F) return false;
		int lower = 0, wet = 0, seen = 0;
		for (int i = 0; i < 16; i++) {
			double a = i * Math.PI / 8, r = i % 2 == 0 ? AROUND : AROUND / 2.0;
			int x = at.getX() + (int) (Math.cos(a) * r), z = at.getZ() + (int) (Math.sin(a) * r);
			if (SnowPhysics.chunk(level, x, z) == null) continue;
			seen++;
			int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			if (g <= at.getY() - HIGHER) lower++;
			if (g <= at.getY() + 1 && !level.getFluidState(new BlockPos(x, g - 1, z)).isEmpty()) wet++;
		}
		boolean afloat = p.isInWater() || p.getVehicle() != null && p.getVehicle().isInWater() || p.getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat;
		return seen >= 12 && (lower >= seen - 1 || afloat && wet >= seen - 2);
	}

	static void tick(ServerLevel level) {
		// The harmless storm of a test or a command has no thunder.
		boolean storm = SeasonConfig.INSTANCE.thunder && level.getLevelData().isRaining() && level.getLevelData().isThundering() && SeasonClock.current.hurricane() < 0.9F;
		if (!storm) {
			CHARGED.clear();
			return;
		}
		for (ServerPlayer p : level.players()) {
			Integer left = CHARGED.get(p.getUUID());
			if (left == null) {
				if (level.random.nextInt(ONCE / 20) == 0 && p.tickCount % 20 == 0 && is(level, p)) charge(level, p);
				continue;
			}
			if (left % 6 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getEyeY() + 0.3, p.getZ(), 6, 0.3, 0.3, 0.3, 0.05);
			if (left > 0) {
				CHARGED.put(p.getUUID(), left - 1);
				continue;
			}
			CHARGED.remove(p.getUUID());
			// Whoever got down in time only gets a fright.
			boolean hit = is(level, p);
			double a = level.random.nextDouble() * Math.PI * 2, r = hit ? 0 : 9 + level.random.nextInt(5);
			SeasonEngine.strike(level, (int) Math.floor(p.getX() + Math.cos(a) * r), (int) Math.floor(p.getZ() + Math.sin(a) * r), !hit);
		}
	}

	public static void charge(ServerLevel level, ServerPlayer p) {
		CHARGED.put(p.getUUID(), WARNING);
		p.displayClientMessage(Component.translatable("living_seasons.thunder.warning"), true);
		level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.WEATHER, 0.25F, 2);
	}
}
