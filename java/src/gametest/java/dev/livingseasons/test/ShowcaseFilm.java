package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.block.ThinIceBlock;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.item.Warmth;
import dev.livingseasons.world.Avalanche;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.SnowPhysics;
import dev.livingseasons.world.Wildfire;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Plays the mod through a year for the camera. Only runs with LS_FILM set: "set" for the scene from the video,
 * "wild" for real terrain. Prints [film] lines with wall-clock times so a recording can be cut to them.
 */
public class ShowcaseFilm implements FabricClientGameTest {
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private Scene s;

	private void server(Consumer<ServerLevel> run) {
		world.getServer().runOnServer(server -> run.accept(server.overworld()));
	}

	private void year(double y) {
		server(l -> SeasonEngine.setYear(y));
	}

	private void grow(int visits) {
		for (int i = 0; i < visits; i += 5) {
			server(l -> s.simulate(5));
			context.waitTick();
		}
	}

	private void weather(boolean wet, boolean blizzard) {
		server(l -> SeasonEngine.setStorm(l, wet, blizzard));
	}

	private void place(double x, double y, double z, float yaw, float pitch) {
		server(l -> l.players().getFirst().teleportTo(l, x, y, z, Set.of(), yaw, pitch, true));
		context.waitTicks(3);
	}

	/** One shot: the camera glides from a to b while something happens each tick. */
	private void shot(String name, int ticks, int settle, double[] a, double[] b, float yaw, float pitch, IntConsumer each) {
		place(a[0], a[1], a[2], yaw, pitch);
		context.waitTicks(settle);
		System.out.println("[film] " + name + " start " + System.currentTimeMillis());
		for (int t = 0; t < ticks; t++) {
			double k = (t + 1.0) / ticks;
			// A player on foot is left to stand: moving them every tick makes the picture shake.
			if (a != b) context.runOnClient(mc -> mc.player.setPos(a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k));
			if (each != null) each.accept(t);
			context.waitTick();
		}
		System.out.println("[film] " + name + " end " + System.currentTimeMillis());
	}

	private double[] at(double x, double dy, double z) {
		return new double[]{s.ox + x, s.y + dy, s.oz + z};
	}

	private void mode(GameType type) {
		server(l -> l.players().getFirst().setGameMode(type));
	}

	private void hud(boolean on) {
		context.runOnClient(mc -> mc.options.hideGui = !on);
	}

