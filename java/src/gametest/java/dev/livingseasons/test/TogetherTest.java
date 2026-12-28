package dev.livingseasons.test;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.world.Links;
import dev.livingseasons.world.Spoilage;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Next to Living Furniture and Living Weapons, if they are there. Without them these have nothing to say. */
public class TogetherTest {
	private static void check(GameTestHelper h, boolean ok, String claim, Object seen) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim + "  (" + seen + ")");
		h.assertTrue(ok, Component.literal(claim + ": " + seen));
	}

	private static boolean without(GameTestHelper h, String mod) {
		if (FabricLoader.getInstance().isModLoaded(mod)) return false;
		System.out.println("[claim skip] " + mod + " is not installed");
		h.succeed();
		return true;
	}

	private static Block named(String id) {
		return BuiltInRegistries.BLOCK.getValue(LivingSeasons.id(id));
	}

	@GameTest
	public void fridgeAndFreezerKeepFood(GameTestHelper h) {
		if (without(h, "living_furniture")) return;
		long real = Spoilage.now, DAY = Spoilage.DAY;
		try {
			var level = h.getLevel();
			var player = h.makeMockPlayer(GameType.SURVIVAL);
			int n = 0;
			for (String id : new String[]{"fridge", "freezer"}) {
				BlockPos at = h.absolutePos(new BlockPos(1, 2, 1 + 4 * n++));
				level.setBlockAndUpdate(at, named(id).defaultBlockState());
				Container c = (Container) level.getBlockEntity(at);
				Spoilage.now = 5000;
				c.setItem(0, new ItemStack(Items.BREAD, 5));
				var menu = ChestMenu.threeRows(1, player.getInventory(), c);
				Spoilage.check(player.getInventory(), Spoilage.opened(menu));
				menu.removed(player);
				Spoilage.now += 60 * DAY;
				// Broken: what falls out was kept cold until now.
				level.destroyBlock(at, true);
				long left = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(1.9)).stream().map(e -> e.getItem()).filter(s -> s.is(Items.BREAD))
					.mapToLong(s -> s.getOrDefault(Spoilage.SPOILS, 0L) - Spoilage.now).findFirst().orElse(-1);
				long want = 10 * DAY - 60 * DAY / (n == 1 ? 12 : 30);
				check(h, Math.abs(left - want) < 5, "sixty days in a " + id, left / (double) DAY + " days left");
			}
		} finally {
			Spoilage.now = real;
		}
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aHeaterWarms(GameTestHelper h) {
		if (without(h, "living_furniture")) return;
		var level = h.getLevel();
		var player = h.makeMockPlayer(GameType.SURVIVAL);
		BlockPos at = h.absolutePos(new BlockPos(2, 2, 2));
		level.setBlockAndUpdate(at, named("heater").defaultBlockState());
		level.setBlockAndUpdate(at.above(3), Blocks.GLASS.defaultBlockState());
		ItemStack coal = new ItemStack(Items.COAL, 2);
		player.setItemInHand(InteractionHand.MAIN_HAND, coal);
		var hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
		level.getBlockState(at).useItemOn(coal, level, player, InteractionHand.MAIN_HAND, hit);
		check(h, level.getBlockState(at).getValue(BlockStateProperties.LIT), "coal lights it", coal);
		h.runAfterDelay(25, () -> {
			check(h, Links.warms(level, at.getX() + 6, at.getY(), at.getZ() + 0.5, true), "it warms the room for as long as it burns", "");
			level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		});
		h.runAfterDelay(65, () -> {
			check(h, !Links.warms(level, at.getX() + 6, at.getY(), at.getZ() + 0.5, true), "and not after", "");
			h.succeed();
		});
	}

	@GameTest
	public void oneOfEach(GameTestHelper h) {
		boolean weapons = FabricLoader.getInstance().isModLoaded("living_weapons"), furniture = FabricLoader.getInstance().isModLoaded("living_furniture");
		for (String id : new String[]{"tin_ore", "deepslate_tin_ore", "raw_tin", "bronze_ingot", "storage_pot", "phone"}) check(h, BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)), "always there: " + id, "");
		for (String id : new String[]{"steel_ingot", "battery", "glock_17", "nuclear_reactor", "arc_furnace"}) if (!id.equals("glock_17")) check(h, BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)) == weapons, "comes with the weapons: " + id, weapons);
		for (String id : new String[]{"fridge", "freezer", "heater"}) check(h, BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)) == furniture, "comes with the furniture: " + id, furniture);
		var recipes = h.getLevel().getServer().getRecipeManager().getRecipes().stream().map(r -> r.id().identifier().toString()).toList();
		check(h, recipes.contains("living_seasons:phone") == weapons && recipes.contains("living_seasons:phone_from_redstone") != weapons, "one way to make a phone", weapons);
		check(h, recipes.contains("living_seasons:filled_crucible") && recipes.contains("living_seasons:filled_crucible_from_tin_ingot") == weapons, "bronze can be made", weapons);
		h.succeed();
	}
}
