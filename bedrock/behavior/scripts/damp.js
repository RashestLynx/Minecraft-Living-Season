import { world, system, GameMode } from "@minecraft/server";
import { config } from "./config.js";
import { now, noise } from "./clock.js";
import * as W from "./world.js";
import { col, block, typeAt, perm, SIDES, NONE, AIR, FLOOD, LEAF, GLAZE, PUDDLE, MUD, ICICLE, rnd } from "./world.js";
import * as Water from "./water.js";
import { players, awake, hurricaneLeft, hurricaneMight } from "./engine.js";
import * as Tempest from "./tempest.js";
import { later } from "./later.js";

/** What falling water does to the land: ice where it freezes, puddles and mud where it does not, and the sea that a hurricane pushes ashore. */
/** From this much rain on the ground gets soft. */
const SOAKS = 0.5;
const SOIL = ["minecraft:dirt", "minecraft:coarse_dirt", "minecraft:grass_path"];
const SEA = 63;

/** How hard it rains in this land right now, whether or not there is a roof over it. */
export function rainAt(x, y, z) {
  const climate = W.climate(x, y, z), clock = now.clock;
  if (climate & W.TROPIC && clock.downpour >= 0) return Math.max(clock.downpour, /* the game's own rain knows no difference */ now.storm && climate & W.JUNGLE ? clock.rain : 0);
  return climate & 3 && now.storm ? clock.rain : 0;
}

/** Would it come down as snow? */
const snows = (x, y, z) => !now.clock.ice && ((W.climate(x, y, z) & 2) > 0 || now.clock.freezing(y) || now.clock.flurry);

export function tick() {
  const surge = Tempest.surge(hurricaneLeft(), hurricaneMight()), force = now.clock.hurricane, wet = now.storm || now.clock.downpour > 0;
  if (surge || flooded.size) recede(surge);
  if (!wet && !surge) return;
  // One column of a chunk now and then: all of them have had their turn after a few minutes.
  for (const id of awake) {
    if (rnd(12)) continue;
    const [cx, cz] = id.split(",").map(Number), x = cx * 16 + rnd(16), z = cz * 16 + rnd(16);
    if (surge) flood(x, z, surge);
    if (force > 0.6 && rnd(20) === 0) snap(x, z, true);
    soak(x, z);
  }
}

/** What one column gets of the rain. */
export function soak(x, z) {
  const c = col(x, z), y = c.g;
  if (y === NONE || y <= -64) return;
  const rain = rainAt(x, y, z);
  if (rain <= 0 || snows(x, y, z)) return;
  if (now.clock.ice && W.climate(x, y, z) & 3) {
    glaze(x, y, z, c);
    if (config.icicles) hang(x, y, z, 0.7);
    if (rnd(45) === 0) snap(x, z);
  } else if (config.mud && rain >= SOAKS) soften(x, y, z, c);
}

const bare = (t) => t === AIR || t === PUDDLE;

/** Clear ice on top of whatever is out in the rain. */
function glaze(x, y, z, c) {
  const t = typeAt(x, y, z), path = c.top === "minecraft:grass_path";
  if (t === GLAZE || !bare(t) || c.water || c.stair >= 0 || W.warm(x, z) || (!path && !W.isLeaf(c.top) && !W.flatTop(c))) return;
  W.put(x, y, z, perm(GLAZE, { "ls:low": path }));
}

/** Which way everybody on the ice is gliding. */
const gliding = new Map();
/** The film is too thin for the game to notice how slippery it is, so whoever walks on it is kept moving by hand. Sneaking holds. */
export function slip() {
  for (const p of players()) {
    const l = p.location, y = Math.floor(l.y + 0.1);
    if (p.isSneaking || p.isFlying || !p.isOnGround || typeAt(Math.floor(l.x), y, Math.floor(l.z)) !== GLAZE) {
      gliding.delete(p.id);
      continue;
    }
    const v = p.getVelocity(), was = gliding.get(p.id) ?? v, k = Math.hypot(v.x, v.z) > Math.hypot(was.x, was.z) ? 0.25 : 0.08, to = { x: was.x * (1 - k) + v.x * k, z: was.z * (1 - k) + v.z * k }, fast = Math.hypot(to.x, to.z);
    gliding.set(p.id, to);
    if (fast < 0.03 || fast > 0.5) continue;
    // It is easier to keep going than to get going.
    const by = fast > Math.hypot(v.x, v.z) ? 0.5 : 0.1, x = (to.x - v.x) * by, z = (to.z - v.z) * by;
    if (Math.hypot(x, z) > 0.005) p.applyImpulse({ x, y: 0, z });
  }
}

