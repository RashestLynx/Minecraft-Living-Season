package dev.livingseasons.test;

import dev.livingseasons.SeasonConfig;
import dev.livingseasons.block.*;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.core.Tempest;
import dev.livingseasons.core.Tornado;
import dev.livingseasons.core.Weather;
import dev.livingseasons.net.SeasonPayload;
import dev.livingseasons.world.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Hurricanes, ice storms, the rainy season, icicles, puddles and mud, far thunder, and the instruments. */
public class TempestTest {
	private static void check(GameTestHelper h, boolean ok, String claim) {
		System.out.println("[tempest " + (ok ? "ok]   " : "FAIL] ") + claim);
		if (!ok) h.fail(Component.literal("not true: " + claim));
	}

	private static SeasonClock at(double year, boolean ice, float hurricane, float downpour) {
		return new SeasonClock(year, 0, 1, 0, false, false, 0, false, 0, false, false, false, 1, 1, 0, 0, ice, hurricane, downpour, 0);
	}

	/** Runs something under another sky, all in one tick, and puts everything back. */
	private static void under(SeasonClock clock, Runnable run) {
		SeasonClock was = SeasonClock.current;
		SeasonConfig config = SeasonConfig.INSTANCE;
		SeasonConfig.INSTANCE = new SeasonConfig();
		SeasonClock.current = clock;
		try {
			run.run();
		} finally {
			SeasonClock.current = was;
			SeasonConfig.INSTANCE = config;
		}
	}

	private static void biome(ServerLevel l, BlockPos o, String biome) {
		l.getServer().getCommands().performPrefixedCommand(l.getServer().createCommandSourceStack().withSuppressedOutput(),
			"fillbiome %d %d %d %d %d %d %s".formatted(o.getX(), Math.max(l.getMinY(), o.getY() - 8), o.getZ(), o.getX() + 8, o.getY() + 12, o.getZ() + 8, biome));
	}

	@GameTest
	public void aHurricaneHasAnEye(GameTestHelper h) {
		int years = 0;
		for (long y = 0; y < 400; y++) {
			double t = Tempest.hurricaneAt(y, 77);
			if (t < 0) continue;
			years++;
			if (t < 1.85 || t > 2.45) check(h, false, "late summer or early fall: " + t);
		}
		check(h, years > 160 && years < 240, "about every other year: " + years + " of 400");
		float first = 0, second = 0, jump = 0, last = 0;
		int calm = 0, dry = 0;
		for (int left = Tempest.HURRICANE; left >= 0; left--) {
			float f = Tempest.force(left);
			jump = Math.max(jump, Math.abs(f - last));
			last = f;
			if (left > Tempest.HURRICANE * 0.55) first = Math.max(first, f);
			else if (left < Tempest.HURRICANE * 0.45) second = Math.max(second, f);
			else if (f < Tempest.EYE) calm++;
			if (left > 100 && Tempest.rain(left) == 0) dry++;
		}
		check(h, first > 0.95 && second > 0.95 && calm > 1500 && calm < 5000, "two walls and a calm eye: " + first + " " + second + ", " + calm + " ticks of calm");
		check(h, dry == calm, "no rain in the eye: " + dry);
		check(h, jump < 0.17, "no jumps after it has begun: " + jump);
		check(h, Tempest.turn(Tempest.HURRICANE - 10) == 0 && Tempest.turn(10) == 180, "behind the eye the wind has turned round");
		check(h, Tempest.surge(Tempest.HURRICANE) == 0 && Tempest.surge(1) == 0 && Tempest.surge(Tempest.HURRICANE / 2) == 14, "the sea rises and falls");
		check(h, Tempest.hollow(Tempest.HURRICANE + 1000) > 10 && Tempest.hollow(Tempest.HURRICANE / 2) > 60, "the pressure falls before it comes");
		check(h, Tempest.mph(at(2, false, 1, 0), 1) > 95, "faster than any other wind: " + Tempest.mph(at(2, false, 1, 0), 1) + " mph");
		h.succeed();
	}

