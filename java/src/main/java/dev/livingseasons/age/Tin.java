package dev.livingseasons.age;

import dev.livingseasons.LivingSeasons;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.levelgen.GenerationStep;

import java.util.ArrayList;
import java.util.List;

/** Tin and bronze, for the Bronze Age. Living Weapons has every metal there is, these among them, so next to it nothing is needed here. */
public class Tin {
	public static final boolean OURS = !FabricLoader.getInstance().isModLoaded("living_weapons");
	public static final List<Block> ORES = new ArrayList<>();

	public static Item bronze() {
		return BuiltInRegistries.ITEM.getValue(LivingSeasons.id("bronze_ingot"));
	}

	private static void ore(String name, Block like) {
		Block b = Blocks.register(ResourceKey.create(Registries.BLOCK, LivingSeasons.id(name)), Block::new, Properties.ofFullCopy(like));
		Items.registerBlock(b);
		ORES.add(b);
	}

	public static void init() {
		if (!OURS) return;
		ore("tin_ore", Blocks.IRON_ORE);
		ore("deepslate_tin_ore", Blocks.DEEPSLATE_IRON_ORE);
		Item raw = StoneAge.item("raw_tin", Item::new, new Item.Properties()), bronze = StoneAge.item("bronze_ingot", Item::new, new Item.Properties());
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES, ResourceKey.create(Registries.PLACED_FEATURE, LivingSeasons.id("tin_ore")));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.NATURAL_BLOCKS).register(e -> ORES.forEach(e::accept));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS).register(e -> {
			e.accept(raw);
			e.accept(bronze);
		});
	}
}