/** Puddles in the hollows, mud on paths and bare earth. */
function soften(x, y, z, c) {
  if (now.clock.freezing(y) || typeAt(x, y, z) !== AIR) return;
  const soil = SOIL.indexOf(c.top);
  if (soil >= 0) {
    W.put(x, y - 1, z, perm(MUD, { "ls:soil": soil }));
    W.forget(x, z);
  } else if (puddles(x, z) && c.top !== MUD && !W.isLeaf(c.top) && !/sand$|farmland/.test(c.top) && W.flatTop(c) && c.stair < 0 && SIDES.every(([dx, dz]) => col(x + dx, z + dz).g >= y)) W.put(x, y, z, perm(PUDDLE));
}

/** Water gathers in the same spots every time: patches a few blocks wide. */
export const puddles = (x, z) => noise(x >> 2, 23, z >> 2) < 0.3 && noise(x >> 1, 27, z >> 1) < 0.55 && noise(x, 31, z) < 0.85;

/** A branch breaks: a few leaves and some sticks come down. The leaves grow back in spring. */
export function snap(x, z, quiet = false) {
  const c = col(x, z);
  if (c.g === NONE || !W.isLeaf(c.top)) return false;
  let n = 0;
  for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) for (let y = c.g - 2; y < c.g; y++) {
    const b = block(x + dx, y, z + dz);
    if (!b || rnd(5) < 2 || !W.isLeaf(b.typeId) || b.permutation.getState("persistent_bit")) continue;
    // The ice on it goes too.
    if (typeAt(x + dx, y + 1, z + dz) === GLAZE) W.clear(x + dx, y + 1, z + dz);
    W.remember(x + dx, y, z + dz, b.typeId === LEAF ? perm(W.KINDS[b.permutation.getState("ls:kind")], { persistent_bit: false, update_bit: false }) : b.permutation);
    W.clear(x + dx, y, z + dz);
    W.puff("ls:leaf_drop", x + dx + 0.5, y + 0.3, z + dz + 0.5);
    W.forget(x + dx, z + dz);
    n++;
  }
  if (!n) return false;
  W.sound(quiet ? "dig.grass" : "random.glass", x, c.g, z, 1, quiet ? 0.7 : 0.8);
  if (!quiet) {
    W.sound("mob.zombie.woodbreak", x, c.g, z, 0.5, 1.6);
    try {
      W.dim.runCommand(`loot spawn ${x} ${c.g - 1} ${z} loot "blocks/ls_stick"`);
    } catch (e) {
      /* not loaded */
    }
  }
  return true;
}

// ---------------------------------------------------------------- icicles

const DROP = 2, THICK = 3;
/** Lets one form under the edge of a roof, a rock or a branch in this column. g: the first free block above it. */
export function hang(x, g, z, chance) {
  if (Math.random() >= chance || noise(x, 37, z) > 0.6 || !SIDES.some(([dx, dz]) => { const n = col(x + dx, z + dz).g; return n !== NONE && n <= g - DROP - 1; })) return false;
  for (let y = g - 1, i = 0; i < THICK; i++, y--) {
    const t = typeAt(x, y - 1, z);
    if (t !== AIR) continue;
    if (typeAt(x, y - 2, z) !== AIR || !holds(typeAt(x, y, z)) || W.warm(x, z)) return false;
    return W.put(x, y - 1, z, perm(ICICLE, { "ls:size": 1 }));
  }
  return false;
}

