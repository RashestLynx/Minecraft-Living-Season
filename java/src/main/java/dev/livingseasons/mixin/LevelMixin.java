package dev.livingseasons.mixin;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Seasonal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In jungles and savannas it rains when their own weather says so, and not when it rains elsewhere. */
@Mixin(Level.class)
public class LevelMixin {
	@Inject(method = "precipitationAt", at = @At("HEAD"), cancellable = true)
	private void livingSeasons$downpour(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
		Level level = (Level) (Object) this;
		if (SeasonClock.current.downpour() < 0 || level.dimension() != Level.OVERWORLD || !Seasonal.tropic(level.getBiome(pos).value())) return;
		boolean wet = SeasonClock.current.downpour() > 0 && level.canSeeSky(pos) && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() <= pos.getY();
		cir.setReturnValue(wet ? Biome.Precipitation.RAIN : Biome.Precipitation.NONE);
	}
}
