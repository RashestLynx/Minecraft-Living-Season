package dev.livingseasons.mixin;

import dev.livingseasons.block.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Storage pots were saved under the same name as fridges once. Those are in Living Furniture now, and the pots have a name of their own. */
@Mixin(BlockEntity.class)
public class BlockEntityMixin {
	@Inject(method = "loadStatic", at = @At("HEAD"))
	private static void livingSeasons$pot(BlockPos pos, BlockState s, CompoundTag tag, HolderLookup.Provider registries, CallbackInfoReturnable<BlockEntity> cir) {
		if (s.is(ModBlocks.STORAGE_POT) && tag.getStringOr("id", "").equals("living_seasons:cold_box")) tag.putString("id", "living_seasons:storage_pot");
	}
}
