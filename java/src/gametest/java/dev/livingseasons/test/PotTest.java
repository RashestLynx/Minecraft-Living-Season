package dev.livingseasons.test;

import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.world.Links;
import dev.livingseasons.world.Spoilage;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The storage pot, pots from older worlds, and the warmth other mods report. */
public class PotTest {
	private static void check(GameTestHelper h, boolean ok, String claim, Object seen) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim + "  (" + seen + ")");
		h.assertTrue(ok, Component.literal(claim + ": " + seen));
	}

	@GameTest
	public void theStoragePot(GameTestHelper h) {
		long real = Spoilage.now, DAY = Spoilage.DAY;
		try {
			var level = h.getLevel();
			var player = h.makeMockPlayer(GameType.SURVIVAL);
			BlockPos at = h.absolutePos(new BlockPos(1, 2, 1));
			level.setBlockAndUpdate(at, ModBlocks.STORAGE_POT.defaultBlockState());
			Container c = (Container) level.getBlockEntity(at);
			Spoilage.now = 5000;
			c.setItem(0, new ItemStack(Items.BREAD, 5));
			var menu = ChestMenu.threeRows(1, player.getInventory(), c);
			check(h, level.getBlockState(at).getValue(BlockStateProperties.OPEN), "a pot opens", level.getBlockState(at));
			Spoilage.check(player.getInventory(), Spoilage.opened(menu));
			menu.removed(player);
			check(h, !level.getBlockState(at).getValue(BlockStateProperties.OPEN), "and shuts", level.getBlockState(at));
			Spoilage.now += 12 * DAY;
			// Saved by an older version: under the name of the fridges.
			var tag = level.getBlockEntity(at).saveWithFullMetadata(level.registryAccess());
			check(h, tag.getStringOr("id", "").equals("living_seasons:storage_pot"), "it has a name of its own", tag.getStringOr("id", ""));
			tag.putString("id", "living_seasons:cold_box");
			BlockEntity old = BlockEntity.loadStatic(at, level.getBlockState(at), tag, level.registryAccess());
			check(h, old != null && ((Container) old).countItem(Items.BREAD) == 5, "a pot of an older world keeps what is in it", old);
			level.setBlockEntity(old);
			menu = ChestMenu.threeRows(2, player.getInventory(), (Container) old);
			Spoilage.check(player.getInventory(), Spoilage.opened(menu));
			long left = ((Container) old).getItem(0).getOrDefault(Spoilage.SPOILS, 0L) - Spoilage.now;
			check(h, Math.abs(left - 6 * DAY) < 5, "twelve days in a pot count as four", left / (double) DAY);
			menu.removed(player);
		} finally {
			Spoilage.now = real;
		}
		h.succeed();
	}

	@GameTest(maxTicks = 100)
	public void warmthFromAHeater(GameTestHelper h) {
		var level = h.getLevel();
		BlockPos at = h.absolutePos(new BlockPos(2, 2, 2));
		level.setBlockAndUpdate(at.above(3), Blocks.GLASS.defaultBlockState());
		double x = at.getX() + 0.5, y = at.getY(), z = at.getZ() + 0.5;
		Links.glow(level, at, false);
		check(h, Links.warms(level, x + 8, y, z, true) && !Links.warms(level, x + 9.5, y, z, true) && !Links.warms(level, x + 6, y, z, false) && Links.warms(level, x + 3, y, z, false), "a heater warms eight blocks around it indoors, three for somebody outside", "");
		check(h, Links.warms(level, x, y + 4, z, true) && !Links.warms(level, x, y + 6, z, true), "the floor above as well", "");
		Links.glow(level, at, true);
		check(h, Links.warms(level, x - 14, y, z, true) && !Links.warms(level, x - 15.5, y, z, true) && Links.warms(level, x, y + 6, z, true), "a pair reaches 14 blocks and two floors", "");
		h.runAfterDelay(40, () -> {
			check(h, !Links.warms(level, x, y, z, true), "and none once it is out", "");
			h.succeed();
		});
	}
}
