package dev.livingseasons.world;

import com.mojang.serialization.Codec;
import dev.livingseasons.LivingSeasons;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Food went bad in the versions before 3.0.0, and every piece carried a date. The game throws away items with a note it does
 * not know, so the date still has a name here. It is taken off wherever somebody comes across it, and old food stacks with new.
 * Living Furniture finds {@link #now} and {@link #life} by name. Do not rename them.
 */
public class Spoilage {
	public static volatile long now;
	public static final DataComponentType<Long> SPOILS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LivingSeasons.id("spoils"),
		DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());

	public static void init() {
		BuiltInRegistries.ITEM.addAlias(LivingSeasons.id("spoiled_food"), Identifier.withDefaultNamespace("rotten_flesh"));
	}

	/** No food spoils. */
	public static long life(ItemStack s) {
		return 0;
	}

	static void tick(ServerPlayer p) {
		// Changing what is in the hand would interrupt a meal.
		if (p.tickCount % 20 != 0 || p.isUsingItem()) return;
		settle(p.getInventory());
		var menu = p.containerMenu;
		if (menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu)
			for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) undate(s.getItem(), s.container);
	}

	/** Takes the dates off everything in there. */
	public static void settle(Container c) {
		for (int i = 0; i < c.getContainerSize(); i++) undate(c.getItem(i), c);
	}

	private static void undate(ItemStack s, Container in) {
		if (!s.has(SPOILS)) return;
		s.remove(SPOILS);
		in.setChanged();
	}
}
