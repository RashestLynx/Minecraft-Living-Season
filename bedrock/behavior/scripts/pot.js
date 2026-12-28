import { system, ItemStack } from "@minecraft/server";
import * as Food from "./food.js";
import { later } from "./later.js";

/**
 * The storage pot. A block of our own cannot hold things on Bedrock, so the block is only what people see: what is
 * inside belongs to an unseen helper standing in it, which is also what people touch.
 */
const POT = "ls:storage_pot", STORE = "ls:pot_store", OPEN = "ls:open", SLOWER = 3, SHUTS = 11, WAYS = ["south", "west", "north", "east"];
const using = new Map(), hits = new Map();

const at = (dim, p) => {
  try {
    return dim.getBlock(p);
  } catch (e) {
    return undefined;
  }
};
const middle = ({ x, y, z }) => ({ x: x + 0.5, y, z: z + 0.5 });
const footOf = ({ location: { x, y, z } }) => ({ x: Math.floor(x), y: Math.floor(y + 0.01), z: Math.floor(z) });
const same = (a, b) => a.x === b.x && a.y === b.y && a.z === b.z;
const find = (b) => b.dimension.getEntities({ type: STORE, location: middle(b), maxDistance: 0.4 })[0];
const used = (dim, p) => [...using.values()].some((u) => u.dim.id === dim.id && same(u.foot, p));

export function register(registry) {
  registry.registerCustomComponent("ls:cold_box", {
    onTick({ block }) {
      // Nobody at it: it falls shut.
      if (block.permutation.getState(OPEN) && !used(block.dimension, block)) lid(block.dimension, block, false);
    },
  });
}

export function placed(block) {
  if (block.typeId !== POT || find(block)) return;
  pose(block.dimension.spawnEntity(STORE, middle(block)), block.permutation, false);
}

/** Touching the block itself only happens when its helper is gone. */
export const usedBlock = placed;

/** The helper knows how the pot looks. */
function pose(e, perm, open) {
  e?.setProperty("ls:facing", Math.max(0, WAYS.indexOf(perm.getState("minecraft:cardinal_direction"))));
  e?.setProperty(OPEN, open);
}

function lid(dim, p, open) {
  const set = () => {
    const b = at(dim, p);
    if (b?.typeId === POT && b.permutation.getState(OPEN) !== open && (open || !used(dim, p))) b.setPermutation(b.permutation.withState(OPEN, open));
  };
  const now = at(dim, p);
  if (now?.typeId === POT) pose(find(now), now.permutation, open);
  if (open) set();
  else later(SHUTS, set);
  dim.playSound("block.decorated_pot.insert", middle(p), { volume: 0.7, pitch: open ? 1 : 0.8 });
}

/** Somebody touched the helper: the game opens the window, this opens the lid and looks after the food. */
export function touched(player, entity) {
  if (entity?.typeId !== STORE || !player) return;
  later(0, () => {
    if (!player.isValid || !entity.isValid) return;
    const dim = entity.dimension, foot = footOf(entity), b = at(dim, foot);
    if (!b) return;
    // The block was taken away from around it.
    if (b.typeId !== POT) return empty(entity);
    Food.openedStore(player, entity, SLOWER);
    if (using.has(player.id)) return;
    const first = !used(dim, foot);
    using.set(player.id, { player, dim, foot, at: { ...player.location }, look: { ...player.getRotation() } });
    if (first) lid(dim, foot, true);
  });
}

/** Somebody closed the window. */
export function left(player, entity) {
  const u = entity?.typeId === STORE && player && using.get(player.id);
  if (u) leave(player.id, u);
}

function leave(id, u) {
  using.delete(id);
  if (!used(u.dim, u.foot)) lid(u.dim, u.foot, false);
}

/** With a window open nobody can walk or look around, so the first who does has closed it. */
export function tick() {
  if (!using.size || system.currentTick % 4) return;
  for (const [id, u] of using) {
    const l = u.player.isValid && u.player.location, r = l && u.player.getRotation();
    if (l && Math.hypot(l.x - u.at.x, l.y - u.at.y, l.z - u.at.z) < 0.2 && Math.abs(r.x - u.look.x) + Math.abs(r.y - u.look.y) < 0.5) continue;
    leave(id, u);
  }
}

/** Hitting it hits the helper. Three quick hits take it down, one in creative. */
export function struck(player, entity) {
  if (entity.typeId !== STORE || player?.typeId !== "minecraft:player") return;
  const mode = player.getGameMode(), t = system.currentTick, dim = entity.dimension;
  if (mode !== "Survival" && mode !== "Creative") return;
  const h = hits.get(entity.id), n = h && t - h.t < 40 ? h.n + 1 : 1;
  if (mode === "Survival" && n < 3) {
    hits.set(entity.id, { t, n });
    dim.playSound("hit.stone", entity.location);
    return;
  }
  hits.delete(entity.id);
  dim.playSound("dig.stone", entity.location);
  const b = at(dim, footOf(entity));
  if (b?.typeId === POT) {
    b.setType("minecraft:air");
    if (mode !== "Creative") dim.spawnItem(new ItemStack(POT, 1), b.center());
  }
  empty(entity);
}

function empty(entity) {
  Food.settle(entity, SLOWER);
  const c = entity.getComponent("minecraft:inventory")?.container, { x, y, z } = entity.location;
  for (let i = 0; c && i < c.size; i++) {
    const s = c.getItem(i);
    if (!s) continue;
    c.setItem(i, undefined);
    entity.dimension.spawnItem(s, { x, y: y + 0.5, z });
  }
  entity.remove();
}

export function broken(player, block, perm) {
  if (perm.type.id !== POT) return;
  const e = find(block);
  if (e) empty(e);
  if (player.getGameMode() !== "Creative") block.dimension.spawnItem(new ItemStack(POT, 1), block.center());
}
