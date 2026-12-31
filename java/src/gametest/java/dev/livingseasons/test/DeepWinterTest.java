package dev.livingseasons.test;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.world.DeepWinter;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/** Houses of snow, and holes in the ice. */
public class DeepWinterTest {
	private static void check(GameTestHelper h, boolean ok, String claim) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim);
		if (!ok) h.fail(Component.literal(claim));
	}

	private static BlockPos floor(ServerLevel level, int x) {
		BlockPos o = new BlockPos(x, 220, 9000);
		for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) level.setBlockAndUpdate(o.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
		return o;
	}

	@GameTest(maxTicks = 100)
	public void aHouseOfSnow(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = floor(level, 10200);
		Player p = h.makeMockPlayer(GameType.SURVIVAL);
		p.snapTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5);
		check(h, DeepWinter.fits(level, o), "there is room on flat ground");
		check(h, !DeepWinter.snug(level, p), "not warm out in the open");
		DeepWinter.build(level, o, Direction.SOUTH);
		check(h, DeepWinter.snug(level, p), "warm inside a house of snow");
		check(h, level.getBlockState(o.offset(0, 0, 2)).isAir() && level.getBlockState(o.offset(0, 1, 2)).isAir(), "it has a door");
		check(h, !DeepWinter.fits(level, o), "no second one in the same place");
		for (int y = 0; y < 2; y++) level.setBlockAndUpdate(o.offset(2, y, 0), Blocks.AIR.defaultBlockState());
		check(h, !DeepWinter.snug(level, p), "not warm with two ways out");
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aHoleInTheIce(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		BlockPos o = floor(level, 10300).offset(3, -1, 3);
		level.setBlockAndUpdate(o.below(), Blocks.WATER.defaultBlockState());
		level.setBlockAndUpdate(o, Blocks.ICE.defaultBlockState());
		DeepWinter.chop(level, o, level.getBlockState(o));
		check(h, level.getBlockState(o).is(Blocks.WATER) && DeepWinter.hole(level, o), "a hole to fish through, and it stays open");
		check(h, !DeepWinter.hole(level, o.east()), "only there");
		h.succeed();
	}

	@GameTest
	public void theKit(GameTestHelper h) {
		ServerLevel level = h.getLevel();
		Item kit = level.registryAccess().lookupOrThrow(Registries.ITEM).getValueOrThrow(ResourceKey.create(Registries.ITEM, LivingSeasons.id("snow_shelter")));
		for (Item hide : List.of(Items.RABBIT_HIDE, Items.LEATHER)) {
			ItemStack s = new ItemStack(Items.SNOW_BLOCK), n = ItemStack.EMPTY;
			var in = CraftingInput.of(3, 3, List.of(s, s, s, s, new ItemStack(hide), s, s, n, s));
			var made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, level).map(r -> r.value().assemble(in, level.registryAccess())).orElse(ItemStack.EMPTY);
			check(h, made.is(kit), "7 snow blocks and " + hide + " make the kit: " + made);
		}
		h.succeed();
	}
}
