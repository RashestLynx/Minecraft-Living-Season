package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.*;
import dev.livingseasons.client.FarThunder;
import dev.livingseasons.client.SeasonScreen;
import dev.livingseasons.client.SkySigns;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.world.Damp;
import dev.livingseasons.world.SeasonEngine;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Set;
import java.util.function.Consumer;

/** Pictures of the ten: ice, icicles, puddles and mud, the instruments, a hurricane, a downpour, and what is in the sky. */
public class TempestClientTest implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private int g;

	private void server(Consumer<ServerLevel> run) {
		world.getServer().runOnServer(server -> run.accept(server.overworld()));
	}

	private void stand(double x, double y, double z, float yaw, float pitch) {
		server(l -> l.players().getFirst().teleportTo(l, x, y, z, Set.of(), yaw, pitch, true));
	}

	private void shot(int wait, String name) {
		context.waitTicks(wait);
		context.takeScreenshot("tempest_" + name);
	}

	private void biome(ServerLevel l, String biome) {
		for (int x = -64; x < 64; x += 16) for (int z = -64; z < 64; z += 16)
			l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack().withSuppressedOutput(), "fillbiome %d %d %d %d %d %d %s".formatted(x, l.getMinY(), z, x + 15, g + 30, z + 15, biome));
	}

	private static void put(ServerLevel l, int x, int y, int z, BlockState s) {
		l.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_ALL);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(9);
			mc.options.simulationDistance().set(5);
			mc.options.framerateLimit().set(30);
		});
		try (TestSingleplayerContext w = context.worldBuilder().create()) {
			world = w;
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(mc -> mc.options.hideGui = true);
			server(l -> {
				SeasonConfig.INSTANCE = new SeasonConfig();
				SeasonEngine.setSpeed(0);
				l.getGameRules().set(GameRules.ADVANCE_WEATHER, false, l.getServer());
				l.getGameRules().set(GameRules.ADVANCE_TIME, false, l.getServer());
				l.players().getFirst().setGameMode(GameType.SPECTATOR);
				g = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
				biome(l, "plains");
				l.setDayTime(3000);
				SeasonEngine.setYear(1.2);
				SeasonEngine.setStorm(l, false, false);
				// A little house, a path, a tree and a row of instruments.
				for (int x = -4; x <= 4; x++) for (int z = 8; z <= 14; z++) {
					for (int y = 0; y < 4; y++) if (Math.abs(x) == 4 || z == 8 || z == 14) put(l, x, g + y, z, (y == 1 && Math.abs(x) == 2 && z == 8 ? Blocks.GLASS_PANE : Blocks.SPRUCE_PLANKS).defaultBlockState());
				}
				for (int x = -5; x <= 5; x++) for (int z = 7; z <= 15; z++) put(l, x, g + 4, z, Blocks.SPRUCE_PLANKS.defaultBlockState());
				for (int z = -12; z < 8; z++) for (int x = 0; x < 2; x++) put(l, x, g - 1, z, Blocks.DIRT_PATH.defaultBlockState());
				for (int x = -7; x < -3; x++) for (int z = -3; z < 3; z++) put(l, x, g - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
				for (int y = 0; y < 5; y++) put(l, 8, g + y, 5, Blocks.OAK_LOG.defaultBlockState());
				for (int x = 6; x <= 10; x++) for (int z = 3; z <= 7; z++) for (int y = 3; y < 6; y++) if (l.getBlockState(new BlockPos(x, g + y, z)).isAir() && Math.abs(x - 8) + Math.abs(z - 5) < 4 - y / 5) put(l, x, g + y, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, 2));
				put(l, -3, g, 3, Blocks.OAK_FENCE.defaultBlockState());
				put(l, -3, g + 1, 3, ModBlocks.WEATHER_VANE.defaultBlockState());
				put(l, -1, g, 3, Blocks.OAK_FENCE.defaultBlockState());
				put(l, -1, g + 1, 3, ModBlocks.WINDSOCK.defaultBlockState());
				put(l, 3, g, 3, Blocks.STONE_BRICKS.defaultBlockState());
				put(l, 3, g + 1, 3, ModBlocks.STORM_SIREN.defaultBlockState());
				put(l, 0, g + 1, 7, ModBlocks.BAROMETER.defaultBlockState().setValue(BarometerBlock.FACING, Direction.NORTH));
				SeasonEngine.setWind(0);
			});
			stand(0.5, g + 0.6, -2, 0, 5);
			shot(120, "instruments_calm");
			stand(0.5, g + 0.1, 4.6, 0, 0);
			shot(30, "barometer");

			// The compass directions of the vane, seen from above and from the south.
			server(l -> {
				for (int i = 0; i < 16; i++) {
					put(l, -16 + 2 * i, g + 10, -20, Blocks.STONE.defaultBlockState());
					l.setBlock(new BlockPos(-16 + 2 * i, g + 11, -20), ModBlocks.WEATHER_VANE.defaultBlockState().setValue(WeatherVaneBlock.POINTS, i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					put(l, -16 + 2 * i, g + 10, -24, Blocks.STONE.defaultBlockState());
					l.setBlock(new BlockPos(-16 + 2 * i, g + 11, -24), ModBlocks.WINDSOCK.defaultBlockState().setValue(WeatherVaneBlock.POINTS, i).setValue(WindsockBlock.LIFT, i % 4), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			});
			stand(-0.5, g + 22, -14, 180, 62);
			shot(4, "all_directions");

			server(l -> {
				SeasonEngine.setStorm(l, true, false);
				for (int x = -14; x < 14; x++) for (int z = -14; z < 16; z++) for (int i = 0; i < 3; i++) {
					Damp.soak(l, SeasonClock.current, l.getChunkAt(new BlockPos(x, g, z)), x, z);
				}
			});
			stand(4.5, g + 2, -9, 30, 25);
			shot(40, "puddles_and_mud");

			server(l -> {
				SeasonEngine.setYear(2.95);
				if (!SeasonEngine.setIceStorm(l)) throw new AssertionError("no ice storm");
				for (int x = -14; x < 14; x++) for (int z = -14; z < 16; z++) for (int i = 0; i < 3; i++) Damp.soak(l, SeasonClock.current, l.getChunkAt(new BlockPos(x, g, z)), x, z);
				for (int k = 0; k < 40; k++) for (BlockPos p : BlockPos.betweenClosed(-8, g, 2, 12, g + 5, 16)) if (l.getBlockState(p).is(ModBlocks.ICICLE)) l.getBlockState(p).randomTick(l, p.immutable(), l.random);
			});
			stand(4.5, g + 2, -9, 30, 25);
			shot(60, "ice_storm");
			stand(3.5, g + 1.2, 2.5, 25, -25);
			shot(20, "icicles");
			server(l -> {
				for (BlockPos p : BlockPos.betweenClosed(-20, g - 1, -20, 20, g + 12, 20)) if (l.getBlockState(p).is(ModBlocks.GLAZE) || l.getBlockState(p).is(ModBlocks.ICICLE)) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				for (BlockPos p : BlockPos.betweenClosed(-16, g + 11, -24, 16, g + 11, -20)) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				for (BlockPos p : BlockPos.betweenClosed(-16, g + 10, -24, 16, g + 10, -20)) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			});

			// Before a storm: a bolt far away, and its thunder later.
			server(l -> {
				SeasonEngine.setYear(1.2);
				SeasonEngine.setStorm(l, false, false);
				l.setDayTime(18000);
			});
			stand(0.5, g + 3, -12, 180, -10);
			context.waitTicks(60);
			long[] times = context.computeOnClient(mc -> {
				for (int i = 0; i < 24; i++) FarThunder.strike(mc, mc.level, 1800);
				return new long[]{FarThunder.flashed, FarThunder.due};
			});
			if (times[1] - times[0] < 90) throw new AssertionError("the thunder comes at once");
			shot(1, "far_lightning");

			server(l -> l.setDayTime(18000));
			stand(0.5, g + 3, -12, 180, -40);
			context.waitTicks(30);
			context.runOnClient(mc -> {
				for (int i = 0; i < 24; i++) SkySigns.star(mc, mc.gameRenderer.getMainCamera().position(), i * Math.PI / 12);
			});
			shot(5, "shooting_stars");

			server(l -> {
				SeasonEngine.setYear(3.3);
				l.setDayTime(8500);
			});
			stand(0.5, g + 3, -12, 90, -40);
			context.waitTicks(60);
			context.runOnClient(mc -> SkySigns.haloNow());
			shot(2, "sun_halo");

			server(l -> {
				SeasonEngine.setYear(2.0);
				l.setDayTime(4000);
				SeasonEngine.hurricaneAt(l, 0.38);
			});
			stand(0.5, g + 0.6, -4, 0, 0);
			shot(300, "hurricane");
			server(l -> SeasonEngine.hurricaneAt(l, 0.5));
			shot(300, "eye_of_the_hurricane");

			server(l -> {
				SeasonEngine.setStorm(l, false, false);
				biome(l, "savanna");
				SeasonEngine.setYear(3.4);
			});
			stand(4.5, g + 3, -9, 30, 15);
			shot(160, "savanna_dry_season");
			server(l -> SeasonEngine.setYear(1.5));
			shot(160, "savanna_rainy_season");
			server(l -> SeasonEngine.setDownpour());
			// It needs a moment to build up, and nothing runs while the seasons are paused.
			context.waitTicks(900);
			shot(1, "downpour");
			server(l -> {
				SeasonEngine.setStorm(l, false, false);
				biome(l, "desert");
				SeasonEngine.setYear(1.5);
				l.setDayTime(6000);
				for (int x = -40; x < 40; x++) for (int z = -50; z < -14; z++) put(l, x, g - 1, z, Blocks.SAND.defaultBlockState());
			});
			stand(0.5, g + 0.4, -16, 180, 3);
			shot(140, "desert_heat");

			context.getInput().setCursorPos(2, 2);
			context.runOnClient(mc -> {
				mc.options.hideGui = false;
				mc.setScreen(new SeasonScreen(null));
				((SeasonScreen) mc.screen).turn();
			});
			shot(3, "settings_weather");
			context.runOnClient(mc -> {
				SeasonScreen s = new SeasonScreen(null);
				s.init(320, 240);
				s.turn();
				for (var c : s.children()) if (c instanceof AbstractWidget b && (b.getY() < 0 || b.getY() + b.getHeight() > 240 || b.getX() < 0 || b.getX() + b.getWidth() > 320)) throw new AssertionError(b.getMessage().getString() + " does not fit");
				mc.setScreen(null);
			});
		}
	}
}
