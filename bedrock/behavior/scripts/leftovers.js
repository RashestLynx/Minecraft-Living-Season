import { world, system } from "@minecraft/server";
import { later } from "./later.js";

/**
 * What versions before 3.0.0 left behind in a world. A storage pot kept its things in an unseen helper: that becomes a
 * barrel with everything in it. Food had a date in the line under its name: it is taken off, so that old food stacks with new.
 */
const STORE = "ls:pot_store", MARK = "\u00a7r\u00a77Spoils ";

const boxOf = (thing) => {
  try {
    return thing?.getComponent("minecraft:inventory")?.container;
  } catch (e) {
    return undefined;
  }
};

/** Takes the dates off everything in there. */
export function undate(box) {
  for (let i = 0; i < (box?.size ?? 0); i++) {
    const s = box.getItem(i), lore = s?.getLore();
    if (!lore?.some((l) => l.startsWith(MARK))) continue;
    s.setLore(lore.filter((l) => !l.startsWith(MARK)));
    box.setItem(i, s);
  }
}

/** The barrel is there and holds everything before the helper goes. */
export function unpack(store) {
  if (!store?.isValid || store.typeId !== STORE) return;
  const { x, y, z } = store.location, from = boxOf(store);
  let block;
  try {
    block = store.dimension.getBlock({ x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) });
  } catch (e) {
    /* not loaded: next time */
  }
  if (!block || !from) return;
  undate(from);
  block.setType("minecraft:barrel");
  const to = boxOf(block);
  for (let i = 0; i < from.size; i++) {
    const s = from.getItem(i);
    if (!s) continue;
    if (to) to.setItem(i, s);
    else store.dimension.spawnItem(s, { x, y: y + 1, z });
    from.setItem(i, undefined);
  }
  store.remove();
}

/** Those that were loaded before we were. */
export function start() {
  for (const d of ["overworld", "nether", "the_end"]) for (const e of world.getDimension(d).getEntities({ type: STORE })) unpack(e);
}

export const loaded = (entity) => entity.typeId === STORE && later(1, () => unpack(entity));

/** Somebody opened something. */
export const opened = (thing) => undate(boxOf(thing));

export function tick() {
  if (system.currentTick % 40 === 0) for (const p of world.getAllPlayers()) undate(boxOf(p));
}
