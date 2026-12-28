package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.HeldLightBlock;
import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.world.Links;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.Spoilage;
import dev.livingseasons.world.WorldSettings;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Worlds from before version 3.0.0 lose nothing that can be kept, and what stayed still works. */
public class OldWorldsTest {
	private static void check(GameTestHelper h, boolean ok, String claim, Object seen) {
		System.out.println((ok ? "[claim ok]   " : "[claim FAIL] ") + claim + "  (" + seen + ")");
		h.assertTrue(ok, Component.literal(claim + ": " + seen));
	}

	/** Reads things the way they lie in the files of an old world. */
	@GameTest
	public void potsAndFood(GameTestHelper h) throws Exception {
		var level = h.getLevel();
		BlockPos at = h.absolutePos(new BlockPos(1, 2, 1));
		var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
		CompoundTag block = TagParser.parseCompoundFully("{Name:\"living_seasons:storage_pot\",Properties:{open:\"false\"}}");
		var state = NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK), block);
		check(h, state.is(Blocks.BARREL), "a storage pot is a barrel now", state);
		level.setBlockAndUpdate(at, state);
		for (String id : new String[]{"living_seasons:storage_pot", "living_seasons:cold_box"}) {
			CompoundTag tag = TagParser.parseCompoundFully("{id:\"" + id + "\",x:" + at.getX() + ",y:" + at.getY() + ",z:" + at.getZ() + ",Items:[{Slot:0b,id:\"minecraft:bread\",count:5,components:{\"living_seasons:spoils\":123456L}},{Slot:1b,id:\"living_seasons:spoiled_food\",count:3}]}");
			BlockEntity e = BlockEntity.loadStatic(at, state, tag, level.registryAccess());
			check(h, e instanceof Container c && c.countItem(Items.BREAD) == 5 && c.countItem(Items.ROTTEN_FLESH) == 3, "it keeps what was in it, saved as " + id, e);
			Spoilage.settle((Container) e);
			check(h, ItemStack.isSameItemSameComponents(((Container) e).getItem(0), new ItemStack(Items.BREAD)), "and old bread stacks with new", ((Container) e).getItem(0).getComponentsPatch());
		}
		var pot = ItemStack.CODEC.parse(ops, TagParser.parseCompoundFully("{id:\"living_seasons:storage_pot\",count:2}")).result().orElse(ItemStack.EMPTY);
		check(h, pot.is(Items.BARREL) && pot.getCount() == 2, "so are pots in a pocket", pot);
		h.succeed();
	}

	/** One tick, so no other test sees the changes. */
	@GameTest
	public void settings(GameTestHelper h) throws Exception {
		ServerLevel l = h.getLevel().getServer().overworld();
		var file = SeasonConfig.class.getDeclaredField("file");
		file.setAccessible(true);
		Object was = file.get(null);
		String now = SeasonConfig.choices();
		AttachmentType<String> kept = type("CHOICES");
		try {
			file.set(null, new SeasonConfig());
			var c = open(l, null, null, null, true);
			check(h, c.tornadoes && c.noWinterFarming && c.winterSurvival == 2, "a new world has everything on", "");
			c = open(l, null, null, null, false);
			check(h, c.tornadoes && c.winterSurvival == 2, "a world from before the ages stays as it was", "");
			file.set(null, new SeasonConfig());
			c = open(l, null, true, null, false);
			check(h, c.tornadoes && c.winterSurvival == 2, "a Stone Age world from 1.18.0 keeps everything on", "");
			file.set(null, new SeasonConfig());
			c = open(l, false, null, null, false);
			check(h, c.tornadoes && c.noWinterFarming && c.winterSurvival == 2, "and so does one from 2.0.0", "");
			file.set(null, new SeasonConfig());
			c = open(l, null, true, true, false);
			check(h, !c.tornadoes && !c.noWinterFarming && c.winterSurvival == 0 && c.leavesFall, "a Normal world from 1.18.0 stays calm", "");
			SeasonEngine.configure(s -> { s.dunes = true; s.footprints = false; });
			check(h, l.getAttachedOrElse(kept, "").contains("\"footprints\": false") || l.getAttachedOrElse(kept, "").contains("\"footprints\":false"), "a choice is kept with the world", l.getAttachedOrElse(kept, ""));
			start(l, false);
			c = SeasonConfig.INSTANCE;
			check(h, c.dunes && !c.footprints && !c.tornadoes, "opened again: the choices are still there", "");
		} finally {
			file.set(null, was);
			SeasonConfig.use(now);
			SeasonEngine.configure(s -> {});
			SeasonConfig.use(now);
		}
		h.succeed();
	}

	@SuppressWarnings("unchecked")
	private static <T> AttachmentType<T> type(String name) throws ReflectiveOperationException {
		var f = WorldSettings.class.getDeclaredField(name);
		f.setAccessible(true);
		return (AttachmentType<T>) f.get(null);
	}

	private static void start(ServerLevel l, boolean fresh) throws ReflectiveOperationException {
		var m = WorldSettings.class.getDeclaredMethod("start", ServerLevel.class, boolean.class);
		m.setAccessible(true);
		m.invoke(null, l, fresh);
	}

	private static SeasonConfig open(ServerLevel l, Boolean mode, Boolean ages, Boolean calm, boolean fresh) throws ReflectiveOperationException {
		l.removeAttached(type("CHOICES"));
		set(l, "MODE", mode);
		set(l, "OLD_AGES", ages);
		set(l, "OLD_NORMAL", calm);
		start(l, fresh);
		return SeasonConfig.INSTANCE;
	}

	private static void set(ServerLevel l, String name, Boolean v) throws ReflectiveOperationException {
		AttachmentType<Boolean> t = type(name);
		if (v == null) l.removeAttached(t);
		else l.setAttached(t, v);
	}

	/** A torch in the hand lights the way, and the light goes when the torch does. */
	@GameTest(maxTicks = 60)
	public void aTorchInTheHand(GameTestHelper h) {
		var level = h.getLevel();
		var player = h.makeMockServerPlayerInLevel();
		BlockPos at = h.absolutePos(new BlockPos(3, 2, 3));
		player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
		HeldLightBlock.follow(level, player);
		check(h, BlockPos.betweenClosedStream(at.offset(-1, -1, -1), at.offset(1, 3, 1)).anyMatch(p -> level.getBlockState(p).is(ModBlocks.HELD_LIGHT)), "a torch in the hand gives light", "");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.discard();
		h.runAfterDelay(30, () -> {
			check(h, BlockPos.betweenClosedStream(at.offset(-1, -1, -1), at.offset(1, 3, 1)).noneMatch(p -> level.getBlockState(p).is(ModBlocks.HELD_LIGHT)), "and none once it is put away", "");
			h.succeed();
		});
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
