package dev.livingseasons.mixin;

import dev.livingseasons.block.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The skin of ice that freezing rain leaves is what you walk on, and not the ground under it. Whoever sneaks keeps a foothold. */
@Mixin(Entity.class)
public class EntityMixin {
	@Inject(method = "getBlockPosBelowThatAffectsMyMovement", at = @At("RETURN"), cancellable = true)
	private void livingSeasons$slippery(CallbackInfoReturnable<BlockPos> cir) {
		Entity e = (Entity) (Object) this;
		if (!e.onGround() || e.isShiftKeyDown()) return;
		// A path is a little lower than its block, so the ice on it is in the block above.
		BlockPos feet = BlockPos.containing(e.getX(), e.getY() + 0.1, e.getZ());
		if (e.level().getBlockState(feet).is(ModBlocks.GLAZE)) cir.setReturnValue(feet);
	}
}
