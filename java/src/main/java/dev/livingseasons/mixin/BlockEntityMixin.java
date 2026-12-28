package dev.livingseasons.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A storage pot of ours from before version 3.0.0 is a barrel now, with everything that was in it. */
@Mixin(BlockEntity.class)
public class BlockEntityMixin {
	@Inject(method = "loadStatic", at = @At("HEAD"))
	private static void livingSeasons$pot(BlockPos pos, BlockState s, CompoundTag tag, HolderLookup.Provider registries, CallbackInfoReturnable<BlockEntity> cir) {
		if (!s.is(Blocks.BARREL)) return;
		String id = tag.getStringOr("id", "");
		// Pots were saved under the same name as fridges once.
		if (id.equals("living_seasons:storage_pot") || id.equals("living_seasons:cold_box")) tag.putString("id", "minecraft:barrel");
	}
}