const holds = (t) => t !== "" && t !== AIR && !W.isLoose(t) && !W.isPlant(t) && !/water|lava|torch|fence|pane|chain|vine|door|rail|carpet/.test(t);

/** Do icicles drip here? In spring, and on sunny days of a warm spell. */
export function mild(x, y, z) {
  const clock = now.clock, time = world.getTimeOfDay();
  return !clock.ice && !(W.climate(x, y, z) & 2) && (!clock.freezing(y) || (clock.chill > 2 && clock.cover < 0.5 && time > 3000 && time < 9500));
}

/** Lets go of it. */
export function drop(x, y, z) {
  const b = block(x, y, z);
  if (b?.typeId !== ICICLE) return;
  const size = b.permutation.getState("ls:size");
  W.clear(x, y, z);
  W.sound("random.glass", x, y, z, 1, 1.6);
  W.puff("ls:icicle_fall", x + 0.5, y + 0.5, z + 0.5);
  let down = 0;
  while (down < 24 && typeAt(x, y - down - 1, z) === AIR) down++;
  // As long as anything takes to fall that far.
  later(Math.round(5 * Math.sqrt(down)), () => {
    W.puff("ls:ice_shard", x + 0.5, y - down + 0.2, z + 0.5);
    W.sound("random.glass", x, y - down, z, 0.8, 1.4);
    for (const e of W.dim.getEntities({ location: { x: x + 0.5, y: y - down, z: z + 0.5 }, maxDistance: 2.5 })) {
      const l = e.location;
      if (Math.abs(l.x - x - 0.5) > 0.8 || Math.abs(l.z - z - 0.5) > 0.8 || !e.getComponent("minecraft:health")) continue;
      if (e.typeId === "minecraft:player" && e.getGameMode() !== GameMode.Survival && e.getGameMode() !== GameMode.Adventure) continue;
      e.applyDamage(2 + size, { cause: "stalactite" });
    }
  });
}

/** Now and then a long one lets go as somebody walks by underneath, most easily while it thaws. */
export function tickIcicles() {
  if (!config.icicles || system.currentTick % 10) return;
  for (const p of players()) {
    if (p.getGameMode() === GameMode.Creative || p.getGameMode() === GameMode.Spectator) continue;
    const h = p.getHeadLocation(), x = Math.floor(h.x), y = Math.floor(h.y), z = Math.floor(h.z);
    for (let i = 1; i <= 12; i++) {
      const t = typeAt(x, y + i, z);
      if (t === AIR) continue;
      if (t === ICICLE && block(x, y + i, z).permutation.getState("ls:size") === 3 && rnd(mild(x, y + i, z) ? 6 : 14) === 0) drop(x, y + i, z);
      break;
    }
  }
}

// ---------------------------------------------------------------- how it goes again

/** The game looks at each block about once in twenty minutes at its usual speed, so most looks count. */
export function dries({ block: b }) {
  if (b.typeId !== MUD && b.typeId !== GLAZE && b.typeId !== PUDDLE) return;
  const { x, y, z } = b, clock = now.clock, wet = rainAt(x, y + 1, z) > 0.3;
  if (b.typeId === MUD) {
    const covered = !/^minecraft:(air|short_grass|tall_grass)$|^ls:|_carpet$|torch$/.test(typeAt(x, y + 1, z));
    if (covered || (!wet && (clock.freezing(y + 1) || now.day || rnd(3) === 0))) {
      b.setPermutation(perm(SOIL[b.permutation.getState("ls:soil")]));
      W.forget(x, z);
    }
    return;
  }
  if (typeAt(x, y - 1, z) === AIR) return void W.clear(x, y, z);
  if (b.typeId === GLAZE) {
    if (!clock.ice && (W.warm(x, z) || rnd(!now.day ? 14 : clock.freezing(y) ? 3 : 1) === 0)) W.clear(x, y, z);
  } else if (!wet) {
    if (clock.freezing(y) && W.climate(x, y, z) & 3) b.setPermutation(perm(GLAZE, { "ls:low": false }));
    else if (now.day || rnd(3) === 0) W.clear(x, y, z);
  }
}