	private static ItemStack warm(String m, String piece) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(dev.livingseasons.LivingSeasons.id("warm_" + m + "_" + piece)));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String what = System.getenv("LS_FILM");
		if (what == null || what.equals("star")) return;
		this.context = context;
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(what.equals("wild") ? 14 : 12);
			mc.options.simulationDistance().set(8);
			mc.options.framerateLimit().set(60);
			mc.options.hideGui = true;
			mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MUSIC).set(0.0);
			if (what.equals("short")) {
				mc.options.fov().set(80);
				org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(mc.getWindow().handle(), org.lwjgl.glfw.GLFW.GLFW_DECORATED, 0);
				mc.getWindow().setWindowed(810, 1440);
				org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().handle(), 875, 0);
			} else mc.getWindow().setWindowed(1920, 1080);
		});
		if (what.equals("wild")) wild();
		else if (what.equals("short")) gary();
		else set();
	}

	private void prepare(ServerLevel l) {
		SeasonConfig.INSTANCE = new SeasonConfig();
		l.getGameRules().set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, -1, l.getServer());
		l.getGameRules().set(GameRules.ADVANCE_WEATHER, false, l.getServer());
		l.getGameRules().set(GameRules.ADVANCE_TIME, false, l.getServer());
		l.getGameRules().set(GameRules.SPAWN_MOBS, false, l.getServer());
		l.setDayTime(4000);
		l.players().getFirst().setGameMode(GameType.SPECTATOR);
	}

	/** The recorder starts at this line and needs a few seconds. */
	private void ready() {
		System.out.println("[film] ready");
		context.waitTicks(160);
	}

	// ---------------------------------------------------------------- the set

	private void set() {
		try (TestSingleplayerContext w = context.worldBuilder().create()) {
			world = w;
			server(l -> {
				prepare(l);
				SeasonEngine.setSpeed(0);
				SeasonEngine.setWind(0);
				SeasonEngine.setYear(1.1);
				s = new Scene(l, 200, 200, 64);
				s.load();
				s.build();
			});
			double[] wide = at(3, 11, 34), wideTo = at(3, 10, 26);
			place(wide[0], wide[1], wide[2], 180, 6);
			context.waitTicks(240);
			for (var block : new net.minecraft.world.level.block.Block[]{Blocks.AIR, Blocks.TORCH}) {
				server(l -> {
					for (int z = 3; z <= 27; z += 4) l.setBlockAndUpdate(s.at(0, 0, z), block.defaultBlockState());
				});
				context.waitTicks(10);
			}
			ready();
			shot("summer", 120, 20, wide, wideTo, 180, 6, null);
			// Fall rolls down the mountain.
			year(2.16);
			shot("fall_rolls", 240, 20, wideTo, wideTo, 180, 6, t -> {
				if (t % 4 == 0) year(2.16 + 0.44 * t / 240);
			});
			shot("leaves_drop", 200, 5, at(-14, 5, 20), at(-10, 5, 16), 150, 0, t -> {
				if (t == 0) year(2.75);
				server(l -> s.simulate(1));
			});
			grow(120);
			shot("leaf_piles", 140, 20, at(19, 4, 6), at(17, 3.5, 3), 112, 14, null);

			// Winter arrives in one take.
			year(3.3);
			weather(true, false);
			shot("snow_stacks", 260, 60, wideTo, wideTo, 180, 6, t -> server(l -> s.simulate(1)));
			// Mend the roof and load it almost to breaking.
			server(l -> {
				s.hut();
				for (int x = 22; x <= 30; x++) for (int z = -8; z <= -2; z++) {
					s.set(x, 4, z, Blocks.AIR.defaultBlockState());
					s.set(x, 5, z, Blocks.AIR.defaultBlockState());
					SnowPhysics.setDepth(l, s.ox + x, s.y + 4, s.oz + z, 5);
				}
			});
			shot("roof_breaks", 240, 5, at(26, 11, 7), at(26, 10, 5), 180, 45, t -> server(l -> s.simulate(1)));
			grow(60);
			shot("front_door", 140, 20, at(6, 7, 14), at(3, 6, 11), 165, 22, null);
			server(l -> l.setDayTime(18000));
			shot("torch_path", 140, 60, at(6, 7, 22), at(5, 5, 18), 150, 24, null);
			server(l -> l.setDayTime(4000));

			// First person in a blizzard, with the warmth bar.
			weather(true, true);
			hud(true);
			server(l -> {
				ServerPlayer p = l.players().getFirst();
				p.setGameMode(GameType.SURVIVAL);
				p.setHealth(20);
				p.getFoodData().setFoodLevel(20);
				p.setAttached(Warmth.LEFT, 0.5F);
				p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TORCH));
			});
			double[] storm = at(-11.5, 0, 12.5);
			server(l -> storm[1] = SnowPhysics.ground(l, (int) Math.floor(storm[0]), (int) Math.floor(storm[2])) + SnowPhysics.depth(l, (int) Math.floor(storm[0]), (int) Math.floor(storm[2])) / 8.0);
			double[] range = {999, -999};
			shot("blizzard", 220, 100, storm, storm, 200, 0, t -> context.runOnClient(mc -> {
				range[0] = Math.min(range[0], mc.gameRenderer.getMainCamera().position().y);
				range[1] = Math.max(range[1], mc.gameRenderer.getMainCamera().position().y);
			}));
			System.out.println("[steady] camera height varied by " + (range[1] - range[0]));
			server(l -> {
				ServerPlayer p = l.players().getFirst();
				p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				p.setGameMode(GameType.SPECTATOR);
			});
			hud(false);
			weather(false, false);

			// Thin ice.
			server(l -> {
				for (int x = -4; x <= 14; x++) for (int z = 31; z <= 38; z++) l.setBlockAndUpdate(s.at(x, -1, z), ModBlocks.THIN_ICE.defaultBlockState());
			});
			shot("thin_ice", 130, 100, at(5, 4, 27), at(5, 3.5, 28), 0, 32, t -> {
				if (t >= 30 && t % 12 == 0) server(l -> ThinIceBlock.crack(l, s.at(5, -1, 33)));
				if (t >= 50 && t % 12 == 6) server(l -> ThinIceBlock.crack(l, s.at(6, -1, 34)));
			});

			grow(40);
			shot("avalanche", 260, 40, at(8, 16, 30), at(6, 14, 27), 174, 4, t -> {
				if (t == 30) server(l -> System.out.println("[avalanche] " + Avalanche.trigger(l, s.ox + 2, s.oz - 45)));
			});
			shot("after_avalanche", 120, 60, at(14, 7, 16), at(10, 6, 13), 150, 18, null);

			// Spring.
			shot("spring_melts", 320, 20, at(8, 16, 30), at(8, 16, 26), 174, 14, t -> {
				if (t % 10 == 0) year(0.35 + 0.5 * t / 320);
				server(l -> s.simulate(1));
			});
			grow(60);
			context.waitTicks(200);
			shot("flood", 140, 20, at(-19, 9, 36), at(-15, 8, 33), 195, 22, null);

			// Summer: drought, fire, regrowth.
			year(1.4);
			grow(300);
			// Summer has dried the flood up, all but a pond around the house.
			server(l -> {
				for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 3; k++)
					if (s.get(x, h + k, z).is(ModBlocks.FLOODWATER)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
				for (int x = -11; x <= 11; x++) for (int z = -15; z <= 4; z++)
					if (Math.abs(x) >= 9 || z <= -13 || z >= 2) s.set(x, 0, z, ModBlocks.FLOODWATER.defaultBlockState());
			});
			shot("drought", 120, 40, at(-2, 22, 38), at(-2, 22, 36), 180, 24, t -> {
				if (t % 6 == 0) year(1.4 + 0.4 * t / 120);
			});
			server(l -> {
				for (int x = -44; x < 0; x++) if (Wildfire.ignite(l, s.ox + x, s.oz + 12, 2)) {
					SeasonEngine.strike(l, s.ox + x, s.oz + 12);
					break;
				}
			});
			shot("wildfire", 1000, 0, at(-2, 22, 36), at(-2, 20, 33), 180, 24, null);
			context.waitTicks(200);
			shot("burned", 100, 10, at(-2, 20, 33), at(-2, 20, 31), 180, 24, null);
			year(1.95);
			// Weeks later: the last flames are out.
			server(l -> {
				for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 14; k++)
					if (s.get(x, h + k, z).is(net.minecraft.tags.BlockTags.FIRE)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
			});
			shot("regrowth", 260, 10, at(3, 22, 28), at(3, 22, 26), 180, 25, t -> server(l -> s.simulate(1)));

			// The new forest is much bigger, so its first fall is too.
			shot("second_fall_turns", 160, 20, at(3, 22, 26), at(3, 21, 26), 180, 25, t -> {
				if (t % 4 == 0) year(2.2 + 0.4 * t / 160);
			});
			shot("second_fall_drops", 260, 5, at(3, 21, 26), at(3, 19, 25), 180, 25, t -> {
				if (t == 0) year(2.75);
				server(l -> s.simulate(1));
			});
			grow(80);
			shot("heaps_west", 140, 20, at(-12, 5.5, 7), at(-15, 5, 10), 45, 26, null);
			shot("heaps_east", 140, 20, at(11, 5.5, 6), at(14, 5, 9), -45, 26, null);
			shot("heaps_hill", 140, 20, at(3, 13, 6), at(3, 12, 2), 180, 22, null);

			// Warm armor on show.
			year(1.1);
			grow(150);
			String[] mats = {"leather", "copper", "iron", "golden", "diamond", "netherite"};
			server(l -> {
				// A clean lawn with nothing between the camera and the stands.
				for (int x = -47; x <= 47; x++) for (int z = -17; z <= 28; z++) for (int k = 0; k <= 12; k++) s.set(x, k, z, Blocks.AIR.defaultBlockState());
				s.build();
				for (int z = 3; z <= 27; z += 4) s.set(0, 0, z, Blocks.AIR.defaultBlockState());
				for (int x = -6; x <= 6; x++) for (int z = 6; z <= 20; z++) s.set(x, 0, z, Blocks.AIR.defaultBlockState());
				for (int x = -5; x <= 5; x++) s.set(x, 0, 11, Blocks.OAK_PLANKS.defaultBlockState());
				for (int i = 0; i < 6; i++) {
					var stand = EntityType.ARMOR_STAND.create(l, EntitySpawnReason.COMMAND);
					stand.snapTo(s.ox + 0.5 + (i - 2.5) * 1.8, s.y + 1, s.oz + 11.5, 0, 0);
					for (int k = 0; k < 4; k++) stand.setItemSlot(SLOTS[k], warm(mats[i], PIECES[k]));
					l.addFreshEntity(stand);
				}
			});
			shot("warm_armor", 160, 80, at(-0.7, 0.9, 17.3), at(1.7, 0.9, 16.8), 180, 4, null);
			hud(true);
			context.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
			context.waitTicks(3);
			context.clickScreenButton("living_seasons.settings.button");
			context.waitTicks(10);
			System.out.println("[film] settings start " + System.currentTimeMillis());
			context.waitTicks(120);
			System.out.println("[film] settings end " + System.currentTimeMillis());
			context.setScreen(() -> null);
		}
	}

	// ---------------------------------------------------------------- the vertical short

	private static final double GX = 2.5, GZ = 8.5;
	private net.minecraft.world.entity.npc.villager.Villager gary;

	private double top(ServerLevel l, double x, double z) {
		int bx = s.ox + (int) Math.floor(x), bz = s.oz + (int) Math.floor(z);
		return Math.max(0, SnowPhysics.ground(l, bx, bz) + SnowPhysics.depth(l, bx, bz) / 8.0 - s.y);
	}

	/** The camera that looks Gary in the face, with the house and the mountain behind him. */
	private void face(String name, int ticks, int settle, double from, double to, float pitch, IntConsumer each) {
		double[] h = {0};
		server(l -> {
			for (double z = GZ + 1; z <= GZ + from + 1; z++) for (double x = GX - 1; x <= GX + 1; x++) h[0] = Math.max(h[0], top(l, x, z));
		});
		double dy = Math.max(0.4, h[0] + 0.1);
		shot(name, ticks, settle, at(GX, dy, GZ + from), at(GX, dy, GZ + to), 180, pitch + 5, each);
	}

	private void garyTo(double dy, float yaw) {
		server(l -> {
			gary.snapTo(s.ox + GX, s.y + dy, s.oz + GZ, yaw, 0);
			gary.setYHeadRot(yaw);
			gary.setYBodyRot(yaw);
		});
	}

	private void gary() {
		try (TestSingleplayerContext w = context.worldBuilder().create()) {
			world = w;
			server(l -> {
				prepare(l);
				SeasonEngine.setSpeed(0);
				SeasonEngine.setWind(0);
				SeasonEngine.setYear(1.1);
				s = new Scene(l, 200, 200, 64);
				s.load();
				s.build();
				s.tree(-4, 2, false);
				s.tree(8, 0, true);
				gary = EntityType.VILLAGER.create(l, EntitySpawnReason.COMMAND);
				gary.setNoAi(true);
				gary.setInvulnerable(true);
				gary.setPersistenceRequired();
				gary.snapTo(s.ox + GX, s.y, s.oz + GZ, 0, 0);
				gary.setYHeadRot(0);
				gary.setYBodyRot(0);
				l.addFreshEntity(gary);
			});
			double[] wide = at(2, 9, 34), wideTo = at(2, 8, 29);
			place(wide[0], wide[1], wide[2], 180, 2);
			context.waitTicks(200);
			context.runOnClient(mc -> System.out.println("[size] " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()));
			ready();
			face("summer", 60, 20, 4.5, 3.6, -8, null);
			shot("w_summer", 30, 20, wideTo, wideTo, 180, 2, null);
			year(2.16);
			face("fall_rolls", 160, 20, 4.5, 4.5, -8, t -> {
				if (t % 4 == 0) year(2.16 + 0.44 * t / 160);
			});
			shot("w_fall", 30, 20, wideTo, wideTo, 180, 2, null);
			face("leaves_drop", 160, 5, 4.5, 4, -8, t -> {
				if (t == 0) year(2.75);
				server(l -> s.simulate(1));
			});
			grow(120);
			face("leaf_piles", 60, 10, 5, 4, 4, null);

			year(3.3);
			weather(true, false);
			face("snow", 260, 40, 4.5, 4.5, -8, t -> server(l -> s.simulate(1)));
			shot("w_winter", 40, 20, wideTo, wideTo, 180, 2, null);
			server(l -> {
				s.hut();
				for (int x = 22; x <= 30; x++) for (int z = -8; z <= -2; z++) {
					s.set(x, 4, z, Blocks.AIR.defaultBlockState());
					s.set(x, 5, z, Blocks.AIR.defaultBlockState());
					SnowPhysics.setDepth(l, s.ox + x, s.y + 4, s.oz + z, 5);
				}
			});
			shot("roof_breaks", 200, 5, at(26, 9, 8), at(26, 8, 6), 180, 42, t -> server(l -> s.simulate(1)));

			weather(true, true);
			face("blizzard", 100, 80, 4.5, 3.6, -4, null);
			hud(true);
			server(l -> {
				ServerPlayer p = l.players().getFirst();
				p.setGameMode(GameType.SURVIVAL);
				p.setHealth(20);
				p.getFoodData().setFoodLevel(20);
				p.setAttached(Warmth.LEFT, 0.3F);
				p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 16));
			});
			double[] storm = at(GX, 0, GZ + 4.5);
			server(l -> storm[1] = s.y + top(l, GX, GZ + 4.5));
			context.waitTicks(40);
			context.runOnClient(mc -> mc.getToastManager().clear());
			shot("freezing", 120, 60, storm, storm, 180, -4, null);
			server(l -> {
				ServerPlayer p = l.players().getFirst();
				p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				p.setGameMode(GameType.SPECTATOR);
			});
			hud(false);
			weather(false, false);
			context.waitTicks(60);
			grow(40);

			// One snowball.
			garyTo(0, 180);
			server(l -> garyTop[0] = top(l, GX, GZ));
			garyTo(garyTop[0], 180);
			face("snowball", 70, 40, 5, 5, -12, t -> {
				if (t == 25) server(l -> {
					var ball = new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(l, gary, new ItemStack(Items.SNOWBALL));
					ball.setPos(s.ox + GX, s.y + garyTop[0] + 1.6, s.oz + GZ - 0.6);
					ball.setDeltaMovement(0, 0.75, -1.9);
					l.addFreshEntity(ball);
					l.playSound(null, gary.blockPosition(), net.minecraft.sounds.SoundEvents.SNOWBALL_THROW, net.minecraft.sounds.SoundSource.PLAYERS, 1, 0.5F);
				});
			});
			garyTo(garyTop[0], 0);
			shot("avalanche", 200, 20, wide, wideTo, 180, 0, t -> {
				if (t == 10) server(l -> System.out.println("[avalanche] " + Avalanche.trigger(l, s.ox + 2, s.oz - 45)));
			});
			face("buried", 80, 30, 5, 4, -4, null);

			// Spring.
			garyTo(0, 0);
			face("melt", 240, 20, 4.5, 4.5, -8, t -> {
				if (t % 10 == 0) year(0.35 + 0.5 * t / 240);
				server(l -> s.simulate(1));
			});
			shot("w_spring", 40, 20, wideTo, wideTo, 180, 2, null);
			grow(60);
			context.waitTicks(200);
			face("flood", 100, 10, 4.5, 3.6, 0, null);
			shot("w_flood", 100, 20, at(2, 12, 30), at(2, 11, 25), 180, 18, null);

			// Summer.
			year(1.4);
			grow(300);
			server(l -> {
				for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 3; k++)
					if (s.get(x, h + k, z).is(ModBlocks.FLOODWATER)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
				for (int x = -11; x <= 11; x++) for (int z = -15; z <= 4; z++)
					if (Math.abs(x) >= 9 || z <= -13 || z >= 2) s.set(x, 0, z, ModBlocks.FLOODWATER.defaultBlockState());
			});
			face("drought", 100, 30, 4.5, 3.6, -8, t -> {
				if (t % 6 == 0) year(1.4 + 0.4 * t / 100);
			});
			face("lightning", 50, 5, 4.5, 4.5, -8, t -> {
				if (t == 15) server(l -> {
					SeasonEngine.strike(l, s.ox - 1, s.oz + 6);
					System.out.println("[fire] " + Wildfire.ignite(l, s.ox - 1, s.oz + 6, 2) + Wildfire.ignite(l, s.ox - 14, s.oz + 12, 2));
				});
			});
			face("fire_face", 160, 0, 4.5, 4, -8, null);
			shot("wildfire", 560, 0, at(-2, 17, 38), at(-2, 15, 33), 180, 14, null);
			context.waitTicks(200);
			face("burned", 80, 10, 4.5, 3.4, -8, null);
			year(1.95);
			server(l -> {
				for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 14; k++)
					if (s.get(x, h + k, z).is(net.minecraft.tags.BlockTags.FIRE)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
			});
			shot("regrowth", 200, 10, at(2, 17, 32), at(2, 17, 32), 180, 14, t -> server(l -> s.simulate(1)));
			shot("fall_again", 120, 10, at(2, 17, 32), at(2, 17, 32), 180, 14, t -> {
				if (t % 4 == 0) year(2.2 + 0.4 * t / 120);
			});
			face("end_face", 80, 10, 4.5, 3.6, -8, null);
			context.waitTicks(10);
			System.out.println("[film] finished end " + System.currentTimeMillis());
			context.waitTicks(20);
		}
	}

	private final double[] garyTop = {0};

	// ---------------------------------------------------------------- real terrain

	private void wild() {
		String seed = System.getenv("LS_SEED");
		String[] views = System.getenv("LS_VIEWS").split(";");
		try (TestSingleplayerContext w = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setSeed(seed);
			c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
		}).create()) {
			world = w;
			server(l -> {
				prepare(l);
				SeasonEngine.setSpeed(1);
			});
			// Each view: name,x,y,z,yaw,pitch
			double[] years = {1.2, 2.45, 2.75, 3.5, 0.6};
			String[] names = {"summer", "fall", "late_fall", "winter", "spring"};
			for (String view : views) {
				String[] v = view.split(",");
				double[] a = {Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3])};
				float yaw = Float.parseFloat(v[4]), pitch = Float.parseFloat(v[5]);
				double[] b = {a[0] - Math.sin(Math.toRadians(yaw)) * 5, a[1], a[2] + Math.cos(Math.toRadians(yaw)) * 5};
				place(a[0], a[1], a[2], yaw, pitch);
				context.waitTicks(200);
				if (view == views[0]) ready();
				for (int i = 0; i < years.length; i++) {
					double y = years[i];
					year(y);
					weather(i == 3, false);
					for (int n = 0; n < 60; n++) {
						context.waitTicks(20);
						int[] left = {0};
						server(l -> left[0] = dev.livingseasons.world.CatchUp.waiting());
						if (n > 4 && left[0] == 0) break;
					}
					shot(v[0] + "_" + names[i], 120, 60, a, b, yaw, pitch, null);
				}
			}
		}
	}
}
