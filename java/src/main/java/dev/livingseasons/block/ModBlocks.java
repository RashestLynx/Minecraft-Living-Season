package dev.livingseasons.block;

import dev.livingseasons.LivingSeasons;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.function.Function;

public class ModBlocks {
	public static final Block LEAF_PILE = register("leaf_pile", LeafPileBlock::new, Properties.of().mapColor(MapColor.COLOR_ORANGE)
		.replaceable().forceSolidOff().noOcclusion().noCollision().strength(0.1F).sound(SoundType.GRASS).ignitedByLava().pushReaction(PushReaction.DESTROY));
	/** A snow layer with a tuft of grass still poking out of it. */
	public static final Block SNOWY_GRASS = register("snowy_grass", SnowyGrassBlock::new, Properties.of().mapColor(MapColor.SNOW)
		.replaceable().forceSolidOff().randomTicks().strength(0.1F).sound(SoundType.SNOW).noLootTable().pushReaction(PushReaction.DESTROY));
	public static final Block THIN_ICE = register("thin_ice", ThinIceBlock::new, Properties.of().mapColor(MapColor.ICE)
		.friction(0.98F).strength(0.2F).sound(SoundType.GLASS).noOcclusion().noLootTable());
	public static final Block GLACIER = register("glacier", GlacierBlock::new, Properties.of().mapColor(MapColor.ICE)
		.friction(0.98F).strength(0.8F).sound(SoundType.GLASS).noLootTable());
	/** Not solid to the game's height maps, like snow, so the land under a dune can always be found. */
	public static final Block DUNE_SAND = register("dune_sand", DuneSandBlock::new, Properties.of().mapColor(MapColor.SAND)
		.forceSolidOff().strength(0.5F).sound(SoundType.SAND));
	public static final Block FLOODWATER = register("floodwater", FloodwaterBlock::new, Properties.of().mapColor(MapColor.WATER)
		.replaceable().forceSolidOff().noCollision().strength(100F).noLootTable().sound(SoundType.EMPTY).pushReaction(PushReaction.DESTROY));
	public static final Block WILDFIRE = register("wildfire", WildfireBlock::new, Properties.of().mapColor(MapColor.FIRE)
		.replaceable().noCollision().instabreak().lightLevel(s -> 15).sound(SoundType.WOOL).noLootTable().pushReaction(PushReaction.DESTROY));
	public static final Block BURNED_GROUND = register("burned_ground", BurnedGroundBlock::new, Properties.of().mapColor(MapColor.TERRACOTTA_BLACK)
		.strength(0.5F).sound(SoundType.GRAVEL));

	/** Hangs on a wall, or is held in the hand. */
	public static final Block THERMOMETER = register("thermometer", ThermometerBlock::new, Properties.of().mapColor(MapColor.WOOD).strength(0.3F).sound(SoundType.WOOD).noOcclusion().noCollision().pushReaction(PushReaction.DESTROY));
	public static final Block HELD_LIGHT = register("held_light", HeldLightBlock::new, Properties.of()
		.replaceable().forceSolidOff().noCollision().instabreak().noOcclusion().lightLevel(s -> s.getValue(HeldLightBlock.LEVEL)).noLootTable().sound(SoundType.EMPTY).pushReaction(PushReaction.DESTROY));

