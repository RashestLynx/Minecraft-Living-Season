package dev.livingseasons.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.livingseasons.SeasonConfig;
import dev.livingseasons.item.Warmth;
import dev.livingseasons.world.DeepWinter;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.Winter;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.function.Consumer;

/** Puts up a house of snow with the kit, warms up in it, and cuts a hole in the ice, all with the use key. */
public class DeepWinterClientTest implements FabricClientGameTest {
	private TestSingleplayerContext world;
	private int y;

	private void server(Consumer<ServerLevel> run) {
		world.getServer().runOnServer(s -> run.accept(s.overworld()));
	}

	private static void must(boolean ok, String what) {
		System.out.println("[deepwinter] " + (ok ? "ok   " : "FAIL ") + what);
		if (!ok) throw new AssertionError(what);
	}

	private static void stand(ServerLevel l, double x, double y, double z, float yaw, float pitch) {
		l.players().getFirst().teleportTo(l, x, y, z, java.util.Set.of(), yaw, pitch, true);
	}

	@Override
	public void runTest(ClientGameTestContext c) {
		c.runOnClient(mc -> mc.options.renderDistance().set(8));
		try (TestSingleplayerContext w = c.worldBuilder().create()) {
			world = w;
			c.getInput().resizeWindow(1280, 720);
			server(l -> {
				SeasonConfig.INSTANCE = new SeasonConfig();
				SeasonEngine.setSpeed(0);
				l.getGameRules().set(GameRules.ADVANCE_WEATHER, false, l.getServer());
				l.getGameRules().set(GameRules.ADVANCE_TIME, false, l.getServer());
				var out = l.getServer().createCommandSourceStack().withSuppressedOutput();
				l.getServer().getCommands().performPrefixedCommand(out, "fillbiome -20 -64 -20 20 -40 20 snowy_plains");
				SeasonEngine.setYear(3.4);
				l.setDayTime(4000);
				SeasonEngine.setStorm(l, false, false);
				y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
				for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
					boolean lake = Math.hypot(x - 9, z) < 5;
					l.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
					if (lake) l.setBlock(new BlockPos(x, y - 2, z), Blocks.WATER.defaultBlockState(), 2);
					l.setBlock(new BlockPos(x, y - 1, z), lake ? Blocks.ICE.defaultBlockState() : Blocks.SNOW_BLOCK.defaultBlockState(), 2);
				}
				var p = l.players().getFirst();
				p.setGameMode(GameType.SURVIVAL);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DeepWinter.SHELTER, 2));
				stand(l, 0.5, y, -4.5, 0, 50);
			});
			c.waitTicks(30);
			c.getInput().pressKey(o -> o.keyUse);
			c.waitTicks(10);
			server(l -> {
				var p = l.players().getFirst();
				must(p.getMainHandItem().getCount() == 1, "the kit is used up: " + p.getMainHandItem());
				int snow = 0;
				for (BlockPos q : BlockPos.betweenClosed(-6, y, -4, 6, y + 2, 6)) if (l.getBlockState(q).is(Blocks.SNOW_BLOCK)) snow++;
				must(snow == 32, "the house stands: " + snow + " blocks of snow");
			});
			c.takeScreenshot("deepwinter_house");
			// Half frozen, in the house and then with only a wooden roof over the head.
			for (boolean house : new boolean[]{true, false}) {
				server(l -> {
					var p = l.players().getFirst();
					if (house) {
						BlockPos in = null;
						for (BlockPos q : BlockPos.betweenClosed(-6, y, -4, 6, y, 6)) if (in == null && l.getBlockState(q).isAir()) {
							p.snapTo(q.getX() + 0.5, y, q.getZ() + 0.5);
							if (DeepWinter.snug(l, p) && l.getBlockState(q.west()).is(Blocks.SNOW_BLOCK) == false && l.getBlockState(q.east()).is(Blocks.SNOW_BLOCK) == false) in = q.immutable();
						}
						must(in != null, "there is a room in it at " + in);
						stand(l, in.getX() + 0.5, y, in.getZ() + 0.5, 180, 0);
					} else {
						for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int i = 0; i < 3; i++)
							if (Math.abs(x) == 2 || Math.abs(z) == 2 || i == 2) l.setBlock(new BlockPos(x - 9, y + i, z - 9), Blocks.OAK_PLANKS.defaultBlockState(), 3);
						stand(l, -8.5, y, -8.5, 180, 0);
					}
					must(Winter.harsh() == 2 && Winter.cold(l, p.blockPosition()), "it is a harsh winter");
					p.setAttached(Warmth.LEFT, 0.3F);
				});
				c.waitTicks(100);
				if (house) c.takeScreenshot("deepwinter_inside");
				server(l -> {
					float left = Warmth.left(l.players().getFirst());
					must(house ? left > 0.55 : left <= 0.3F, (house ? "a house of snow warms you: " : "a wooden one alone does not: ") + left);
				});
			}
			// An axe on the ice.
			server(l -> {
				l.players().getFirst().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_AXE));
				stand(l, 8.5, y, -1.5, 0, 50);
			});
			c.waitTicks(20);
			c.getInput().pressKey(o -> o.keyUse);
			c.waitTicks(10);
			server(l -> {
				BlockPos open = null;
				for (BlockPos q : BlockPos.betweenClosed(4, y - 1, -5, 14, y - 1, 5)) if (l.getBlockState(q).is(Blocks.WATER)) open = q.immutable();
				must(open != null && DeepWinter.hole(l, open), "an axe cuts a hole in the ice at " + open);
				must(l.players().getFirst().getMainHandItem().getDamageValue() == 1, "and the axe wears a little");
			});
			c.getInput().pressKey(InputConstants.KEY_F1);
			c.waitTicks(5);
			c.takeScreenshot("deepwinter_hole");
			// The lake does not close it again while everything else freezes.
			server(l -> SeasonEngine.setSpeed(20));
			c.waitTicks(200);
			server(l -> {
				int water = 0;
				for (BlockPos q : BlockPos.betweenClosed(4, y - 1, -5, 14, y - 1, 5)) if (l.getBlockState(q).is(Blocks.WATER)) water++;
				must(water == 1, "it stays open: " + water);
				SeasonEngine.setSpeed(1);
			});
		}
	}
}
