package dev.livingseasons.world;

import dev.livingseasons.core.SeasonClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class Seasonal {
	/** Jungles and savannas, on both sides. A biome does not know its own name, so they are looked up once for every world. */
	private static final Set<Biome> TROPICS = ConcurrentHashMap.newKeySet();

	/** Temperate places have seasons. Deserts, savannas, jungles, badlands and other dimensions do not. */
	public static boolean is(Biome biome) {
		return biome.hasPrecipitation() && biome.getBaseTemperature() < 0.95F;
	}

	/** Where the wind has sand to pick up. */
	public static boolean sandy(net.minecraft.core.Holder<Biome> biome) {
		return biome.is(net.minecraft.world.level.biome.Biomes.DESERT) || biome.is(BiomeTags.IS_BADLANDS);
	}

	public static void learn(RegistryAccess access) {
		var biomes = access.lookupOrThrow(Registries.BIOME);
		for (var tag : java.util.List.of(BiomeTags.IS_JUNGLE, BiomeTags.IS_SAVANNA)) biomes.getTagOrEmpty(tag).forEach(b -> {
			// A high plateau or a bamboo grove with seasons of its own keeps them.
			if (!is(b.value())) TROPICS.add(b.value());
		});
	}

	public static void forget() {
		TROPICS.clear();
	}

	/** Has this land a rainy season and a dry one? Not while they are switched off. */
	public static boolean tropic(Biome biome) {
		return SeasonClock.current.downpour() >= 0 && TROPICS.contains(biome);
	}

	/** How hard it rains or snows in this land right now, whether or not there is a roof over it. */
	public static float rain(Level level, BlockPos at) {
		return tropic(level.getBiome(at).value()) ? SeasonClock.current.downpour() : level.getLevelData().isRaining() ? SeasonClock.current.rain() : 0;
	}
}
