// Plays a part of the add-on's scripts against a small pretend world: the pot, food, tin, the ages, and what other mods tell it.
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
const click = (p) => { const block = new Block(p); for (const [c, a] of parts(block.typeId)) c.onPlayerInteract?.({ block, dimension: dim, player }, a); };
let inside;
const touch = (e) => { inside = e; world.afterEvents.entityContainerOpened.fire({ entity: e, openSource: { entity: player } }); go(2); };
const leave = () => { world.afterEvents.entityContainerClosed.fire({ entity: inside, closeSource: { entity: player } }); go(15); };
const hit = (e) => world.afterEvents.entityHitEntity.fire({ damagingEntity: player, hitEntity: e });
const state = (p, k) => new Block(p).permutation.getState("lf:" + k), type = (p) => new Block(p).typeId;
const clear = () => { grid.clear(); live = []; dropped = []; };
const got = () => Object.fromEntries(dropped.map(([s]) => [s.typeId, s.amount]));

const load = (n) => import(pathToFileURL(join(dir, `scripts/${n}.js`)));
await load("main");
system.beforeEvents.startup.fire({ blockComponentRegistry: { registerCustomComponent: (n, c) => (components[n] = c) }, itemComponentRegistry: { registerCustomComponent() {} }, customCommandRegistry: { registerCommand() {}, registerEnum() {} } });
for (const b of Object.values(blocks)) for (const k of Object.keys(b.components)) if (/^l[sf]:/.test(k) && !components[k]) ok(false, "every custom component exists", k);
const W = await load("world"), Links = await load("links"), Pot = await load("pot"), Food = await load("food"), Tin = await load("tin"), Age = await load("stoneage"), { config } = await load("config"), { now } = await load("clock"), Stove = await load("workers/stove"), { MEALS } = await load("workers/meals");
W.initWorld();
const bag = new Box(36), O = { x: 0, y: 0, z: 0 }, DAY = 24000, own = player.getComponent;
player.getComponent = function (n) { return n === "minecraft:inventory" ? { container: bag } : own.call(this, n); };
let bar = ""; player.onScreenDisplay = { setActionBar: (t) => (bar = t), setTitle: () => {} };
intervals.push(() => { now.food++; Food.tickFood(); Pot.tick(); Links.tick(); });
now.food = 1000;
const spoils = (s) => parseInt(s.getLore().find((l) => l.includes("Spoils")).match(/(?:\u00a7[0-9a-f])+$/)[0].replaceAll("\u00a7", ""), 16);
const tell = (id, message) => system.afterEvents.scriptEventReceive.fire({ id, message });

// ---------------------------------------------------------------- the pot
place("ls:storage_pot", O); ok(live.length === 1 && live[0].typeId === "ls:pot_store", "a pot has room inside");
{
  const e = live[0], open = () => new Block(O).permutation.getState("ls:open"); touch(e); ok(open(), "it opens"); e.box.setItem(0, new ItemStack("minecraft:bread", 5)); go(30); leave(); go(5); ok(!open(), "and shuts");
  const was = spoils(e.box.getItem(0)); now.food += 6 * DAY; touch(e); const left = (spoils(e.box.getItem(0)) - was) / DAY; ok(Math.abs(left - 4) < 0.01, "six days in it count as two", left); leave();
  hit(e); hit(e); hit(e); ok(!live.length && new Block(O).isAir && got()["ls:storage_pot"] === 1 && got()["minecraft:bread"] === 5, "three hits take it down, with everything in it", got());
}
// ---------------------------------------------------------------- places of other mods
{
  clear(); entities["ls:fridge_store"] = entities["ls:pot_store"]; const e = new Entity("ls:fridge_store", { x: 5.5, y: 0, z: 0.5 }), old = new Entity("ls:fridge_store", { x: 8.5, y: 0, z: 0.5 });
  e.box.setItem(0, new ItemStack("minecraft:bread", 5)); touch(e); go(30); ok(Math.abs(spoils(e.box.getItem(0)) - now.food - 10 * DAY) < 60, "bread in a fridge of the furniture gets its date"); ok(e.getDynamicProperty("looked") === undefined, "and that mod cools it"); leave();
  player.location = { x: 0.5, y: 0, z: -9 }; go(30); player.location = { x: 0.5, y: 0, z: -2 };
  const s = new ItemStack("minecraft:bread", 5); s.setLore(e.box.getItem(0).getLore()); const was = spoils(s); old.box.setItem(0, s); old.setDynamicProperty("looked", now.food); now.food += 2.4 * DAY; touch(old); go(30);
  const back = (spoils(old.box.getItem(0)) - was) / DAY; ok(Math.abs(back - 2.2) < 0.02, "one from before the split gets its cold days back once", back); leave(); touch(old); go(30); ok(Math.abs((spoils(old.box.getItem(0)) - was) / DAY - back) < 0.001, "and only once"); leave();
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
// ---------------------------------------------------------------- tin, ages and the stove
{
  clear(); const pick = Object.assign(new ItemStack("minecraft:stone_pickaxe"), { hasTag: (t) => /is_pickaxe|stone_tier/.test(t), getComponent: () => undefined }), hand = Object.assign(new ItemStack("minecraft:stick"), { hasTag: () => false, getComponent: () => undefined });
  for (const id of ["ls:tin_ore", "ls:deepslate_tin_ore"]) { dropped = []; Tin.mined(player, new Block(O), new Perm(id, {}), hand); const none = dropped.length; Tin.mined(player, new Block(O), new Perm(id, {}), pick); ok(!none && got()["ls:raw_tin"] === 1, id + " needs a pickaxe", got()); }
  player.getDynamicProperty = () => undefined; const all = Age.progress(player); ok(/Bronze Age/.test(all) && /Modern Age/.test(all) && !/Steel Age|Electric Age|Atomic Age/.test(all), "ages of Living Weapons are left out without it", all.split("\n").length);
  const c = new Box(27); MEALS[0][1].forEach(([ids, n], i) => c.setItem(i, new ItemStack(ids[0], n))); ok(Stove.cooks(c) && Stove.shopping(c).size > 0 && Stove.fuelOf("minecraft:coal") === 8, "a cook knows what a stove makes");
}
ok(!warned, "no warnings"); console.log(failed ? `${failed} FAILED` : "all ok"); process.exit(failed ? 1 : 0);
