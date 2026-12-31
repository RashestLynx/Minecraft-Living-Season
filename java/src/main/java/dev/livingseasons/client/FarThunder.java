package dev.livingseasons.client;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Seasonal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Lightning beyond the land you can see. The thunder follows at the speed of sound, so you can count how far away it is. */
public class FarThunder {
	/** Blocks that sound goes in a tick. */
	public static final double SOUND = 343 / 20.0;
	/** The furthest and the closest of them, in blocks. */
	private static final double FAR = 3200, CLOSE = 500;

	private record Clap(long at, double x, double z, float loud, float deep) {
	}

	private static final List<Clap> CLAPS = new ArrayList<>();
	private static ClientLevel in;
	/** For tests: the last bolt, and when its thunder is due. */
	public static long flashed, due;

	static void tick(Minecraft mc, ClientLevel level) {
		if (in != level) {
			in = level;
			CLAPS.clear();
		}
		if (level.dimension() != Level.OVERWORLD) return;
		Vec3 eye = mc.gameRenderer.getMainCamera().position();
		long now = level.getGameTime();
		CLAPS.removeIf(c -> {
			if (c.at > now) return false;
			level.playLocalSound(eye.x + c.x * 24, eye.y + 8, eye.z + c.z * 24, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, c.loud, c.deep, false);
			return true;
		});
		SeasonClock clock = SeasonClock.current;
		// Downpours in the jungle have thunder of their own.
		float near = Seasonal.tropic(level.getBiome(BlockPos.containing(eye)).value()) ? Math.max(0, clock.downpour() - 0.55F) * 1.6F : clock.flashes();
		if (near > 0 && level.random.nextDouble() < 1 / (420 - 270.0 * near)) strike(mc, level, FAR + (CLOSE - FAR) * near * (0.6 + 0.4 * level.random.nextDouble()));
	}

	/** One bolt, this many blocks away. */
	public static void strike(Minecraft mc, ClientLevel level, double blocks) {
		Vec3 eye = mc.gameRenderer.getMainCamera().position();
		double a = level.random.nextDouble() * Math.PI * 2, x = Math.cos(a), z = Math.sin(a), k = Math.clamp((blocks - CLOSE) / (FAR - CLOSE), 0, 1);
		mc.particleEngine.createParticle(LivingSeasons.FAR_BOLT, eye.x, eye.y, eye.z, a, 1 - 0.65 * k, 0);
		if (blocks < 1500) level.setSkyFlashTime(2);
		flashed = level.getGameTime();
		due = flashed + Math.round(blocks / SOUND);
		CLAPS.add(new Clap(due, x, z, (float) (2.2 - 1.75 * k), (float) (0.85 - 0.3 * k + 0.1 * level.random.nextDouble())));
	}
}
