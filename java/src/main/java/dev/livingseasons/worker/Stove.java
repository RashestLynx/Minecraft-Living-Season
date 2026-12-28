package dev.livingseasons.worker;

import dev.livingseasons.LivingSeasons;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

/** The stove of Living Furniture, as far as a cook has to know it. Without that mod there is none, and a cook has nothing to do. */
record Stove(BlockEntity block) {
	private static MethodHandle isOpen, cooks, burns, shopping, fuel;

	static {
		if (FabricLoader.getInstance().isModLoaded("living_furniture")) try {
			Class<?> c = Class.forName("dev.livingfurniture.block.StoveEntity");
			var look = MethodHandles.publicLookup();
			isOpen = look.findVirtual(c, "isOpen", MethodType.methodType(boolean.class));
			cooks = look.findVirtual(c, "cooks", MethodType.methodType(boolean.class, ServerLevel.class));
			burns = look.findVirtual(c, "burns", MethodType.methodType(boolean.class));
			shopping = look.findVirtual(c, "shopping", MethodType.methodType(Map.class, ServerLevel.class, Container.class));
			fuel = look.findStatic(c, "fuel", MethodType.methodType(int.class, ItemStack.class));
		} catch (ReflectiveOperationException e) {
			fuel = null;
			LivingSeasons.LOG.warn("Cooks do not know the stove of this version of Living Furniture", e);
		}
	}

	private static String kind(BlockEntity e) {
		return String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(e.getType()));
	}

	static boolean is(BlockEntity e) {
		return fuel != null && kind(e).equals("living_furniture:stove");
	}

	/** The furniture with room inside, but no trash cans. */
	static boolean holds(BlockEntity e) {
		return kind(e).equals("living_furniture:storage") && !BuiltInRegistries.BLOCK.getKey(e.getBlockState().getBlock()).getPath().contains("trash");
	}

	Container inside() {
		return (Container) block;
	}

	boolean isOpen() {
		return (boolean) call(isOpen, block);
	}

	boolean cooks(ServerLevel level) {
		return (boolean) call(cooks, block, level);
	}

	boolean burns() {
		return (boolean) call(burns, block);
	}

	/** What to take from there for the next dish. */
	@SuppressWarnings("unchecked")
	Map<Item, Integer> shopping(ServerLevel level, Container from) {
		return (Map<Item, Integer>) call(shopping, block, level, from);
	}

	/** How many things one piece of this cooks. */
	static int fuel(ItemStack s) {
		return fuel == null ? 0 : (int) call(fuel, s);
	}

	private static Object call(MethodHandle what, Object... with) {
		try {
			return what.invokeWithArguments(with);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}
}
