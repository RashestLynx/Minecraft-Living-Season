package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.core.Season;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.Spoilage;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Food goes bad, ice keeps it, nobody sows in winter, and a new world starts in a green spring. */
public class FoodTest {
	private static final long DAY = Spoilage.DAY;
	private final List<String> wrong = new ArrayList<>();

	private void check(boolean ok, String claim, Object seen) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim + "  (" + seen + ")");
		if (!ok) wrong.add(claim);
	}

	private void done(GameTestHelper helper) {
		String all = wrong.toString();
		// The tests share one of these.
		wrong.clear();
		if (all.equals("[]")) helper.succeed();
		else helper.fail(Component.literal(all));
	}

	private static int count(Container c, Item i) {
		return c.countItem(i);
	}

	@GameTest
	public void foodSpoils(GameTestHelper helper) {
		long real = Spoilage.now;
		try {
			Spoilage.now = 1000;
			SimpleContainer bag = new SimpleContainer(9);
			bag.setItem(0, new ItemStack(Items.BEEF, 10));
			bag.setItem(1, new ItemStack(Items.WHEAT, 10));
			bag.setItem(2, new ItemStack(Items.HONEY_BOTTLE, 3));
			bag.setItem(3, new ItemStack(Items.CARROT, 60));
			Spoilage.check(bag, List.of());
			check(Objects.equals(bag.getItem(0).get(Spoilage.SPOILS), 1000 + 3 * DAY), "raw meat gets three days", bag.getItem(0).get(Spoilage.SPOILS));
			check(!bag.getItem(1).has(Spoilage.SPOILS) && !bag.getItem(2).has(Spoilage.SPOILS), "wheat and honey keep for good", "no date");
			Spoilage.now += DAY;
			bag.setItem(5, new ItemStack(Items.BEEF, 10));
			bag.setItem(6, new ItemStack(Items.CARROT, 10));
			Spoilage.check(bag, List.of());
			check(bag.getItem(0).getCount() == 20 && bag.getItem(5).isEmpty() && bag.getItem(0).get(Spoilage.SPOILS) == 1000 + 3 * DAY + DAY / 2, "new meat joins the old stack at the average date", bag.getItem(0));
			check(bag.getItem(3).getCount() == 64 && bag.getItem(6).getCount() == 6, "a full stack leaves the rest", bag.getItem(3).getCount() + " + " + bag.getItem(6).getCount());
			Spoilage.now += 2 * DAY + DAY / 4;
			check(!Spoilage.check(bag, List.of()) && count(bag, Items.BEEF) == 20, "still good just before its date", count(bag, Items.BEEF));
			Spoilage.now += DAY / 2;
			check(Spoilage.check(bag, List.of()) && count(bag, Items.BEEF) == 0 && count(bag, Spoilage.SPOILED) == 20 && count(bag, Items.CARROT) == 70, "then it spoils, and the carrots do not", count(bag, Spoilage.SPOILED) + " spoiled");
			SeasonConfig.INSTANCE.foodSpoils = false;
			Spoilage.check(bag, List.of());
			check(!bag.getItem(3).has(Spoilage.SPOILS), "switched off, food has no date", bag.getItem(3));
			SeasonConfig.INSTANCE.foodSpoils = true;

			var level = helper.getLevel();
			CraftingInput in = CraftingInput.of(3, 1, List.of(new ItemStack(Spoilage.SPOILED), new ItemStack(Spoilage.SPOILED), new ItemStack(Spoilage.SPOILED)));
			ItemStack out = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, in, level).map(r -> r.value().assemble(in, level.registryAccess())).orElse(ItemStack.EMPTY);
			check(out.is(Items.BONE_MEAL), "spoiled food makes bone meal", out);
			int ill = 0, odd = 0, meals = 600;
			var eater = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
			for (int i = 0; i < meals; i++) {
				eater.removeAllEffects();
				ItemStack rest = new ItemStack(Spoilage.SPOILED, 2).finishUsingItem(level, eater);
				boolean sick = eater.hasEffect(net.minecraft.world.effect.MobEffects.POISON);
				if (sick) ill++;
				if (sick != eater.hasEffect(net.minecraft.world.effect.MobEffects.NAUSEA) || rest.getCount() != 1) odd++;
			}
			check(ill > meals * 0.4 && ill < meals * 0.6 && odd == 0, "about half of all spoiled meals give food poisoning", ill + " of " + meals + ", " + odd + " odd");
			eater.removeAllEffects();
			for (int i = 0; i < 100; i++) new ItemStack(Items.BREAD).finishUsingItem(level, eater);
			check(eater.getActiveEffects().isEmpty(), "good bread is safe", eater.getActiveEffects());
		} finally {
			Spoilage.now = real;
			SeasonConfig.INSTANCE.foodSpoils = true;
		}
		done(helper);
	}

	@GameTest
	public void iceKeepsFood(GameTestHelper helper) {
		long real = Spoilage.now;
		try {
			Spoilage.now = 5000;
			var level = helper.getLevel();
			var player = helper.makeMockPlayer(GameType.SURVIVAL);
			// A double chest with ice under one half, and a plain one.
			BlockPos a = helper.absolutePos(new BlockPos(1, 2, 1)), b = a.east(), plain = a.offset(0, 0, 4);
			for (BlockPos p : List.of(a, b, plain)) for (int dy = -1; dy <= 1; dy++) level.setBlockAndUpdate(p.above(dy), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(b.below(), Blocks.PACKED_ICE.defaultBlockState());
			var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
			level.setBlock(a, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 2);
			level.setBlock(b, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2);
			level.setBlock(plain, chest, 2);
			Map<String, long[]> left = new HashMap<>();
			for (BlockPos p : List.of(a, plain)) {
				Spoilage.now = 5000;
				Container c = ChestBlock.getContainer((ChestBlock) Blocks.CHEST, level.getBlockState(p), level, p, true);
				int rows = c.getContainerSize() / 9;
				var menu = rows == 6 ? ChestMenu.sixRows(1, player.getInventory(), c) : ChestMenu.threeRows(1, player.getInventory(), c);
				Set<Container> open = Spoilage.opened(menu);
				check(open.size() == 1 && open.contains(c), "the open chest is found", rows + " rows");
				c.setItem(0, new ItemStack(Items.BREAD, 5));
				c.setItem(c.getContainerSize() - 1, new ItemStack(Items.CARROT, 5));
				Spoilage.check(player.getInventory(), open);
				Spoilage.now += 12 * DAY;
				Spoilage.check(player.getInventory(), open);
				left.put(rows + "", new long[]{count(c, Items.BREAD), count(c, Items.CARROT), c.getItem(c.getContainerSize() - 1).getOrDefault(Spoilage.SPOILS, 0L) - Spoilage.now});
			}
			long[] ice = left.get("6"), warm = left.get("3");
			check(ice != null && ice[0] == 5 && Math.abs(ice[2] - 18 * DAY) < 5, "twelve days on ice count as two", Arrays.toString(ice));
			check(warm != null && warm[0] == 0 && warm[1] == 5 && warm[2] == 8 * DAY, "in a plain chest they count as twelve", Arrays.toString(warm));
		} finally {
			Spoilage.now = real;
		}
		done(helper);
	}

	@GameTest
	public void noSowingInWinterAndSpringStart(GameTestHelper helper) {
		SeasonClock real = SeasonClock.current;
		try {
			var level = helper.getLevel();
			SeasonClock first = new SeasonClock(new SeasonConfig().startYear, 0, 1, 0, false);
			check(first.season() == Season.values()[0] && !first.dormant(64) && first.leafTurn(64) == 0 && !first.freezing(64), "a new world starts in a green spring", first.date());
			boolean green = true;
			for (int y = 60; y < 320; y++) green &= first.leafTurn(y) < 1e-6 && !first.dormant(y) && !first.freezing(y);
			check(green, "and it is green all the way up the mountains", green);
			var player = helper.makeMockPlayer(GameType.SURVIVAL);
			BlockPos field = helper.absolutePos(new BlockPos(1, 1, 1)), stone = field.east();
			level.setBlockAndUpdate(field, Blocks.FARMLAND.defaultBlockState());
			level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
			for (Item seed : List.of(Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS, Items.BONE_MEAL)) {
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(seed));
				for (double y : new double[]{3.4, 0.45}) {
					SeasonClock.current = new SeasonClock(y, 0, 1, 0, false);
					var got = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(field), Direction.UP, field, false));
					check((got == InteractionResult.FAIL) == (y > 3), seed + (y > 3 ? " will not go in the ground in winter" : " will in spring"), got);
				}
			}
			SeasonClock.current = new SeasonClock(3.4, 0, 1, 0, false);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT));
			var got = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(stone), Direction.UP, stone, false));
			check(got == InteractionResult.PASS, "a carrot can still be eaten in winter", got);
		} finally {
			SeasonClock.current = real;
		}
		done(helper);
	}
}
