package dev.livingseasons.item;

import dev.livingseasons.LivingSeasons;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.equipment.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Ordinary armor lined with wool, clothes for the desert, and how warm somebody is. */
public class WarmArmor {
	public static final TagKey<Item> WARM = TagKey.create(Registries.ITEM, LivingSeasons.id("warm_armor"));
	public static final TagKey<Item> HAND_WARMERS = TagKey.create(Registries.ITEM, LivingSeasons.id("hand_warmers"));
	private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final List<Item> ALL = new ArrayList<>();

	public static void init() {
		set("leather", ArmorMaterials.LEATHER);
		set("copper", ArmorMaterials.COPPER);
		set("iron", ArmorMaterials.IRON);
		set("golden", ArmorMaterials.GOLD);
		set("diamond", ArmorMaterials.DIAMOND);
		set("netherite", ArmorMaterials.NETHERITE);
		desert();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.COMBAT).register(e -> ALL.forEach(e::accept));
	}

	/** Same protection, durability and enchanting as the plain armor. */
	private static void set(String name, ArmorMaterial m) {
		var asset = ResourceKey.create(EquipmentAssets.ROOT_ID, LivingSeasons.id("warm_" + m.assetId().identifier().getPath()));
		ArmorMaterial warm = new ArmorMaterial(m.durability(), m.defense(), m.enchantmentValue(), m.equipSound(), m.toughness(), m.knockbackResistance(), m.repairIngredient(), asset);
		for (ArmorType type : new ArmorType[]{ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
			Item.Properties p = new Item.Properties().humanoidArmor(warm, type);
			if (m == ArmorMaterials.NETHERITE) p.fireResistant();
			ALL.add(Items.registerItem(ResourceKey.create(Registries.ITEM, LivingSeasons.id("warm_" + name + "_" + type.getName())), Item::new, p));
		}
	}

	/** Against the sand and the sun. A tank top and shorts are cooler than nothing at all, and so is a straw hat. */
	private static void desert() {
		ArmorMaterial m = new ArmorMaterial(12, Map.of(ArmorType.HELMET, 1, ArmorType.CHESTPLATE, 2, ArmorType.LEGGINGS, 2, ArmorType.BOOTS, 1), 12, SoundEvents.ARMOR_EQUIP_LEATHER, 0, 0,
			TagKey.create(Registries.ITEM, LivingSeasons.id("repairs/desert")), ResourceKey.create(EquipmentAssets.ROOT_ID, LivingSeasons.id("desert")));
		for (ArmorType type : new ArmorType[]{ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
			Item i = Items.registerItem(ResourceKey.create(Registries.ITEM, LivingSeasons.id("desert_" + type.getName())), Item::new, new Item.Properties().humanoidArmor(m, type));
			Heat.cool(i, 0.15F);
			ALL.add(i);
		}
		// Seen on the head as the thing it is, with its brim, so it has no layer of its own.
		Item hat = Items.registerItem(ResourceKey.create(Registries.ITEM, LivingSeasons.id("straw_hat")), Item::new, new Item.Properties().durability(80).repairable(Items.WHEAT)
			.component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).build()));
		Heat.cool(hat, 0.3F);
		ALL.add(hat);
	}

	public static boolean holdsTorch(LivingEntity e) {
		return e.getMainHandItem().is(HAND_WARMERS) || e.getOffhandItem().is(HAND_WARMERS);
	}

	/** How much of the cold is kept out. A full warm set makes warmth last ten times as long; with a torch in hand as well it never runs out. */
	public static float protection(LivingEntity e) {
		float w = holdsTorch(e) && !e.isUnderWater() ? 0.25F : 0;
		for (EquipmentSlot slot : WORN) {
			ItemStack s = e.getItemBySlot(slot);
			if (s.is(WARM)) w += 0.225F;
			else if (s.is(ItemTags.FREEZE_IMMUNE_WEARABLES)) w += 0.1125F;
		}
		return Math.min(1, w);
	}
}
