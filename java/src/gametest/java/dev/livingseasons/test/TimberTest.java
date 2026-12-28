package dev.livingseasons.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Trees come down in one piece. */
public class TimberTest {
	private final List<String> wrong = new ArrayList<>();

	private void check(boolean ok, String claim, Object seen) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim + "  (" + seen + ")");
		if (!ok) wrong.add(claim);
	}

	private void done(GameTestHelper helper) {
		String all = wrong.toString();
		wrong.clear();
		if (all.equals("[]")) helper.succeed();
		else helper.fail(Component.literal(all));
	}

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.setGameMode(GameType.SURVIVAL);
		return p;
	}

	private static void tree(ServerLevel l, BlockPos at, int high, Block log, Block leaf) {
		l.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
		for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, high - 2, -2), at.offset(2, high, 2))) l.setBlockAndUpdate(q, leaf.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
		for (int y = 0; y < high; y++) l.setBlockAndUpdate(at.above(y), log.defaultBlockState());
	}

	private static int logs(ServerLevel l, BlockPos at, Block log) {
		int n = 0;
		for (BlockPos q : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 12, 3))) if (l.getBlockState(q).is(log)) n++;
		return n;
	}

	private static void chop(ServerLevel l, ServerPlayer p, BlockPos at) {
		p.gameMode.destroyBlock(at);
	}

	@GameTest(maxTicks = 200)
	public void treesFallInOnePiece(GameTestHelper helper) {
		ServerLevel l = helper.getLevel();
		ServerPlayer p = player(helper);
		BlockPos o = helper.absolutePos(new BlockPos(1, 60, 1));
		p.teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 2.5);
		p.setNoGravity(true);
		ItemStack axe = new ItemStack(Items.IRON_AXE);
		p.setItemInHand(InteractionHand.MAIN_HAND, axe);
		AABB around = new AABB(o).inflate(14);
		tree(l, o, 6, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
		p.setShiftKeyDown(true);
		chop(l, p, o);
		check(logs(l, o, Blocks.OAK_LOG) == 5, "sneaking takes one block", logs(l, o, Blocks.OAK_LOG));
		p.setShiftKeyDown(false);
		chop(l, p, o.above(3));
		check(logs(l, o, Blocks.OAK_LOG) == 4, "so does cutting higher up", logs(l, o, Blocks.OAK_LOG));
		tree(l, o, 6, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
		l.getEntitiesOfClass(ItemEntity.class, around).forEach(ItemEntity::discard);
		int worn = axe.getDamageValue();
		chop(l, p, o);
		int wood = l.getEntitiesOfClass(ItemEntity.class, around).stream().filter(e -> e.getItem().is(Items.OAK_LOG)).mapToInt(e -> e.getItem().getCount()).sum();
		check(logs(l, o, Blocks.OAK_LOG) == 0 && wood == 6 && axe.getDamageValue() - worn == 6, "cutting the foot brings it all down and drops all the wood", wood + " wood, axe wears " + (axe.getDamageValue() - worn));
		// Four trunks: it stands until the last is through.
		BlockPos b = o.offset(0, 25, 0);
		for (int i = 0; i < 4; i++) for (int y = 0; y < 8; y++) l.setBlockAndUpdate(b.offset(i & 1, y, i >> 1), Blocks.DARK_OAK_LOG.defaultBlockState());
		p.teleportTo(b.getX() + 0.5, b.getY(), b.getZ() + 2.5);
		int[] stands = new int[4];
		for (int i = 0; i < 4; i++) {
			chop(l, p, b.offset(i & 1, 0, i >> 1));
			stands[i] = logs(l, b, Blocks.DARK_OAK_LOG);
		}
		check(stands[2] == 29 && stands[3] == 0, "a big one falls once all four trunks are cut", Arrays.toString(stands));
		// A post with planks on it is a house.
		BlockPos h = b.offset(0, 25, 0);
		for (int y = 0; y < 4; y++) l.setBlockAndUpdate(h.above(y), Blocks.OAK_LOG.defaultBlockState());
		l.setBlockAndUpdate(h.offset(1, 2, 0), Blocks.OAK_PLANKS.defaultBlockState());
		p.teleportTo(h.getX() + 0.5, h.getY(), h.getZ() + 2.5);
		chop(l, p, h);
		check(logs(l, h, Blocks.OAK_LOG) == 3, "the post of a house stays", logs(l, h, Blocks.OAK_LOG));
		BlockPos c = h.offset(0, 25, 0);
		for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) l.setBlockAndUpdate(c.offset(x, y, 0), Blocks.SPRUCE_LOG.defaultBlockState());
		p.teleportTo(c.getX() + 0.5, c.getY(), c.getZ() + 2.5);
		chop(l, p, c.offset(1, 0, 0));
		check(logs(l, c, Blocks.SPRUCE_LOG) == 15, "a wall of logs stays", logs(l, c, Blocks.SPRUCE_LOG));
		helper.runAfterDelay(120, () -> {
			int leaves = 0;
			for (BlockPos q : BlockPos.betweenClosed(o.offset(-3, 0, -3), o.offset(3, 12, 3))) if (l.getBlockState(q).is(Blocks.OAK_LEAVES)) leaves++;
			check(leaves == 0, "and its leaves come down after it", leaves);
			done(helper);
		});
	}
}
