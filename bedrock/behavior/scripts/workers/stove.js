import { MEALS } from "./meals.js";

/** The stove of Living Furniture, as far as a cook has to know it: what it would cook, whether it has a fire for that, and what to bring from a chest. */
const RAW = { "minecraft:potato": "minecraft:baked_potato", "minecraft:kelp": "minecraft:dried_kelp", "deermod:venison": "deermod:cooked_venison" };
for (const n of ["beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon"]) RAW[`minecraft:${n}`] = `minecraft:cooked_${n}`;
/** How many things one piece of these cooks. */
const FUEL = { "minecraft:coal": 8, "minecraft:charcoal": 8, "minecraft:coal_block": 80, "minecraft:blaze_rod": 12, "minecraft:dried_kelp_block": 20 };
const LOGS = new Proxy(FUEL, { get: (all, id) => all[id] ?? (/_(log|wood)$/.test(id) ? 2 : 0) });
/** How much of which slot goes into it, if there is enough of everything. */
function gather(items, needs) {
  const take = new Map();
  const all = needs.every(([ids, count]) => {
    let left = count;
    for (const [i, s] of items) {
      if (left <= 0) break;
      if (!ids.includes(s.typeId)) continue;
      const n = Math.min(left, s.amount - (take.get(i) ?? 0));
      if (n > 0) take.set(i, (take.get(i) ?? 0) + n);
      left -= n;
    }
    return left <= 0;
  });
  return all ? take : undefined;
}

function* meals(items) {
  for (const [out, needs] of MEALS) {
    const take = gather(items, needs);
    if (take) yield { out, count: 1, take };
  }
  for (const [i, s] of items) if (RAW[s.typeId]) yield { out: RAW[s.typeId], count: 1, take: new Map([[i, 1]]) };
}

const stacks = (c) => {
  const items = new Map();
  for (let i = 0; c && i < c.size; i++) {
    const s = c.getItem(i);
    if (s) items.set(i, s);
  }
  return items;
};
export const fuelOf = (id) => LOGS[id];
export const cooks = (c) => !meals(stacks(c)).next().done;
/** The heat left in it is known to the other mod alone, but one that is lit has some. */
export const burns = (block, store) => block.permutation.getState("lf:lit") === true || [...stacks(store.getComponent("minecraft:inventory")?.container).values()].some((s) => LOGS[s.typeId]);
/** A dish up to four times, or up to 16 of something raw: how many of what. */
export function shopping(c) {
  const items = stacks(c), list = new Map();
  for (const [, needs] of MEALS) {
    for (let times = 4; times > 0; times--) {
      const take = gather(items, needs.map(([ids, n]) => [ids, n * times]));
      if (!take) continue;
      for (const [i, n] of take) list.set(items.get(i).typeId, (list.get(items.get(i).typeId) ?? 0) + n);
      return list;
    }
  }
  for (const s of items.values()) if (RAW[s.typeId]) return list.set(s.typeId, Math.min(16, s.amount));
  return list;
}
