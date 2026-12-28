package dev.livingseasons.test;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Links;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.Spoilage;
import dev.livingseasons.world.Winter;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Next to Living Furniture, Living Weapons and the Deer Mod, if they are there. Without them these have nothing to say. */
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

	/** Nothing goes bad here, so a fridge is a place to keep things. What comes out has no date on it. */
	@GameTest
	public void fridgesHoldFood(GameTestHelper h) {
		if (without(h, "living_furniture")) return;
		var level = h.getLevel();
		var player = h.makeMockPlayer(GameType.SURVIVAL);
		int n = 0;
		for (String id : new String[]{"fridge", "freezer"}) {
			BlockPos at = h.absolutePos(new BlockPos(1, 2, 1 + 4 * n++));
			level.setBlockAndUpdate(at, named(id).defaultBlockState());
			Container c = (Container) level.getBlockEntity(at);
			ItemStack old = new ItemStack(Items.BREAD, 5);
			old.set(Spoilage.SPOILS, 77L);
			c.setItem(0, old);
			ChestMenu.threeRows(1, player.getInventory(), c).removed(player);
			level.destroyBlock(at, true);
			var bread = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(1.9)).stream().map(e -> e.getItem()).filter(s -> s.is(Items.BREAD)).findFirst().orElse(ItemStack.EMPTY);
			check(h, bread.getCount() == 5 && !bread.has(Spoilage.SPOILS), "a " + id + " gives its bread back", bread);
		}
		h.succeed();
	}

	@GameTest
	public void deerMindTheSeasons(GameTestHelper h) {
		if (without(h, "deermod")) return;
		double was = SeasonClock.current.year();
		int[] gone = new int[2];
		try {
			SeasonEngine.setYear(3.5);
			int n = 0;
			for (String id : new String[]{"deer", "reindeer"}) {
				var type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.fromNamespaceAndPath("deermod", id));
				var mob = (Mob) type.create(h.getLevel(), EntitySpawnReason.NATURAL);
				for (int i = 0; i < 400; i++) if (Winter.gone(mob, h.getLevel(), EntitySpawnReason.NATURAL)) gone[n]++;
				n++;
			}
		} finally {
			SeasonEngine.setYear(was);
		}
		check(h, gone[0] > 240 && gone[0] < 360, "three in four deer stay away in winter", gone[0]);
		check(h, gone[1] == 0, "reindeer do not mind", gone[1]);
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

	/** Seasons and weather only. Everything else comes from the mod it belongs to. */
	@GameTest
	public void oneOfEach(GameTestHelper h) {
		var loader = FabricLoader.getInstance();
		boolean weapons = loader.isModLoaded("living_weapons"), furniture = loader.isModLoaded("living_furniture");
		for (String id : new String[]{"phone", "quern", "drying_rack", "flint_axe", "bronze_axe", "hide", "farmer_egg"}) check(h, !BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)), "gone: " + id, "");
		for (String id : new String[]{"steel_ingot", "battery", "nuclear_reactor", "arc_furnace", "tin_ore", "bronze_ingot"}) check(h, BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)) == weapons, "comes with the weapons: " + id, weapons);
		for (String id : new String[]{"fridge", "freezer", "heater"}) check(h, BuiltInRegistries.ITEM.containsKey(LivingSeasons.id(id)) == furniture, "comes with the furniture: " + id, furniture);
		check(h, BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.fromNamespaceAndPath("deermod", "deer")) == loader.isModLoaded("deermod"), "deer come with the Deer Mod", "");
		h.succeed();
	}
}