	/** What freezing rain leaves on the ground. */
	public static final Block GLAZE = register("glaze", GlazeBlock::new, Properties.of().mapColor(MapColor.ICE).friction(0.97F)
		.replaceable().forceSolidOff().noCollision().noOcclusion().randomTicks().instabreak().sound(SoundType.GLASS).noLootTable().pushReaction(PushReaction.DESTROY));
	private static final SoundType SPLASHES = new SoundType(0.6F, 1.2F, SoundEvents.GENERIC_SPLASH, SoundEvents.GENERIC_SWIM, SoundEvents.GENERIC_SPLASH, SoundEvents.GENERIC_SPLASH, SoundEvents.GENERIC_SPLASH);
	public static final Block PUDDLE = register("puddle", PuddleBlock::new, Properties.of().mapColor(MapColor.WATER)
		.replaceable().forceSolidOff().noCollision().noOcclusion().randomTicks().instabreak().sound(SPLASHES).noLootTable().pushReaction(PushReaction.DESTROY));
	public static final Block MUDDY_GROUND = register("muddy_ground", MuddyGroundBlock::new, Properties.of().mapColor(MapColor.TERRACOTTA_CYAN)
		.randomTicks().strength(0.5F).speedFactor(0.6F).sound(SoundType.MUD));
	public static final Block ICICLE = register("icicle", IcicleBlock::new, Properties.of().mapColor(MapColor.ICE)
		.forceSolidOff().noCollision().noOcclusion().randomTicks().instabreak().sound(SoundType.GLASS).noLootTable().pushReaction(PushReaction.DESTROY));
	public static final Block WEATHER_VANE = register("weather_vane", WeatherVaneBlock::new, instrument(MapColor.COLOR_ORANGE, SoundType.COPPER));
	public static final Block WINDSOCK = register("windsock", WindsockBlock::new, instrument(MapColor.COLOR_ORANGE, SoundType.WOOL));
	/** Hangs on a wall, like the thermometer. */
	public static final Block BAROMETER = register("barometer", BarometerBlock::new, instrument(MapColor.WOOD, SoundType.WOOD));
	public static final Block STORM_SIREN = register("storm_siren", StormSirenBlock::new, Properties.of().mapColor(MapColor.COLOR_RED).strength(2).sound(SoundType.METAL).noOcclusion());

	private static Properties instrument(MapColor color, SoundType sound) {
		return Properties.of().mapColor(color).strength(0.3F).sound(sound).noOcclusion().noCollision().pushReaction(PushReaction.DESTROY);
	}

	/** Ice or water that only lies on top of the ground. Nothing has to be put back once it is gone. */
	public static boolean film(BlockState s) {
		return s.is(GLAZE) || s.is(PUDDLE);
	}

	/** Leaves that turn and drop in fall. */
	public static final TagKey<Block> DECIDUOUS = tag("deciduous_leaves");
	/** Plants that do not grow while it is winter. */
	public static final TagKey<Block> WINTER_DORMANT = tag("winter_dormant");
	/** Roofing strong enough to hold any amount of snow. */
	public static final TagKey<Block> SNOW_PROOF_ROOF = tag("snow_proof_roof");
	/** Natural ground, never treated as a roof. */
	public static final TagKey<Block> NATURAL_GROUND = tag("natural_ground");

	/** The light somebody carries: as good as air to everything that falls or grows. */
	public static final TagKey<Block> CARRIED_LIGHT = tag("carried_light");

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, LivingSeasons.id(name));
	}

	private static Block register(String name, Function<Properties, Block> factory, Properties props) {
		return Blocks.register(ResourceKey.create(Registries.BLOCK, LivingSeasons.id(name)), factory, props);
	}

	public static void init() {
		Items.registerBlock(LEAF_PILE);
		Items.registerBlock(THIN_ICE);
		Items.registerBlock(GLACIER);
		Items.registerBlock(BURNED_GROUND);
		Items.registerBlock(DUNE_SAND);
		Items.registerBlock(THERMOMETER);
		for (Block b : new Block[]{WEATHER_VANE, WINDSOCK, BAROMETER, STORM_SIREN, ICICLE, MUDDY_GROUND}) Items.registerBlock(b);
		// The storage pot was one of ours until version 3.0.0. What people kept in it is in a barrel now, see BlockEntityMixin.
		BuiltInRegistries.BLOCK.addAlias(LivingSeasons.id("storage_pot"), Identifier.withDefaultNamespace("barrel"));
		BuiltInRegistries.ITEM.addAlias(LivingSeasons.id("storage_pot"), Identifier.withDefaultNamespace("barrel"));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.NATURAL_BLOCKS).register(e -> {
			e.accept(LEAF_PILE);
			e.accept(THIN_ICE);
			e.accept(GLACIER);
			e.accept(BURNED_GROUND);
			e.accept(DUNE_SAND);
			e.accept(ICICLE);
			e.accept(MUDDY_GROUND);
		});
	}
}
