package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.LeafPileBlock;
import dev.livingseasons.block.ModBlocks;
import dev.livingseasons.world.Avalanche;
import dev.livingseasons.world.SeasonEngine;
import dev.livingseasons.world.SnowPhysics;
import dev.livingseasons.world.Wildfire;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The vertical short: a player lives through a year next to Gary the villager. Only runs with LS_FILM=star. */
public class StarFilm implements FabricClientGameTest {
	private static final double MX = 0.9, GX = 4.1, Z = 8.5;
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private Scene s;
	private Villager gary;

	private void server(Consumer<ServerLevel> run) {
		world.getServer().runOnServer(server -> run.accept(server.overworld()));
	}

	private void me(Consumer<LocalPlayer> run) {
		context.runOnClient(mc -> run.accept(mc.player));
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

	private double top(ServerLevel l, double x, double z) {
		int bx = s.ox + (int) Math.floor(x), bz = s.oz + (int) Math.floor(z);
		return SnowPhysics.ground(l, bx, bz) + Math.max(0, SnowPhysics.depth(l, bx, bz) - 1) / 8.0;
	}

	/** Highest surface in a box, above the lawn. */
	private double high(double x0, double x1, double z0, double z1) {
		double[] h = {0};
		server(l -> {
			for (double x = x0; x <= x1; x++) for (double z = z0; z <= z1; z++) h[0] = Math.max(h[0], top(l, x, z) - s.y);
		});
		return h[0];
	}

	private void put(double x, double z, float yaw) {
		double[] h = {0};
		server(l -> h[0] = top(l, x, z) - s.y);
		put(x, h[0], z, yaw);
	}

	private void put(double x, double dy, double z, float yaw) {
		still();
		server(l -> l.players().getFirst().teleportTo(l, s.ox + x, s.y + dy, s.oz + z, Set.of(), yaw, 0, true));
		context.waitTicks(3);
		me(p -> {
			p.setYBodyRot(yaw);
			p.yBodyRotO = yaw;
			p.setYHeadRot(yaw);
		});
	}

	private void run(boolean on) {
		var in = context.getInput();
		if (on) {
			in.holdKey(o -> o.keySprint);
			in.holdKey(o -> o.keyUp);
		} else {
			in.releaseKey(o -> o.keySprint);
			in.releaseKey(o -> o.keyUp);
		}
	}

	private void jump(boolean on) {
		if (on) context.getInput().holdKey(o -> o.keyJump);
		else context.getInput().releaseKey(o -> o.keyJump);
	}

	private void crouch(boolean on) {
		if (on) context.getInput().holdKey(o -> o.keyShift);
		else context.getInput().releaseKey(o -> o.keyShift);
	}

	private void still() {
		run(false);
		jump(false);
		crouch(false);
	}

	private void turn(float yaw, float pitch) {
		me(p -> {
			p.setYRot(p.getYRot() + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot()), -30, 30));
			p.setXRot(p.getXRot() + net.minecraft.util.Mth.clamp(pitch - p.getXRot(), -20, 20));
		});
	}

	private void wave() {
		me(p -> p.swing(InteractionHand.MAIN_HAND));
	}

	private double[] cam(double x, double dy, double z, double yaw, double pitch) {
		return new double[]{s.ox + x, s.y + dy, s.oz + z, yaw, pitch};
	}

	private void act(String name, int ticks, int settle, boolean follow, double[] a, double[] b, IntConsumer each) {
		FilmCam.follow = follow;
		FilmCam.from = a;
		FilmCam.to = a;
		context.waitTicks(settle);
		System.out.println("[film] " + name + " start " + System.currentTimeMillis());
		for (int t = 0; t < ticks; t++) {
			double k = (t + 1.0) / ticks;
			double[] next = new double[5];
			for (int i = 0; i < 5; i++) next[i] = a[i] + (b[i] - a[i]) * k;
			context.runOnClient(mc -> {
				FilmCam.from = FilmCam.to;
				FilmCam.to = next;
			});
			if (each != null) each.accept(t);
			context.waitTick();
		}
		System.out.println("[film] " + name + " end " + System.currentTimeMillis());
		still();
	}

	/** Both of them side by side, looking at the camera. */
	private void both(String name, int ticks, int settle, double lift, IntConsumer each) {
		double h = Math.max(high(MX - 1, GX + 1, Z + 1, Z + 6), lift);
		act(name, ticks, settle, false, cam(2.5, h + 2.1, Z + 5.9, 180, 7), cam(2.5, h + 2.0, Z + 5.0, 180, 7), each);
	}

	private void garyUp() {
		server(l -> gary.snapTo(s.ox + GX, top(l, GX, Z), s.oz + Z, 0, 0));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"star".equals(System.getenv("LS_FILM"))) return;
		this.context = context;
		context.runOnClient(mc -> {
			var o = mc.options;
			o.renderDistance().set(12);
			o.simulationDistance().set(8);
			o.framerateLimit().set(60);
			o.hideGui = true;
			o.fov().set(80);
			o.fovEffectScale().set(0.0);
			o.bobView().set(false);
			o.autoJump().set(true);
			o.setCameraType(CameraType.THIRD_PERSON_BACK);
			o.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MUSIC).set(0.0);
			org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(mc.getWindow().handle(), org.lwjgl.glfw.GLFW.GLFW_DECORATED, 0);
			mc.getWindow().setWindowed(810, 1440);
			org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().handle(), 875, 0);
		});
		try (TestSingleplayerContext w = context.worldBuilder().create()) {
			world = w;
			server(l -> {
				SeasonConfig.INSTANCE = new SeasonConfig();
				var rules = l.getGameRules();
				rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, -1, l.getServer());
				rules.set(GameRules.ADVANCE_WEATHER, false, l.getServer());
				rules.set(GameRules.ADVANCE_TIME, false, l.getServer());
				rules.set(GameRules.SPAWN_MOBS, false, l.getServer());
				l.setDayTime(4000);
				l.players().getFirst().setGameMode(GameType.CREATIVE);
				SeasonEngine.setSpeed(0);
				SeasonEngine.setWind(0);
				SeasonEngine.setYear(1.1);
				s = new Scene(l, 200, 200, 64);
				s.load();
				s.build();
				s.tree(-4, 2, false);
				s.tree(8, 0, true);
				for (int z = 3; z <= 27; z += 4) s.set(0, 0, z, Blocks.AIR.defaultBlockState());
				for (int x = -2; x <= 7; x++) for (int z = -2; z <= 16; z++) if (s.get(x, 0, z).is(Blocks.SHORT_GRASS)) s.set(x, 0, z, Blocks.AIR.defaultBlockState());
				gary = EntityType.VILLAGER.create(l, EntitySpawnReason.COMMAND);
				gary.setNoAi(true);
				gary.setInvulnerable(true);
				gary.setPersistenceRequired();
				gary.snapTo(s.ox + GX, s.y, s.oz + Z, 0, 0);
				gary.setYHeadRot(0);
				gary.setYBodyRot(0);
				l.addFreshEntity(gary);
			});
			put(MX, 0, Z, 0);
			FilmCam.from = FilmCam.to = cam(2.5, 2.1, Z + 5.9, 180, 7);
			FilmCam.on = true;
			context.waitTicks(200);
			System.out.println("[film] ready");
			context.waitTicks(160);
			play();
			context.waitTicks(10);
			System.out.println("[film] finished end " + System.currentTimeMillis());
			context.waitTicks(20);
			FilmCam.on = false;
		}
	}

	private void play() {
		put(MX, 0, -0.5, 0);
		both("hello", 100, 10, 0, t -> {
			if (t == 0) run(true);
			if (t == 29) run(false);
			jump(t >= 38 && t < 42 || t >= 54 && t < 58);
			if (t >= 66 && t % 6 == 0) wave();
		});

		// Fall.
		put(-26, 0, 11, -90);
		year(2.16);
		act("fall_run", 90, 20, true, new double[]{1.2, 2, 6.5, 180, 4}, new double[]{0, 2, 6.5, 180, 4}, t -> {
			if (t == 0) run(true);
			jump(t % 24 >= 12 && t % 24 < 15);
			if (t % 3 == 0) year(2.16 + 0.44 * t / 90);
		});
		year(2.6);
		put(MX, 0, Z, 0);
		both("leaves_drop", 140, 20, 0, t -> {
			if (t == 0) year(2.75);
			server(l -> s.simulate(1));
			turn(t * 18, -25);
		});
		grow(120);
		server(l -> {
			for (int x = 0; x <= 5; x++) for (int z = 0; z <= 6; z++) for (int k = 0; k < 2; k++) {
				double d = Math.hypot(x - 2.5, z - 3) / 3.6;
				int n = (int) Math.round(13 * (1 - d * d)) - k * 8;
				s.set(x, k, z, n > 0 ? ModBlocks.LEAF_PILE.defaultBlockState().setValue(LeafPileBlock.LAYERS, Math.min(8, n)) : Blocks.AIR.defaultBlockState());
			}
			gary.snapTo(s.ox + 6.2, s.y, s.oz + 6, 0, 0);
		});
		put(2.5, 9, -5.5, 0);
		act("leaf_jump", 90, 20, false, cam(2.8, 4.2, 16, 180, 0), cam(2.8, 3, 11.5, 180, 8), t -> {
			if (t == 4) run(true);
			jump(t >= 6 && t < 26);
			me(p -> {
				if (p.getZ() > s.oz + 2.2) p.setDeltaMovement(0, p.getDeltaMovement().y, 0);
			});
			if (t == 30) run(false);
			if (t > 55 && t % 6 == 0) wave();
		});
		server(l -> {
			for (int x = 0; x <= 5; x++) for (int z = 0; z <= 6; z++) for (int k = 1; k >= 0; k--) s.set(x, k, z, Blocks.AIR.defaultBlockState());
			gary.snapTo(s.ox + GX, s.y, s.oz + Z, 0, 0);
		});

		// Winter. The snow lifts the player, Gary just stands there.
		put(MX, 0, Z, 0);
		year(3.3);
		weather(true, false);
		both("snow", 260, 40, 0, t -> {
			double[] h = {0};
			server(l -> {
				s.simulate(1);
				h[0] = top(l, MX, Z);
			});
			me(p -> {
				if (p.getY() < h[0]) p.setPos(p.getX(), h[0], p.getZ());
			});
			if (t > 170) turn(-90, 35);
			if (t > 200) crouch(t % 10 < 5);
		});
		both("where_gary", 60, 0, 0, t -> {
			turn(t < 20 ? -90 : 0, t < 20 ? 45 : 0);
			if (t == 30) jump(true);
			if (t == 33) jump(false);
		});
		server(l -> {
			s.hut();
			for (int x = 22; x <= 30; x++) for (int z = -8; z <= -2; z++) {
				s.set(x, 4, z, Blocks.AIR.defaultBlockState());
				s.set(x, 5, z, Blocks.AIR.defaultBlockState());
				SnowPhysics.setDepth(l, s.ox + x, s.y + 4, s.oz + z, 7);
			}
		});
		put(26.5, 5, -4.5, 0);
		act("roof_breaks", 90, 15, false, cam(26.5, 9, 4.5, 180, 38), cam(26.5, 8, 3, 180, 42), t -> {
			jump(t < 24 && t % 12 < 3);
			if (t == 34) server(l -> {
				for (int x = 23; x <= 29; x++) for (int z = -7; z <= -3; z++) SnowPhysics.setDepth(l, s.ox + x, s.y + 4, s.oz + z, 8);
				System.out.println("[roof] " + SnowPhysics.collapseRoof(l, s.ox + 26, s.y + 4, s.oz - 5));
			});
			if (t == 60 || t == 72) jump(true);
			if (t == 63 || t == 75) jump(false);
		});

		weather(true, true);
		put(12.5, -4, 0);
		act("blizzard", 110, 60, true, new double[]{0.6, 2.6, 5, 180, 12}, new double[]{-0.4, 2.4, 4.2, 180, 12}, t -> {
			if (t == 0) context.getInput().holdKey(o -> o.keyUp);
			server(l -> l.players().getFirst().setTicksFrozen(220));
			turn((float) (Math.sin(t * 0.5) * 14), 12);
		});
		server(l -> l.players().getFirst().setTicksFrozen(0));
		weather(false, false);
		context.waitTicks(60);
		grow(40);

		// One snowball.
		garyUp();
		server(l -> l.players().getFirst().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 16)));
		put(MX, 12.5, 180);
		double up = high(-1, 6, 13, 19);
		boolean[] going = {false};
		act("snowball", 95, 40, false, cam(3, up + 2.8, 17.6, 170, -8), cam(3, up + 2.9, 17.2, 170, -10), t -> {
			turn(180, -36);
			if (t == 18) context.getInput().pressKey(o -> o.keyUse);
			if (t == 66) server(l -> {
				going[0] = Avalanche.running();
				if (!going[0]) going[0] = Avalanche.trigger(l, s.ox + 2, s.oz - 45);
			});
			if (t == 67) System.out.println("[avalanche] " + going[0]);
		});
		server(l -> l.players().getFirst().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY));
		put(12.5, -12, 0);
		act("chase", 130, 0, true, new double[]{0.4, 3, 6.5, 180, 8}, new double[]{-0.4, 3, 6, 180, 8}, t -> {
			if (t == 0) run(true);
			jump(t % 13 < 3);
			me(p -> p.setYRot(0));
		});
		context.waitTicks(100);
		garyUp();
		put(MX, Z, 0);
		both("my_bad", 80, 20, 0, t -> {
			if (t > 15 && t < 45) turn(-90, 0);
			if (t >= 45) turn(0, 25);
		});

		// Spring.
		both("melt", 240, 20, 0, t -> {
			if (t % 10 == 0) year(0.35 + 0.5 * t / 240);
			server(l -> s.simulate(1));
			garyUp();
			crouch(t % 8 < 4);
		});
		grow(60);
		context.waitTicks(200);
		server(l -> gary.snapTo(s.ox + GX, s.y, s.oz + Z, 0, 0));
		put(MX, 0, Z, 0);
		both("flood", 100, 10, 0, t -> {
			jump(t % 20 < 12);
			turn(t > 50 ? -90 : 0, 0);
			if (t < 40 && t % 6 == 0) wave();
		});

		// Summer.
		year(1.4);
		grow(300);
		server(l -> {
			for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 3; k++)
				if (s.get(x, h + k, z).is(ModBlocks.FLOODWATER)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
			for (int x = -11; x <= 11; x++) for (int z = -15; z <= 4; z++)
				if (Math.abs(x) >= 9 || z <= -13 || z >= 2) s.set(x, 0, z, ModBlocks.FLOODWATER.defaultBlockState());
		});
		put(MX, 0, Z, 0);
		both("drought", 100, 30, 0, t -> {
			if (t % 6 == 0) year(1.4 + 0.4 * t / 100);
			turn(t < 60 ? t * 24 : 0, 0);
			jump(t < 60 && t % 14 < 3);
		});
		both("lightning", 80, 5, 0, t -> {
			if (t == 20) server(l -> SeasonEngine.strike(l, s.ox + (int) Math.floor(GX), s.oz + (int) Z));
			if (t >= 23) turn(-90, 0);
			if (t == 24) jump(true);
			if (t == 27) jump(false);
			if (t == 40) server(l -> System.out.println("[fire] " + Wildfire.ignite(l, s.ox - 3, s.oz + 6, 2)));
		});
		put(-15, 0, 14, -90);
		server(l -> Wildfire.ignite(l, s.ox - 20, s.oz + 13, 2));
		act("fire_run", 110, 6, true, new double[]{6.2, 2.2, 0.8, 90, 6}, new double[]{5.6, 2.2, -0.8, 90, 6}, t -> {
			if (t == 0) run(true);
			jump(t % 13 < 3);
			me(p -> p.setYRot(-90));
			if (t % 5 == 0) server(l -> {
				ServerPlayer p = l.players().getFirst();
				int x = (int) Math.floor(p.getX()) - 5, z = (int) Math.floor(p.getZ());
				for (int d = -3; d <= 3; d += 2) Wildfire.ignite(l, x, z + d, 2);
			});
		});
		put(2.5, 9, -5.5, 0);
		act("wildfire", 460, 0, false, cam(0, 15, 30, 180, 14), cam(0, 14, 26, 180, 14), t -> {
			jump(t % 16 < 3);
			turn(t * 9, 0);
		});
		context.waitTicks(200);
		put(MX, 0, Z, 0);
		both("burned", 100, 15, 0, t -> {
			if (t < 30) turn(0, 0);
			if (t >= 30 && t < 65) turn(-90, 0);
			if (t >= 65) turn(0, 0);
		});
		year(1.95);
		server(l -> {
			for (int x = -48; x <= 48; x++) for (int z = -78; z <= 28; z++) for (int k = 0, h = Scene.hill(x, z); k < 14; k++)
				if (s.get(x, h + k, z).is(net.minecraft.tags.BlockTags.FIRE)) s.set(x, h + k, z, Blocks.AIR.defaultBlockState());
		});
		put(2.5, 9, -5.5, 0);
		act("regrowth", 200, 10, false, cam(2, 17, 32, 180, 14), cam(2, 17, 32, 180, 14), t -> {
			server(l -> s.simulate(1));
			jump(t % 16 < 3);
		});
		act("fall_again", 120, 10, false, cam(2, 17, 32, 180, 14), cam(2, 17, 32, 180, 14), t -> {
			if (t % 4 == 0) year(2.2 + 0.4 * t / 120);
			jump(t % 16 < 3);
		});
		server(l -> {
			for (int x = -3; x <= 9; x++) for (int z = 2; z <= 17; z++) for (int k = 0; k < 14; k++) s.set(x, k, z, Blocks.AIR.defaultBlockState());
		});
		put(MX, 0, Z, 0);
		both("bye", 100, 20, 0, t -> {
			if (t == 0) year(2.75);
			server(l -> s.simulate(1));
			if (t < 40 && t % 6 == 0) wave();
			jump(t >= 45 && t % 14 < 3);
		});
	}
}