	/** The engine itself, from the first clouds to the clear sky after it. */
	@GameTest
	public void itPassesOverTheLand(GameTestHelper h) throws ReflectiveOperationException {
		ServerLevel l = h.getLevel();
		var weather = SeasonEngine.class.getDeclaredMethod("weather", ServerLevel.class);
		var publish = SeasonEngine.class.getDeclaredMethod("publish");
		weather.setAccessible(true);
		publish.setAccessible(true);
		boolean cycle = l.getGameRules().get(GameRules.ADVANCE_WEATHER);
		double year = SeasonClock.current.year();
		SeasonConfig config = SeasonConfig.INSTANCE;
		SeasonConfig.INSTANCE = new SeasonConfig();
		l.getGameRules().set(GameRules.ADVANCE_WEATHER, true, l.getServer());
		try {
			SeasonEngine.setYear(3.5);
			check(h, !SeasonEngine.setHurricane(l), "none in winter");
			SeasonEngine.setYear(2.0);
			double fair = SeasonEngine.pressure(l, h.absolutePos(BlockPos.ZERO), 0);
			check(h, SeasonEngine.setHurricane(l), "one in September");
			float strongest = 0, cover = 0, eye = 1, wettest = 0;
			double lowest = 2000, before = 0, after = 0;
			boolean early = false, thunder = false;
			for (int i = 0; i < 1200 + Tempest.HURRICANE + 5; i++) {
				weather.invoke(null, l);
				publish.invoke(null);
				SeasonClock c = SeasonClock.current;
				if (i < 1195) {
					early |= l.getLevelData().isRaining();
					cover = c.cover();
				}
				strongest = Math.max(strongest, c.hurricane());
				if (c.hurricane() > 0.05 && c.eye()) eye = Math.min(eye, c.rain());
				wettest = Math.max(wettest, c.rain());
				thunder |= l.getLevelData().isThundering();
				double deg = Math.toDegrees(Math.atan2(c.windZ(), c.windX()));
				if (i == 1200 + (int) (Tempest.HURRICANE * 0.4)) before = deg;
				if (i == 1200 + (int) (Tempest.HURRICANE * 0.6)) after = deg;
				if (i % 200 == 0) lowest = Math.min(lowest, SeasonEngine.pressure(l, h.absolutePos(BlockPos.ZERO), 0));
			}
			check(h, !early && cover > 0.9, "the clouds come first: " + cover);
			check(h, strongest > 0.95 && wettest > 0.9 && eye == 0 && thunder, "it rages, and rests in the eye: " + strongest + " " + wettest + " " + eye);
			double turned = Math.abs(((after - before) % 360 + 540) % 360 - 180);
			check(h, turned > 150, "the wind comes from the other side: " + turned);
			check(h, lowest < fair - 45, "the barometer bottoms out: " + fair + " to " + lowest);
			check(h, SeasonClock.current.hurricane() == 0 && !l.getLevelData().isRaining(), "and then it is over");
		} finally {
			SeasonEngine.setYear(year);
			SeasonEngine.setStorm(l, false, false);
			l.getGameRules().set(GameRules.ADVANCE_WEATHER, cycle, l.getServer());
			SeasonConfig.INSTANCE = config;
		}
		h.succeed();
	}

