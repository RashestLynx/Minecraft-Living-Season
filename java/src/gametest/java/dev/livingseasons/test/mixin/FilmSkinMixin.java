package dev.livingseasons.test.mixin;

import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** Everybody gets the wide default skin, which the film's resources replace. */
@Mixin(DefaultPlayerSkin.class)
public class FilmSkinMixin {
	@Shadow @Final private static PlayerSkin[] DEFAULT_SKINS;

	@Inject(method = "get(Ljava/util/UUID;)Lnet/minecraft/world/entity/player/PlayerSkin;", at = @At("HEAD"), cancellable = true)
	private static void star(UUID id, CallbackInfoReturnable<PlayerSkin> cir) {
		cir.setReturnValue(DEFAULT_SKINS[15]);
	}
}
