package dev.livingseasons.mixin;

import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Seasonal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Rain turns to snow when it is winter at this height, and in a snow shower, but not in an ice storm. Jungles and savannas have a weather of their own. */
@Mixin(Biome.class)
public class BiomeMixin {
	@Inject(method = "getPrecipitationAt", at = @At("RETURN"), cancellable = true)
	private void livingSeasons$snow(BlockPos pos, int seaLevel, CallbackInfoReturnable<Biome.Precipitation> cir) {
		Biome biome = (Biome) (Object) this;
		SeasonClock clock = SeasonClock.current;
		if (Seasonal.tropic(biome)) cir.setReturnValue(clock.downpour() > 0 ? Biome.Precipitation.RAIN : Biome.Precipitation.NONE);
		else if (cir.getReturnValue() == Biome.Precipitation.RAIN && !clock.ice() && Seasonal.is(biome) && (clock.freezing(pos.getY()) || clock.flurry()))
			cir.setReturnValue(Biome.Precipitation.SNOW);
	}
}