	@GameTest
	public void theSeaComesAshore(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(BlockPos.ZERO);
		biome(l, o, "beach");
		int sea = l.getSeaLevel(), x = o.getX() + 4, z = o.getZ() + 4;
		var chunk = l.getChunkAt(new BlockPos(x, 0, z));
		// The land of the test world is higher than its sea, so dig down to it.
		for (int y = sea; y < sea + 24; y++) l.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
		l.setBlock(new BlockPos(x, sea - 1, z), Blocks.SAND.defaultBlockState(), 2);
		under(at(2, false, 1, 0), () -> {
			boolean floods = Damp.flood(l, chunk, x, z, 14);
			check(h, floods, "the coast floods: sea " + sea + ", ground " + SnowPhysics.ground(l, x, z) + " " + l.getBlockState(new BlockPos(x, sea - 1, z)) + l.getBiome(new BlockPos(x, sea, z)).getRegisteredName());
			BlockState low = l.getBlockState(new BlockPos(x, sea, z)), high = l.getBlockState(new BlockPos(x, sea + 1, z));
			check(h, low.is(ModBlocks.FLOODWATER) && low.getValue(FloodwaterBlock.DEPTH) == 8 && high.is(ModBlocks.FLOODWATER) && high.getValue(FloodwaterBlock.DEPTH) == 6, "nearly two blocks deep: " + low + high);
			Damp.flood(l, chunk, x, z, 3);
			check(h, l.getBlockState(new BlockPos(x, sea + 1, z)).isAir() && l.getBlockState(new BlockPos(x, sea, z)).getValue(FloodwaterBlock.DEPTH) == 3, "it falls again");
			Damp.flood(l, chunk, x, z, 0);
			check(h, l.getBlockState(new BlockPos(x, sea, z)).isAir(), "and leaves nothing behind");
		});
		h.succeed();
	}

