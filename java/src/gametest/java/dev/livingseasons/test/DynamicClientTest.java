package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.client.SeasonScreen;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.item.Almanac;
import dev.livingseasons.world.SeasonEngine;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.HashSet;
import java.util.Set;

/** Rain ends a drought, seasons come early or late, and the almanac and the settings say so. */
public class DynamicClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(8);
			mc.options.framerateLimit().set(30);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(mc -> mc.options.hideGui = true);
			world.getServer().runOnServer(server -> {
				ServerLevel l = server.overworld();
				SeasonConfig.INSTANCE = new SeasonConfig();
				SeasonEngine.setSpeed(0);
				l.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
				l.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
				l.setDayTime(4000);
				var p = l.players().getFirst();
				p.setGameMode(GameType.SPECTATOR);
				Set<String> early = new HashSet<>();
				StringBuilder said = new StringBuilder();
				for (int i = 0; i < 12; i++) {
					SeasonEngine.setYear(i % 4 + 0.5);
					float off = SeasonClock.current.early();
					if (Math.abs(off) > 0.2) throw new AssertionError("too early or late: " + off);
					early.add("%.2f".formatted(off));
					for (var page : Almanac.pages(l, p)) if (page.getString().startsWith("What to expect")) said.append(page.getString().replace('\n', ' ')).append(" / ");
				}
				System.out.println("[dynamic] " + early + " " + said);
				if (early.size() < 6 || !said.toString().contains(" came ") || !said.toString().contains("It is a ")) throw new AssertionError("the seasons are all alike");
				SeasonEngine.setYear(1.8);
				SeasonEngine.setStorm(l, false, false);
				p.teleportTo(l, p.getX(), p.getY() + 8, p.getZ(), Set.of(), 0, 30, true);
			});
			context.waitTicks(160);
			context.takeScreenshot("dynamic_drought");
			double dry = context.computeOnClient(mc -> SeasonClock.current.drought());
			world.getServer().runOnServer(server -> {
				SeasonEngine.setStorm(server.overworld(), true, false);
				SeasonEngine.setSpeed(60);
			});
			context.waitTicks(220);
			world.getServer().runOnServer(server -> {
				SeasonEngine.setSpeed(0);
				SeasonEngine.setStorm(server.overworld(), false, false);
			});
			context.waitTicks(160);
			context.takeScreenshot("dynamic_after_rain");
			double wet = context.computeOnClient(mc -> SeasonClock.current.drought());
			System.out.println("[dynamic] drought " + dry + " then " + wet);
			if (dry < 0.9 || wet > 0.3) throw new AssertionError("rain does not end the drought: " + dry + " " + wet);
			// A rainbow stays where it is while you walk.
			context.runOnClient(mc -> dev.livingseasons.client.SkyLights.rainbowNow());
			world.getServer().runOnServer(server -> {
				var p = server.overworld().players().getFirst();
				p.teleportTo(server.overworld(), p.getX(), p.getY(), p.getZ(), Set.of(), 90, -12, true);
			});
			context.waitTicks(40);
			var bow = context.computeOnClient(mc -> dev.livingseasons.client.SkyLights.rainbowAt());
			if (bow == null) throw new AssertionError("no rainbow");
			double px = context.computeOnClient(mc -> mc.player.getX()), pz = context.computeOnClient(mc -> mc.player.getZ());
			float yaw = (float) Math.toDegrees(Math.atan2(-(bow.x - px), bow.z - pz));
			world.getServer().runOnServer(server -> {
				var p = server.overworld().players().getFirst();
				p.teleportTo(server.overworld(), p.getX(), p.getY(), p.getZ(), Set.of(), yaw, -12, true);
			});
			context.waitTicks(10);
			for (int i = 0; i < 3; i++) {
				context.takeScreenshot("dynamic_rainbow_" + i);
				world.getServer().runOnServer(server -> {
					var p = server.overworld().players().getFirst();
					p.teleportTo(server.overworld(), p.getX() - 3, p.getY(), p.getZ() + 25, Set.of(), yaw, -12, true);
				});
				context.waitTicks(30);
				if (!bow.equals(context.computeOnClient(mc -> dev.livingseasons.client.SkyLights.rainbowAt()))) throw new AssertionError("the rainbow wandered off");
			}
			// And one shines in the eye of a hurricane, without anybody asking for it.
			world.getServer().runOnServer(server -> {
				SeasonEngine.setYear(2.1);
				SeasonEngine.hurricaneAt(server.overworld(), 0.38);
			});
			context.waitTicks(140);
			if (context.computeOnClient(mc -> mc.level.getRainLevel(1)) < 0.5F) throw new AssertionError("no rain in the hurricane");
			world.getServer().runOnServer(server -> SeasonEngine.hurricaneAt(server.overworld(), 0.48));
			context.waitTicks(330);
			context.takeScreenshot("dynamic_rainbow_in_the_eye");
			if (context.computeOnClient(mc -> dev.livingseasons.client.SkyLights.rainbowAt()) == null) throw new AssertionError("no rainbow in the eye");
			context.runOnClient(mc -> {
				mc.options.hideGui = false;
				mc.setScreen(new SeasonScreen(null));
			});
			context.waitTicks(3);
			context.takeScreenshot("dynamic_settings_land");
			context.runOnClient(mc -> {
				SeasonScreen s = new SeasonScreen(null);
				s.init(320, 240);
				for (var c : s.children()) if (c instanceof AbstractWidget b && (b.getY() < 0 || b.getY() + b.getHeight() > 240 || b.getX() < 0 || b.getX() + b.getWidth() > 320)) throw new AssertionError(b.getMessage().getString() + " does not fit");
				mc.setScreen(null);
			});
		}
	}
}