export function grows({ block: b }) {
  // Something else may have taken it away in the same tick.
  if (b.typeId !== ICICLE) return;
  const { x, y, z } = b, size = b.permutation.getState("ls:size"), clock = now.clock, cold = clock.ice || clock.freezing(y) || (W.climate(x, y, z) & 2) > 0;
  if (!holds(typeAt(x, y + 1, z))) return drop(x, y, z);
  if (cold && !mild(x, y, z)) {
    if (size < 3 && rnd(clock.ice ? 1 : 2) === 0) b.setPermutation(b.permutation.withState("ls:size", size + 1));
  } else if (!cold) {
    if (size === 3 && rnd(3) === 0) drop(x, y, z);
    else if (size === 1) W.clear(x, y, z);
    else b.setPermutation(b.permutation.withState("ls:size", size - 1));
  } else W.puff("minecraft:stalactite_water_drip_particle", x + 0.5, y + 0.2, z + 0.5);
}

/** What was lying on or hanging from a block that is gone now. */
export function unsettle({ x, y, z }) {
  const t = typeAt(x, y + 1, z);
  if (t === GLAZE || t === PUDDLE) W.clear(x, y + 1, z);
  if (typeAt(x, y - 1, z) === ICICLE) drop(x, y - 1, z);
}

export function register(registry) {
  registry.registerCustomComponent("ls:dries", { onRandomTick: dries });
  registry.registerCustomComponent("ls:icicle", { onRandomTick: grows });
}

// ---------------------------------------------------------------- the sea

/** Chunks the sea has been in. Saved, so it leaves them again whatever happens in between. */
const flooded = new Set();
let spot = 0;

export function start() {
  flooded.clear();
  for (const id of JSON.parse(world.getDynamicProperty("surged") ?? "[]")) flooded.add(id);
}
const save = () => world.setDynamicProperty("surged", flooded.size ? JSON.stringify([...flooded].slice(-2500)) : undefined);

const sea = (x, y, z) => { const c = col(x, z); return (W.climate(x, c.g === NONE ? y : c.g, z) & (4 | W.BEACH)) > 0; };
function coast(x, y, z) {
  if (sea(x, y, z)) return true;
  for (let r = 8; r <= 24; r += 8) if (SIDES.some(([dx, dz]) => col(x + dx * r, z + dz * r).g !== NONE && sea(x + dx * r, y, z + dz * r))) return true;
  return false;
}

/** Brings one column to the height of the sea. True if it had anything to do with it. */
export function flood(x, z, surge) {
  const c = col(x, z), g = c.bare;
  if (g < SEA || g > SEA + 1 || c.water || !coast(x, g, z)) return false;
  const id = `${x >> 4},${z >> 4}`;
  if (!flooded.has(id)) {
    flooded.add(id);
    save();
  }
  fill(x, g, z, surge - (g - SEA) * 8);
  return true;
}

function fill(x, g, z, eighths) {
  for (let i = 1; i >= 0; i--) if (typeAt(x, g + i, z) === FLOOD && eighths - i * 8 <= 0) Water.dry(x, g + i, z);
  for (let i = 0; i < 2 && eighths - i * 8 > 0; i++) {
    const depth = Math.min(8, eighths - i * 8);
    if (Water.level(x, g + i, z) === depth) continue;
    if (!Water.floodable(x, g + i, z)) return;
    Water.raise(x, g + i, z, depth);
  }
}

/** The sea is gone. Whatever it left dries up, one chunk at a time. */
function recede(surge) {
  if (surge) return;
  for (const id of flooded) {
    if (!awake.has(id)) continue;
    const [cx, cz] = id.split(",").map(Number);
    for (let i = 0; i < 32 && spot < 256; i++, spot++) {
      const x = cx * 16 + (spot & 15), z = cz * 16 + (spot >> 4), g = col(x, z).bare;
      if (g >= SEA && g <= SEA + 1) fill(x, g, z, 0);
    }
    if (spot >= 256) {
      spot = 0;
      flooded.delete(id);
      save();
    }
    return;
  }
}