	@GameTest
	public void jungleHasARainySeason(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		SeasonClock july = at(1.4, false, 0, 0), january = at(3.4, false, 0, 0);
		int wet = 0, dry = 0;
		for (int d = 0; d < 300; d++) {
			boolean s = false, w = false, night = false;
			for (int t = 0; t < 24000; t += 250) {
				float f = Tempest.downpour(july, d * 24000L + t, 9);
				s |= f > 0.6;
				night |= f > 0 && (t < 5000 || t > 15000);
				w |= Tempest.downpour(january, d * 24000L + t, 9) > 0;
			}
			if (night) check(h, false, "only in the afternoon");
			if (s) wet++;
			if (w) dry++;
		}
		check(h, wet > 245 && dry > 5 && dry < 60, "daily in July, seldom in January: " + wet + " and " + dry + " of 300");
		check(h, Tempest.parch(january) > 0.8 && Tempest.parch(july) == 0, "the grass is yellow in January only");
		// Above the box that the tests stand in.
		BlockPos o = h.absolutePos(BlockPos.ZERO).above(20), p = o.offset(4, 6, 4);
		boolean rains = l.getLevelData().isRaining();
		for (String b : List.of("savanna", "jungle")) {
			biome(l, o, b);
			under(at(1.4, false, 0, 0.8F), () -> {
				check(h, Seasonal.tropic(l.getBiome(p).value()), b + " is one of them");
				check(h, l.isRainingAt(p) && l.getBiome(p).value().getPrecipitationAt(p, l.getSeaLevel()) == Biome.Precipitation.RAIN, "it pours in the " + b + ": sky " + l.canSeeSky(p) + ", light " + l.getBrightness(net.minecraft.world.level.LightLayer.SKY, p) + ", " + l.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p) + " at " + p + ", rain " + l.getBiome(p).value().getPrecipitationAt(p, l.getSeaLevel()));
			});
			under(at(1.4, false, 0, 0), () -> {
				l.getLevelData().setRaining(true);
				l.setRainLevel(1);
				check(h, !l.isRainingAt(p), "rain elsewhere leaves the " + b + " dry");
				l.getLevelData().setRaining(rains);
				l.setRainLevel(rains ? 1 : 0);
			});
			under(at(1.4, false, 0, -1), () -> check(h, !Seasonal.tropic(l.getBiome(p).value()), "unless it is switched off"));
		}
		biome(l, o, "desert");
		under(at(1.4, false, 0, 0.8F), () -> check(h, !l.isRainingAt(p), "a desert stays dry"));
		biome(l, o, "plains");
		h.succeed();
	}

	@GameTest
	public void freezingRainGlazesTheGround(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(0, 0, 0)).above(20);
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) l.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		l.setBlock(o.offset(2, 0, 2), Blocks.DIRT_PATH.defaultBlockState(), 2);
		l.setBlock(o.offset(6, 1, 6), Blocks.TORCH.defaultBlockState(), 2);
		biome(l, o.below(6), "plains");
		boolean rains = l.getLevelData().isRaining();
		l.getLevelData().setRaining(true);
		try {
			under(at(2.95, true, 0, 0), () -> {
				BlockPos a = o.offset(1, 1, 1), path = o.offset(2, 1, 2);
				check(h, l.getBiome(a).value().getPrecipitationAt(a, l.getSeaLevel()) == Biome.Precipitation.RAIN, "rain, not snow");
				for (BlockPos p : List.of(a, path)) Damp.soak(l, SeasonClock.current, l.getChunkAt(p), p.getX(), p.getZ());
				check(h, l.getBlockState(a).is(ModBlocks.GLAZE) && !l.getBlockState(a).getValue(GlazeBlock.LOW), "ice on the ground: " + l.getBlockState(a));
				check(h, l.getBlockState(path).is(ModBlocks.GLAZE) && l.getBlockState(path).getValue(GlazeBlock.LOW), "and on a path: " + l.getBlockState(path));
				var pig = EntityType.PIG.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				pig.setPos(a.getX() + 0.5, a.getY(), a.getZ() + 0.5);
				pig.setOnGround(true);
				check(h, pig.getBlockPosBelowThatAffectsMyMovement().equals(a), "it is what you walk on");
				pig.setShiftKeyDown(true);
				check(h, !pig.getBlockPosBelowThatAffectsMyMovement().equals(a), "unless you sneak");
				int layers = SnowPhysics.depth(l, a.getX(), a.getZ());
				check(h, layers == 0, "ice is no snow: " + layers);
			});
			under(at(0.5, false, 0, 0), () -> {
				BlockPos a = o.offset(1, 1, 1);
				for (int i = 0; i < 600 && l.getBlockState(a).is(ModBlocks.GLAZE); i++) l.getBlockState(a).randomTick(l, a, l.random);
				check(h, l.getBlockState(a).isAir(), "it melts");
			});
		} finally {
			l.getLevelData().setRaining(rains);
		}
		int ice = 0;
		var random = net.minecraft.util.RandomSource.create(4);
		for (int i = 0; i < 1000; i++) if (Tempest.iceStorm(at(2.95, false, 0, 0), new Weather.Spell(true, false, false, false, 9000), random)) ice++;
		check(h, ice > 180 && ice < 320 && !Tempest.icy(at(1.5, false, 0, 0)) && !Tempest.icy(at(3.4, false, 0, 0)), "one storm in four at the edge of winter: " + ice);
		// The light of the torch takes a moment.
		h.runAfterDelay(20, () -> {
			BlockPos lit = o.offset(5, 1, 6);
			under(at(2.95, true, 0, 0), () -> Damp.glaze(l, lit));
			check(h, l.getBlockState(lit).isAir(), "not next to a torch");
			h.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void iciclesGrowAndFall(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(4, 0, 4)).above(24);
		// A roof with an open edge.
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) l.setBlock(o.offset(x, 6, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) l.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
		biome(l, o.offset(-4, 0, -4), "plains");
		int[] hung = {0};
		BlockPos under = o.offset(1, 5, 1);
		under(at(3.3, false, 0, 0), () -> {
			for (int i = 0; i < 40; i++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (Icicles.hang(l, o.getX() + x, o.getY() + 7, o.getZ() + z, 1)) hung[0]++;
			check(h, l.getBlockState(o.offset(0, 5, 0)).isAir(), "none in the middle of the roof");
			// Some spots never have one, so hang this one by hand.
			l.setBlock(under, ModBlocks.ICICLE.defaultBlockState(), 2);
			for (int i = 0; i < 400; i++) l.getBlockState(under).randomTick(l, under, l.random);
			check(h, l.getBlockState(under).is(ModBlocks.ICICLE) && l.getBlockState(under).getValue(IcicleBlock.SIZE) == 3, "it grows long: " + l.getBlockState(under));
		});
		check(h, hung[0] > 0, "they hang from the edge: " + hung[0]);
		var cow = EntityType.COW.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		cow.setNoAi(true);
		cow.snapTo(under.getX() + 0.5, o.getY() + 1, under.getZ() + 0.5);
		l.addFreshEntity(cow);
		float full = cow.getHealth();
		IcicleBlock.drop(l, under);
		check(h, l.getBlockState(under).isAir() && !l.getEntitiesOfClass(FallingBlockEntity.class, new AABB(under).inflate(1)).isEmpty(), "it lets go");
		h.runAfterDelay(40, () -> {
			check(h, cow.getHealth() < full, "and hurts whoever is below: " + full + " to " + cow.getHealth());
			check(h, l.getBlockState(o.offset(1, 1, 1)).isAir(), "and is gone");
			cow.discard();
			h.succeed();
		});
	}

	@GameTest
	public void rainMakesPuddlesAndMud(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(BlockPos.ZERO).above(28);
		for (int x = -1; x < 9; x++) for (int z = -1; z < 9; z++) l.setBlock(o.offset(x, 0, z), (x < 2 ? Blocks.DIRT_PATH : x < 4 ? Blocks.COARSE_DIRT : Blocks.STONE).defaultBlockState(), 2);
		biome(l, o.below(6), "plains");
		boolean rains = l.getLevelData().isRaining();
		l.getLevelData().setRaining(true);
		int[] n = new int[2];
		try {
			under(at(0.5, false, 0, 0), () -> {
				for (int i = 0; i < 3; i++) for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) Damp.soak(l, SeasonClock.current, l.getChunkAt(o.offset(x, 0, z)), o.getX() + x, o.getZ() + z);
				for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
					if (l.getBlockState(o.offset(x, 0, z)).is(ModBlocks.MUDDY_GROUND)) n[0]++;
					if (x >= 4 && l.getBlockState(o.offset(x, 1, z)).is(ModBlocks.PUDDLE)) n[1]++;
				}
			});
		} finally {
			l.getLevelData().setRaining(rains);
		}
		int spots = 0;
		for (int x = 4; x < 8; x++) for (int z = 0; z < 8; z++) if (Damp.puddles(o.getX() + x, o.getZ() + z)) spots++;
		check(h, n[0] == 32, "paths and bare dirt turn to mud: " + n[0]);
		check(h, n[1] == spots, "puddles where water gathers: " + n[1] + " of " + spots);
		double many = 0;
		for (int x = 0; x < 200; x++) for (int z = 0; z < 200; z++) if (Damp.puddles(x, z)) many++;
		check(h, many / 40000 > 0.04 && many / 40000 < 0.25, "not everywhere: " + many / 40000);
		check(h, ModBlocks.MUDDY_GROUND.getSpeedFactor() < 0.7F, "mud holds your feet");
		l.getLevelData().setRaining(false);
		under(at(1.2, false, 0, 0), () -> {
			BlockPos path = o, coarse = o.offset(3, 0, 0), pool = o.offset(5, 1, 5);
			l.setBlock(pool, ModBlocks.PUDDLE.defaultBlockState(), 2);
			for (BlockPos p : List.of(path, coarse, pool)) for (int i = 0; i < 400; i++) l.getBlockState(p).randomTick(l, p, l.random);
			check(h, l.getBlockState(path).is(Blocks.DIRT_PATH) && l.getBlockState(coarse).is(Blocks.COARSE_DIRT) && l.getBlockState(pool).isAir(), "the sun dries it all: " + l.getBlockState(path) + l.getBlockState(coarse) + l.getBlockState(pool));
		});
		l.getLevelData().setRaining(rains);
		h.succeed();
	}

	@GameTest
	public void hilltopsDrawLightning(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(4, 0, 4));
		// The one of the game itself is always in creative mode.
		var p = net.fabricmc.fabric.api.entity.FakePlayer.get(l);
		p.setGameMode(GameType.SURVIVAL);
		boolean rains = l.getLevelData().isRaining();
		l.getLevelData().setRaining(true);
		l.setRainLevel(1);
		biome(l, o.above(38).offset(-4, 0, -4), "plains");
		try {
			under(at(1.2, false, 0, 0), () -> {
				BlockPos top = o.above(40);
				for (int dx = -32; dx <= 32; dx += 16) for (int dz = -32; dz <= 32; dz += 16) l.getChunk(top.getX() + dx >> 4, top.getZ() + dz >> 4);
				l.setBlock(top, Blocks.STONE.defaultBlockState(), 2);
				p.setPos(top.getX() + 0.5, top.getY() + 1, top.getZ() + 0.5);
				check(h, Exposed.is(l, p), "on top of a peak it is dangerous: rain " + Seasonal.rain(l, top.above()) + ", mode " + p.gameMode() + ", at " + p.position() + ", height " + l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, top.getX(), top.getZ()) + ", around " + l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, top.getX() + 24, top.getZ()) + " " + l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, top.getX(), top.getZ() + 12));
				p.setShiftKeyDown(true);
				check(h, !Exposed.is(l, p), "crouching helps");
				p.setShiftKeyDown(false);
				l.setBlock(top.above(5), Blocks.STONE.defaultBlockState(), 2);
				check(h, !Exposed.is(l, p), "and so does a roof");
				l.setBlock(top.above(5), Blocks.AIR.defaultBlockState(), 2);
				l.setBlock(top, Blocks.AIR.defaultBlockState(), 2);
				p.setGameMode(GameType.CREATIVE);
				check(h, !Exposed.is(l, p), "nobody in creative mode is hit");
			});
		} finally {
			l.getLevelData().setRaining(rains);
			l.setRainLevel(rains ? 1 : 0);
		}
		h.succeed();
	}

	private static BlockState looks(ServerLevel l, BlockPos p) {
		l.getBlockState(p).tick(l, p, l.random);
		return l.getBlockState(p);
	}

	@GameTest
	public void theInstrumentsReadTheWeather(GameTestHelper h) {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(4, 0, 4)).above(44), vane = o.above(), sock = o.offset(2, 1, 0), siren = o.offset(-2, 1, 0);
		for (int x = -3; x <= 3; x++) l.setBlock(o.offset(x, 0, 0), Blocks.STONE.defaultBlockState(), 2);
		l.setBlock(vane, ModBlocks.WEATHER_VANE.defaultBlockState(), 2);
		l.setBlock(sock, ModBlocks.WINDSOCK.defaultBlockState(), 2);
		l.setBlock(siren, ModBlocks.STORM_SIREN.defaultBlockState(), 2);
		Tornado was = Tornado.current;
		// The wind goes to the south, so it comes from the north.
		under(new SeasonClock(2.0, 0, 0, 1, false, false, 0, false, 0, false, false, false, 1, 1, 0, 0, false, 1, 0, 0), () -> {
			Tornado.current = null;
			check(h, looks(l, vane).getValue(WeatherVaneBlock.POINTS) == 0, "the vane points to where the wind comes from");
			check(h, looks(l, sock).getValue(WindsockBlock.LIFT) == 3, "in a hurricane the sock stands straight");
			check(h, l.getBlockState(vane).getAnalogOutputSignal(l, vane, Direction.NORTH) > 11, "a strong wind gives a strong signal");
			check(h, looks(l, siren).getValue(StormSirenBlock.ON) && l.getSignal(siren, Direction.UP) == 15, "the siren howls in a hurricane");
		});
		under(new SeasonClock(1.2, 0, -1, 0, false), () -> {
			looks(l, vane);
			check(h, l.getBlockState(vane).getValue(WeatherVaneBlock.POINTS) == 4 || WeatherVaneBlock.wind(l, vane) < 0.04, "a wind that goes west comes from the east");
			Tornado.current = null;
			check(h, !looks(l, siren).getValue(StormSirenBlock.ON), "the siren stops");
			Tornado.current = new Tornado(siren.getX() + 150, siren.getZ(), 0, 0, 1000, 5000, 3, false, 0);
			check(h, looks(l, siren).getValue(StormSirenBlock.ON), "it howls for a tornado nearby");
			Tornado.current = new Tornado(siren.getX() + 900, siren.getZ(), 0, 0, 1000, 5000, 3, false, 0);
			check(h, !looks(l, siren).getValue(StormSirenBlock.ON), "not for one far away");
			Tornado.current = null;
			l.setBlock(siren.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
			check(h, looks(l, siren).getValue(StormSirenBlock.ON), "and for a drill");
			l.setBlock(siren.north(), Blocks.AIR.defaultBlockState(), 3);
			looks(l, siren);
		});
		Tornado.current = was;
		check(h, BarometerBlock.needle(1022) == 8 && BarometerBlock.needle(950) == 0 && BarometerBlock.needle(1003) == 4, "the needle covers it all");
		h.succeed();
	}

	/** It falls long before the clouds are there. */
	@GameTest
	public void theBarometerWarnsEarly(GameTestHelper h) throws ReflectiveOperationException {
		ServerLevel l = h.getLevel();
		BlockPos o = h.absolutePos(new BlockPos(4, 2, 4));
		var timer = SeasonEngine.class.getDeclaredField("stormTimer");
		timer.setAccessible(true);
		double year = SeasonClock.current.year();
		boolean cycle = l.getGameRules().get(GameRules.ADVANCE_WEATHER);
		try {
			l.getGameRules().set(GameRules.ADVANCE_WEATHER, true, l.getServer());
			SeasonEngine.setYear(0.5);
			timer.setInt(null, 30000);
			double far = SeasonEngine.pressure(l, o, 0);
			timer.setInt(null, 5000);
			double soon = SeasonEngine.pressure(l, o, 0);
			check(h, soon < far - 5, "five minutes before the storm it has fallen: " + far + " to " + soon);
			check(h, SeasonEngine.pressure(l, o, 1200) < soon - 0.4, "and it goes on falling");
			check(h, Weather.BUILD < 5000, "the clouds are not there yet");
		} finally {
			SeasonEngine.setYear(year);
			SeasonEngine.setStorm(l, false, false);
			l.getGameRules().set(GameRules.ADVANCE_WEATHER, cycle, l.getServer());
		}
		h.succeed();
	}

	@GameTest
	public void theClientHearsOfItAll(GameTestHelper h) {
		SeasonClock c = new SeasonClock(2.0, 0, 0, 1, false, false, 0, false, 0, false, false, false, 1, 1, 0, 0, true, 0.7F, 0.4F, 0.6F);
		var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
		SeasonPayload.CODEC.encode(buf, SeasonPayload.of(c));
		SeasonClock back = SeasonPayload.CODEC.decode(buf).clock();
		check(h, back.ice() && back.hurricane() == 0.7F && back.downpour() == 0.4F && back.flashes() == 0.6F && buf.readableBytes() == 0, "nothing is lost on the way: " + back);
		check(h, back.advance(1).hurricane() == 0.7F && back.advance(1).ice(), "nor from one tick to the next");
		h.succeed();
	}
}
