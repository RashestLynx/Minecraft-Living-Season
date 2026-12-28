import { ItemStack, ItemTypes } from "@minecraft/server";

/**
 * Packs cannot say which tool a block needs to drop something, so what tin ore drops is handed out here. Living Weapons
 * has every metal there is and does the same for all of them, so next to it nothing is left to do.
 */
const TIN = /^ls:(deepslate_)?tin_ore$/, TIERS = ["stone", "copper", "iron", "diamond", "netherite"];
let ours;
const mine = (id) => TIN.test(id) && (ours ??= !ItemTypes.get("ls:tin_ingot"));
const level = (tool, name) => tool?.getComponent("minecraft:enchantable")?.getEnchantment(name)?.level ?? 0;

export function mined(player, block, perm, tool) {
  if (!mine(perm.type.id) || player.getGameMode() === "Creative") return;
  if (!tool?.hasTag("minecraft:is_pickaxe") || !TIERS.some((t) => tool.hasTag(`minecraft:${t}_tier`))) return;
  // The game itself hands out the whole block for silk touch.
  if (level(tool, "silk_touch")) return;
  block.dimension.spawnItem(new ItemStack("ls:raw_tin", Math.max(1, Math.floor(Math.random() * (level(tool, "fortune") + 2)))), block.center());
}

export function blownUp(block, perm) {
  if (mine(perm.type.id) && Math.random() < 0.33) block.dimension.spawnItem(new ItemStack("ls:raw_tin"), block.center());
}
