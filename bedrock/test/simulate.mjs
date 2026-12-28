// Plays a part of the add-on's scripts against a small pretend world: settings, what older versions left behind, and what other mods tell it.
// node bedrock/test/simulate.mjs
// It checks our own logic. It cannot tell whether Minecraft itself agrees.
import { cpSync, mkdtempSync, mkdirSync, writeFileSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const pack = fileURLToPath(new URL("../behavior/", import.meta.url));
const dir = mkdtempSync(join(tmpdir(), "ls-"));
process.on("exit", () => rmSync(dir, { recursive: true, force: true }));
cpSync(join(pack, "scripts"), join(dir, "scripts"), { recursive: true });
writeFileSync(join(dir, "package.json"), '{"type":"module"}');
mkdirSync(join(dir, "node_modules/@minecraft/server"), { recursive: true });
writeFileSync(join(dir, "node_modules/@minecraft/server/package.json"), '{"type":"module","exports":"./index.js"}');
writeFileSync(join(dir, "node_modules/@minecraft/server/index.js"), "export const { world, system, ItemStack, BlockPermutation, BlockTypes, ItemTypes, BlockVolume, ButtonState, CommandPermissionLevel, CustomCommandParamType, CustomCommandStatus, EquipmentSlot, GameMode, InputButton, MolangVariableMap, Player, PlayerPermissionLevel } = globalThis.mc;");
mkdirSync(join(dir, "node_modules/@minecraft/server-ui"), { recursive: true });
writeFileSync(join(dir, "node_modules/@minecraft/server-ui/package.json"), '{"type":"module","exports":"./index.js"}');
writeFileSync(join(dir, "node_modules/@minecraft/server-ui/index.js"), "export class ActionFormData {}\nexport class ModalFormData {}");

// ---------------------------------------------------------------- the pretend world
const list = (d) => readdirSync(join(pack, d), { recursive: true }).filter((f) => f.endsWith(".json"));
const blocks = Object.fromEntries(list("blocks").map((f) => JSON.parse(readFileSync(join(pack, "blocks", f)))["minecraft:block"]).map((b) => [b.description.identifier, b]));
const entities = Object.fromEntries(list("entities").map((f) => JSON.parse(readFileSync(join(pack, "entities", f)))["minecraft:entity"]).map((e) => [e.description.identifier, e.components]));
const entityProps = Object.fromEntries(list("entities").map((f) => JSON.parse(readFileSync(join(pack, "entities", f)))["minecraft:entity"].description).map((d) => [d.identifier, d.properties]));
const signal = () => { const all = []; return { subscribe: (f) => all.push(f), fire: (e) => all.forEach((f) => f(e)) }; };
const signals = () => new Proxy({}, { get: (t, k) => (t[k] ??= signal()) });
const components = {}, props = new Map(), intervals = [], timeouts = [];
class ItemStack {
  constructor(typeId, amount = 1) { Object.assign(this, { typeId, amount, lore: [] }); }
  getLore() { return [...this.lore]; }
  setLore(l) { this.lore = [...l]; }
  clone() { const s = new ItemStack(this.typeId, this.amount); s.lore = [...this.lore]; return s; }
}
class Perm {
  constructor(id, states) { this.type = { id }; this.states = states; }
  getAllStates() { return { ...this.states }; }
  getState(k) { return this.states[k]; }
  withState(k, v) {
    const ours = blocks[this.type.id], ok = ours?.description.states?.[k];
    if (ours && !ok?.includes(v)) throw new Error(`${this.type.id} has no ${k} = ${v}`);
    return new Perm(this.type.id, { ...this.states, [k]: v });
  }
}
const grid = new Map(), key = (p) => `${p.x},${p.y},${p.z}`, AIR = new Perm("minecraft:air", {});
const parts = (id) => Object.entries(blocks[id]?.components ?? {}).filter(([k]) => components[k]).map(([k, v]) => [components[k], { params: v }]);
class Block {
  constructor(p) { Object.assign(this, { x: Math.floor(p.x), y: Math.floor(p.y), z: Math.floor(p.z), dimension: dim }); }
  get permutation() { return grid.get(key(this)) ?? AIR; }
  get typeId() { return this.permutation.type.id; }
  get isAir() { return this.typeId === "minecraft:air"; }
  center() { return { x: this.x + 0.5, y: this.y + 0.5, z: this.z + 0.5 }; }
  offset(d) { return new Block({ x: this.x + d.x, y: this.y + d.y, z: this.z + d.z }); }
  setPermutation(p) {
    const was = this.permutation; grid.set(key(this), p);
    if (was.type.id === p.type.id) return;
    for (const [c, a] of parts(was.type.id)) c.onBreak?.({ block: this, dimension: dim, brokenBlockPermutation: was }, a);
    for (const [c, a] of parts(p.type.id)) c.onPlace?.({ block: this, dimension: dim, previousBlock: was }, a);
  }
  setType(id) { this.setPermutation(id === "minecraft:air" ? AIR : new Perm(id, {})); }
}
class Box {
  constructor(size) { this.size = size; this.s = Array(size); }
  getItem(i) { return this.s[i]?.clone(); }
  clearAll() { this.s.fill(undefined); }
  setItem(i, s) { if (i < 0 || i >= this.size) throw new Error("slot " + i); this.s[i] = s?.clone(); }
}
let live = [], serial = 0, dropped = [], sounds = [];
class Entity {
  constructor(typeId, location) {
    Object.assign(this, { typeId, location: { ...location }, id: String(++serial), dimension: dim, isValid: true, props: {}, riders: [] });
    const c = entities[typeId]; if (!c) throw new Error("no entity " + typeId);
    if (c["minecraft:inventory"]) this.box = new Box(c["minecraft:inventory"].inventory_size);
  }
  getComponent(n) { return n === "minecraft:inventory" && this.box ? { container: this.box } : n === "minecraft:rideable" ? { getRiders: () => this.riders, addRider: (r) => { this.riders.push(r); r.riding = this; return true; } } : undefined; }
  getDynamicProperty(k) { return this.props[k]; }
  setDynamicProperty(k, v) { this.props[k] = v; }
  setProperty(k, v) { const p = entityProps[this.typeId]?.[k]; if (!p || (p.range ? v < p.range[0] || v > p.range[1] : typeof v !== "boolean")) throw new Error(`${this.typeId} has no ${k} = ${v}`); (this.look ??= {})[k] = v; }
  setRotation(r) { this.rotation = r; }
  remove() { this.isValid = false; live = live.filter((e) => e !== this); for (const r of this.riders) r.riding = undefined; }
}
const dim = {
  id: "minecraft:overworld", heightRange: { min: -64, max: 320 }, getBlock: (p) => new Block(p), playSound: (s) => sounds.push(s),
  spawnEntity: (t, l) => { const e = new Entity(t, l); live.push(e); return e; },
  getBlockAbove: ({ x, y, z }) => { for (let i = 1; i < 20; i++) if (!new Block({ x, y: y + i, z }).isAir) return new Block({ x, y: y + i, z }); },
  spawnItem: (s, l) => dropped.push([s.clone(), l]),
  getEntities: ({ type, location: l, maxDistance: d = 1e9 }) => live.filter((e) => e.typeId === type && (!l || Math.hypot(e.location.x - l.x, e.location.y - l.y, e.location.z - l.z) <= d)),
};
const player = { id: "p", typeId: "minecraft:player", isValid: true, dimension: dim, location: { x: 0.5, y: 0, z: -2 }, rot: { x: 0, y: 0 }, mode: "Survival",
  getRotation() { return this.rot; }, getGameMode() { return this.mode; }, getBlockFromViewDirection() { return this.aim && { block: new Block(this.aim) }; }, hand: undefined,
  getComponent(n) { return n === "minecraft:riding" ? this.riding : n === "minecraft:equippable" ? { getEquipment: () => this.hand, getEquipmentSlot: () => ({ get amount() { return player.hand.amount; }, set amount(v) { player.hand.amount = v; }, setItem: (i) => (player.hand = i) }) } : undefined; } };
const world = { beforeEvents: signals(), afterEvents: signals(), getAllPlayers: () => [player], getDimension: () => dim, getDynamicProperty: (k) => props.get(k), setDynamicProperty: (k, v) => props.set(k, v) };
const said = [];
const system = { currentTick: 0, beforeEvents: signals(), afterEvents: { scriptEventReceive: signal() }, sendScriptEvent: (id, text) => said.push([id, text]), runInterval: (f) => intervals.push(f), runTimeout: (f, t = 1) => timeouts.push([system.currentTick + Math.max(t, 1), f]) };
const names = (o) => new Proxy(o, { get: (t, k) => t[k] ?? k }), items = new Set(list("items").map((f) => JSON.parse(readFileSync(join(pack, "items", f)))["minecraft:item"].description.identifier));
class Plain {}
globalThis.mc = { world, system, ItemStack, BlockPermutation: { resolve: (id, st) => new Perm(id, { ...st }) }, BlockTypes: { getAll: () => [...Object.keys(blocks), "minecraft:oak_leaves", "minecraft:oak_log", "minecraft:stone"].map((id) => ({ id })), get: (id) => ({ id }) },
  ItemTypes: { get: (id) => (id.startsWith("minecraft:") || items.has(id) ? { id } : undefined) }, BlockVolume: Plain, MolangVariableMap: Plain, Player: Plain,
  ...Object.fromEntries(["ButtonState", "CommandPermissionLevel", "CustomCommandParamType", "CustomCommandStatus", "EquipmentSlot", "GameMode", "InputButton", "PlayerPermissionLevel"].map((n) => [n, names({})])) };
let failed = 0, warned = 0;
console.warn = (m) => { warned++; console.log("WARN " + m); };
const ok = (yes, claim, seen = "") => { if (!yes) failed++; console.log(`${yes ? "ok  " : "FAIL"} ${claim}  (${typeof seen === "string" ? seen : JSON.stringify(seen)})`); };
function go(n = 1) {
  for (; n > 0; n--) {
    system.currentTick++;
    for (const f of intervals) f();
    for (const t of timeouts.splice(0)) t[0] <= system.currentTick ? t[1]() : timeouts.push(t);
    if (system.currentTick % 20 === 0) for (const [k, p] of [...grid]) if (/_stove$|:stove$|heater/.test(p.type.id) || p.states["lf:open"] || p.states["ls:open"]) { const [x, y, z] = k.split(",").map(Number); for (const [c, a] of parts(p.type.id)) c.onTick?.({ block: new Block({ x, y, z }), dimension: dim }, a); }
  }
}
function place(id, p, facing = "north") {
  const d = blocks[id].description, perm = new Perm(id, { ...(d.traits ? { "minecraft:cardinal_direction": facing } : {}), ...Object.fromEntries(Object.entries(d.states ?? {}).map(([k, v]) => [k, v[0]])) }), block = new Block(p), e = { block, permutationToPlace: perm, cancel: false };
  for (const [c, a] of parts(id)) c.beforeOnPlayerPlace?.(e, a);
  if (e.cancel) return false;
  block.setPermutation(perm); world.afterEvents.playerPlaceBlock.fire({ player, block }); return true;
}
const clear = () => { grid.clear(); live = []; dropped = []; };

const load = (n) => import(pathToFileURL(join(dir, `scripts/${n}.js`)));
await load("main");
system.beforeEvents.startup.fire({ blockComponentRegistry: { registerCustomComponent: (n, c) => (components[n] = c) }, itemComponentRegistry: { registerCustomComponent() {} }, customCommandRegistry: { registerCommand() {}, registerEnum() {} } });
for (const b of Object.values(blocks)) for (const k of Object.keys(b.components)) if (/^l[sf]:/.test(k) && !components[k]) ok(false, "every custom component exists", k);
const W = await load("world"), Links = await load("links"), Left = await load("leftovers"), { config, understand, DEFAULTS, change } = await load("config"), { now } = await load("clock");
W.initWorld();
const bag = new Box(36), O = { x: 0, y: 0, z: 0 }, own = player.getComponent;
player.getComponent = function (n) { return n === "minecraft:inventory" ? { container: bag } : own.call(this, n); };
player.onScreenDisplay = { setActionBar: () => {}, setTitle: () => {} };
intervals.push(() => { now.food++; Left.tick(); Links.tick(); });
now.food = 1000;
const tell = (id, message) => system.afterEvents.scriptEventReceive.fire({ id, message });

// ---------------------------------------------------------------- what older versions left behind
{
  const dated = (id, n) => { const s = new ItemStack(id, n); s.setLore(["mine", "\u00a7r\u00a77Spoils in 4 days\u00a71\u00a7f"]); return s; };
  // Barrels hold things, as they do in the game.
  const barrels = new Map(); Block.prototype.getComponent = function (n) { if (n !== "minecraft:inventory" || !/barrel$/.test(this.typeId)) return undefined; const k = key(this); if (!barrels.has(k)) barrels.set(k, new Box(27)); return { container: barrels.get(k) }; };
  const pot = dim.spawnEntity("ls:pot_store", { x: 0.5, y: 0, z: 0.5 }); pot.box.setItem(0, dated("minecraft:bread", 5)); pot.box.setItem(26, new ItemStack("minecraft:coal", 9));
  world.afterEvents.entityLoad.fire({ entity: pot }); go(3);
  const b = new Block(O), box = b.getComponent("minecraft:inventory")?.container;
  ok(b.typeId === "minecraft:barrel" && !live.length, "a storage pot becomes a barrel", b.typeId); ok(box?.getItem(0)?.amount === 5 && box.getItem(26)?.amount === 9, "with everything in it"); ok(box?.getItem(0).getLore().join() === "mine", "and no date on the bread, but any other line stays");
  bag.setItem(3, dated("minecraft:apple", 2)); go(41); ok(bag.getItem(3).getLore().join() === "mine" && bag.getItem(3).amount === 2, "nor on food in a pocket");
}
// ---------------------------------------------------------------- settings
{
  ok(JSON.stringify(understand({})) === JSON.stringify(DEFAULTS), "a new world has everything on");
  const stone = understand({ ...DEFAULTS, mode: "stone", tornadoes: false, winterSurvival: 0, foodSpoils: false, daysPerYear: 60, view: 20 });
  ok(stone.tornadoes && stone.winterSurvival === 2 && stone.daysPerYear === 60 && stone.view === 20 && !("mode" in stone) && !("foodSpoils" in stone), "a Stone Age world keeps everything on, and its year");
  const normal = understand({ ...DEFAULTS, mode: "normal", tornadoes: false, winterSurvival: 3, treesFall: true }); ok(!normal.tornadoes && normal.winterSurvival === 3 && normal.dunes && !("treesFall" in normal), "a Normal world keeps what was chosen");
  const calm = understand({ ...DEFAULTS, normal: true }); ok(!calm.tornadoes && calm.winterSurvival === 0 && calm.leavesFall && !calm.hotAir, "one from the first version stays calm");
  ok(understand({ tornadoes: false }).tornadoes === false, "so does a choice from before all that");
  change({ dunes: false, stoneAge: true }); ok(!config.dunes && JSON.parse(props.get("config")).dunes === false && !("stoneAge" in config), "a change is kept with the world"); change({ dunes: true });
  ok(config.hotAir && config.smoke, "hot air and smoke are still here");
}
// ---------------------------------------------------------------- heaters of Living Furniture
{
  clear(); const yes = () => true, no = () => false, near = (d) => ({ x: d + 0.5, y: 0, z: 0.5 }); grid.set("0,3,0", new Perm("minecraft:stone", {}));
  tell("ls:heat", "[0,0,0,0]"); ok(Links.warms(near(8), yes) && !Links.warms(near(9), yes) && Links.warms(near(3), no) && !Links.warms(near(5), no), "a heater warms eight blocks under a roof, three outside");
  tell("ls:heat", "[0,0,0,1]"); ok(Links.warms(near(14), yes) && !Links.warms(near(15), yes), "a pair warms fourteen"); go(80); ok(!Links.warms(near(1), yes), "and nothing once it is out");
  grid.delete("0,3,0"); tell("ls:heat", "[0,0,0,0]"); ok(!Links.warms(near(6), yes) && Links.warms(near(3), yes), "without a roof no farther than a campfire");
  ok(said.some(([i, m]) => i === "ls:winter" && m === String(config.winterSurvival)), "it tells how hard winter is", said[0]); said.length = 0; const real = config.winterSurvival; config.winterSurvival = 3; go(20); ok(said.some(([i, m]) => i === "ls:winter" && m === "3"), "also when that changes"); config.winterSurvival = real;
  tell("ls:land_changed", "[0,0,3]"); ok(true, "news of the land are heard");
}
// ---------------------------------------------------------------- coal from before the split
{
  props.set("heaters", JSON.stringify(Array.from({ length: 90 }, (_, i) => [`${i},0,0`, 24000]))); const fresh = await import(pathToFileURL(join(dir, "scripts/links.js")) + "?again"); said.length = 0; intervals.push(fresh.tick); go(120);
  const sent = () => said.filter(([i]) => i === "ls:heaters").map(([, m]) => JSON.parse(m).length); ok(sent().join() === "40", "the old list goes out in pieces", sent());
  go(300); ok(JSON.parse(props.get("heaters")).length === 90, "and is kept until somebody takes it"); for (let i = 0; i < 3; i++) tell("ls:heaters_taken", ""); ok(sent().join() === "40,40,10" && !props.get("heaters"), "then it is gone", sent().join());
  ok(said.every(([, m]) => m.length < 2048), "every message is short enough for the game");
}
ok(!warned, "no warnings"); console.log(failed ? `${failed} FAILED` : "all ok"); process.exit(failed ? 1 : 0);
