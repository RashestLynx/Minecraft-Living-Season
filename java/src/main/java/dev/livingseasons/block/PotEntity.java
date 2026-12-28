package dev.livingseasons.block;

import dev.livingseasons.world.Spoilage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** The 27 slots inside a storage pot. */
public class PotEntity extends RandomizableContainerBlockEntity {
	private NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
	private final ContainerOpenersCounter openers = new ContainerOpenersCounter() {
		@Override
		protected void onOpen(Level level, BlockPos pos, BlockState s) {
			lid(s, true);
		}

		@Override
		protected void onClose(Level level, BlockPos pos, BlockState s) {
			lid(s, false);
		}

		@Override
		protected void openerCountChanged(Level level, BlockPos pos, BlockState s, int was, int is) {
		}

		@Override
		public boolean isOwnContainer(Player p) {
			return p.containerMenu instanceof ChestMenu m && m.getContainer() == PotEntity.this;
		}
	};

	public PotEntity(BlockPos pos, BlockState s) {
		super(ModBlocks.POTS, pos, s);
	}

	private void lid(BlockState s, boolean open) {
		if (s.getBlock() instanceof PotBlock b) b.setOpen(level, worldPosition, s, open);
		level.playSound(null, worldPosition, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 0.7F, open ? 1 : 0.8F);
	}

	/** What falls out has been kept cold until now. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState s) {
		Spoilage.settle(this);
		super.preRemoveSideEffects(pos, s);
	}

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		if (!trySaveLootTable(out)) ContainerHelper.saveAllItems(out, items);
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
		if (!tryLoadLootTable(in)) ContainerHelper.loadAllItems(in, items);
	}

	@Override
	public int getContainerSize() {
		return 27;
	}

	@Override
	protected NonNullList<ItemStack> getItems() {
		return items;
	}

	@Override
	protected void setItems(NonNullList<ItemStack> all) {
		items = all;
	}

	@Override
	protected Component getDefaultName() {
		return getBlockState().getBlock().getName();
	}

	@Override
	protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
		return ChestMenu.threeRows(id, inventory, this);
	}

	@Override
	public void startOpen(ContainerUser u) {
		if (!remove && !u.getLivingEntity().isSpectator()) openers.incrementOpeners(u.getLivingEntity(), level, worldPosition, getBlockState(), u.getContainerInteractionRange());
	}

	@Override
	public void stopOpen(ContainerUser u) {
		if (!remove && !u.getLivingEntity().isSpectator()) openers.decrementOpeners(u.getLivingEntity(), level, worldPosition, getBlockState());
	}

	void recheckOpen() {
		if (!remove) openers.recheckOpeners(level, worldPosition, getBlockState());
	}
}
