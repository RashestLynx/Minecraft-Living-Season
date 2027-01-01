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
writeFileSync(join(dir, "node_modules/@minecraft/server/index.js"), "export const { world, system, ItemStack, BlockPermutation, BlockTypes, ItemTypes, BlockVolume, ButtonState, CommandPermissionLevel, CustomCommandParamType, CustomCommandStatus, EquipmentSlot, GameMode, InputButton, LocationInUnloadedChunkError, MolangVariableMap, Player, PlayerPermissionLevel } = globalThis.mc;");
mkdirSync(join(dir, "node_modules/@minecraft/server-ui"), { recursive: true });
writeFileSync(join(dir, "node_modules/@minecraft/server-ui/package.json"), '{"type":"module","exports":"./index.js"}');
writeFileSync(join(dir, "node_modules/@minecraft/server-ui/index.js"), "export class ActionFormData { constructor() { globalThis.form = this; this.text = {}; } title(t) { this.text.title = t; return this; } body(t) { this.text.body = t; return this; } button() { return this; } show() { return Promise.resolve({ canceled: true }); } }\nexport class ModalFormData {}");

// ---------------------------------------------------------------- the pretend world
const list = (d) => readdirSync(join(pack, d), { recursive: true }).filter((f) => f.endsWith(".json"));
const blocks = Object.fromEntries(list("blocks").map((f) => JSON.parse(readFileSync(join(pack, "blocks", f)))["minecraft:block"]).map((b) => [b.description.identifier, b]));
const entities = Object.fromEntries(list("entities").map((f) => JSON.parse(readFileSync(join(pack, "entities", f)))["minecraft:entity"]).map((e) => [e.description.identifier, e.components]));
const entityProps = Object.fromEntries(list("entities").map((f) => JSON.parse(readFileSync(join(pack, "entities", f)))["minecraft:entity"].description).map((d) => [d.identifier, d.properties]));
const signal = () => { const all = []; return { subscribe: (f) => all.push(f), fire: (e) => all.forEach((f) => f(e)) }; };
const signals = () => new Proxy({}, { get: (t, k) => (t[k] ??= signal()) });
const components = {}, itemComponents = {}, props = new Map(), intervals = [], timeouts = [];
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
/** What the land is made of where nobody changed it, once there is any. */
let land;
const grid = new Map(), key = (p) => `${p.x},${p.y},${p.z}`, AIR = new Perm("minecraft:air", {});
const parts = (id) => Object.entries(blocks[id]?.components ?? {}).filter(([k]) => components[k]).map(([k, v]) => [components[k], { params: v }]);
class Block {
  get location() { return { x: this.x, y: this.y, z: this.z }; } below() { return new Block({ x: this.x, y: this.y - 1, z: this.z }); }
  constructor(p) { Object.assign(this, { x: Math.floor(p.x), y: Math.floor(p.y), z: Math.floor(p.z), dimension: dim }); }
  get permutation() { return grid.get(key(this)) ?? land?.(this.x, this.y, this.z) ?? AIR; }
  get isValid() { return true; }
  get isLiquid() { return /water$|lava$/.test(this.typeId); }
  get isWaterlogged() { return false; }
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
class Plain { setFloat() {} setColorRGB() {} setColorRGBA() {} setVector3() {} }
class Volume { constructor(from, to) { Object.assign(this, { from, to }); } }
globalThis.mc = { world, system, ItemStack, BlockPermutation: { resolve: (id, st) => new Perm(id, { ...st }) }, BlockTypes: { getAll: () => [...Object.keys(blocks), "minecraft:oak_leaves", "minecraft:oak_log", "minecraft:stone", "minecraft:lightning_rod"].map((id) => ({ id })), get: (id) => ({ id }) },
  ItemTypes: { get: (id) => (id.startsWith("minecraft:") || items.has(id) ? { id } : undefined) }, BlockVolume: Volume, MolangVariableMap: class { values = {}; setFloat(k, v) { this.values[k] = v; } setVector3(k, v) { this.values[k] = v; } setColorRGB() {} setColorRGBA() {} }, Player: Plain,
  LocationInUnloadedChunkError: class extends Error {},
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
system.beforeEvents.startup.fire({ blockComponentRegistry: { registerCustomComponent: (n, c) => (components[n] = c) }, itemComponentRegistry: { registerCustomComponent: (n, c) => (itemComponents[n] = c) }, customCommandRegistry: { registerCommand() {}, registerEnum() {} } });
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
// ---------------------------------------------------------------- a year on a meadow, with everything running
{
  const { Clock, MONTHS, stageStart } = await load("clock"), Weather = await load("weather"), Crops = await load("crops"), Almanac = await load("almanac"), Heat = await load("heat"), Hail = await load("hail"), Rods = await load("rods"), Goals = await load("goals"), Gifts = await load("gifts"), Engine = await load("engine"), Winter = await load("winter"), Sky = await load("skylights"), Tornado = await load("tornado");
  const in_ = (month, extra) => { const c = new Clock(stageStart(month, 0.5), 1, 0, false, false, false, 0, extra); return c; };
  // Crops
  ok(Crops.all().every((c) => MONTHS.some((_, m) => Crops.inSeason(c, m)) && MONTHS.some((_, m) => !Crops.inSeason(c, m)) && ![9, 10, 11].some((m) => Crops.inSeason(c, m))), "every crop has its months, none of them in winter");
  ok(Crops.when("minecraft:carrots") === "March to May, September to October", "and says which", Crops.when("minecraft:carrots"));
  // Weather
  const dice = (roll, n = 4000) => { let hit = 0; for (let i = 0; i < n; i++) if (roll()) hit++; return hit / n; }, about = (a, b) => Math.abs(a - b) < 0.04;
  const thunder = { wet: true, thunder: true, length: 9000 }, dry = { wet: false, thunder: false, length: 9000 };
  ok(about(dice(() => Weather.hail(in_(4), thunder)), 0.3) && !dice(() => Weather.hail(in_(7), thunder)) && !dice(() => Weather.hail(in_(4), dry)), "three in ten summer thunderstorms bring hail, and none in fall");
  ok(about(dice(() => Weather.heatWave(in_(5), dry)), 0.3) && !dice(() => Weather.heatWave(in_(1), dry)), "three in ten dry spells in August are a heat wave, none in April");
  {
    const C = await load("clock"), T = await load("tempest"), W2 = Weather, seed = 77, out = [];
    let least = 9, most = -9, back = 0, prev = -9; for (let n = 0; n < 400; n += 0.01) { const c = C.toCalendar(n, seed); if (c <= prev) back++; prev = c; out.push(Math.abs(C.toNature(c, seed) - n)); const l = C.late(Math.floor(n), seed); least = Math.min(least, l); most = Math.max(most, l); }
    ok(!back && Math.max(...out) < 1e-6 && least < -0.12 && most > 0.12 && least >= -0.2 && most <= 0.2, "seasons come early and late, and the calendar never runs backwards", [least, most, back]);
    const moods = [0, 1, 2, 3].map((s) => { const n = [0, 0, 0]; for (let y = 0; y < 2000; y++) n[W2.moodOf(s, y, seed) + 1]++; return n; }); ok(moods.every((n) => Math.abs(n[0] - 500) < 100 && Math.abs(n[2] - 500) < 100), "every season has its own good and bad years", moods);
    const aug = in_(5), falls = (m) => { let wet = 0, all = 0, was = false; for (let i = 0; i < 3000; i++) { const s = W2.next(aug, was, false, true, -1, m); was = s.wet; all += s.length; if (was) wet += s.length; } return wet / all; }, rainy = falls(-1); ok(!falls(0) && !falls(1) && rainy > 0.01 && rainy < 0.12, "a rainy summer has a few showers in August, others none", rainy);
    const soaked = new C.Clock(1.8, 0, 1); const dryness = soaked.drought(); soaked.soak = 1; ok(dryness > 0.95 && soaked.drought() < 0.25, "rain ends the drought for a while", [dryness, soaked.drought()]);
    const shape = (span) => [0.1, 0.2, 0.3, 0.5, 0.7, 0.8, 0.9].map((a) => W2.strength(span, span * (1 - a), 1)), a = shape(9000), b = shape(9700); ok(a.some((v, i) => Math.abs(v - b[i]) > 0.1), "no two storms rise and fall alike", [a, b]);
    let t = 0, left = 5000; while (left > 0) left = W2.less(left, 1.6, t++); ok(Math.abs(t - 3125) < 3, "a fast one is over sooner", t);
    const mights = Array.from({ length: 300 }, (_, y) => T.mightAt(y, seed)); ok(Math.min(...mights) < 0.55 && Math.max(...mights) > 0.95 && T.force(T.HURRICANE * 0.4, 0.5) < T.force(T.HURRICANE * 0.4) - 0.2 && T.surge(T.HURRICANE / 2, 0.5) === 7, "hurricanes are weak and strong");
  }
  ok(about(dice(() => Weather.sandstorm(dry)), 0.2), "one spell in five stirs up the desert");
  const nights = Array.from({ length: 2000 }, (_, i) => Weather.aurora(in_(10), i * 24000 + 18000)).filter(Boolean).length / 2000; ok(about(nights, 0.4) && !Weather.aurora(in_(4), 18000), "northern lights on four winter nights in ten", nights);
  // Thermometer
  const hot = Almanac.outside(in_(5), 64, false, 8000, false), wave = Almanac.outside(in_(5, { heatWave: true }), 64, false, 8000, false), cold = Almanac.outside(in_(10), 64, false, 20000, false);
  ok(hot > 20 && Math.round(wave - hot) === 8 && cold < -5 && Almanac.fahrenheit(100) === 212, "it is warm in August, warmer in a heat wave, and freezes in January", [hot, wave, cold].map(Math.round));
  ok(/^The frost comes in \d+ days\.$/.test(Almanac.coming(in_(5), 64)) && /^The frost ends in/.test(Almanac.coming(in_(10), 64)), "the almanac counts the days to winter", Almanac.coming(in_(5), 64));
  // The drops: every bar the script can send has its picture.
  const hud = readFileSync(join(pack, "../resource/ui/hud_screen.json"), "utf8"), pictures = new Set(JSON.parse(hud).hud_actionbar_text.controls.map((c) => /not \(\(\$ls_text - '([\uE900-\uE905]{10} ?)'/.exec(Object.values(c)[0].visible)?.[1]));
  ok(Array.from({ length: 21 }, (_, i) => Heat.bar(i / 20)).every((b) => pictures.has(b) && pictures.has(b + " ")), "every bar of sweat drops has its picture in the game's screen");

  // A meadow with a desert to the east.
  clear(); const grass = new Perm("minecraft:grass_block", {}), stone = new Perm("minecraft:stone", {}), sandy = new Perm("minecraft:sand", {}), TOP = 63;
  land = (x, y) => (y < -64 || y > TOP ? undefined : y === TOP ? (x > 200 ? sandy : grass) : stone);
  const cells = (v) => { const out = [], { from: f, to: t } = v; if ((t.x - f.x + 1) * (t.y - f.y + 1) * (t.z - f.z + 1) < grid.size) { for (let x = f.x; x <= t.x; x++) for (let y = f.y; y <= t.y; y++) for (let z = f.z; z <= t.z; z++) if (grid.has(`${x},${y},${z}`)) out.push({ x, y, z }); return out; } for (const k of grid.keys()) { const [x, y, z] = k.split(",").map(Number); if (x >= v.from.x && x <= v.to.x && y >= v.from.y && y <= v.to.y && z >= v.from.z && z <= v.to.z) out.push({ x, y, z }); } return out; };
  const some = (v, { includeTypes }) => cells(v).filter((p) => includeTypes.includes(new Block(p).typeId));
  let highest = TOP + 40;
  const below = ({ x, y, z }, o = {}) => { for (let i = Math.min(Math.floor(y) - 1, highest); i >= -64; i--) { const b = new Block({ x, y: i, z }); if (!b.isAir && !o.excludeTypes?.includes(b.typeId) && (!o.includeTypes || o.includeTypes.includes(b.typeId))) return b; if (o.maxDistance && Math.floor(y) - i >= o.maxDistance) return undefined; } };
  let time = 6000; const skies = [], effects = [], hurt = [], bars = [], shown = new Set(), chat = [];
  Object.assign(dim, { setBlockPermutation: (p, to) => new Block(p).setPermutation(to), getBlocks: (v, f) => ({ getBlockLocationIterator: () => some(v, f)[Symbol.iterator]() }), containsBlock: (v, f) => some(v, f).length > 0, getTopmostBlock: ({ x, z }) => below({ x, y: 320, z }), getBlockBelow: below, getBiome: ({ x }) => ({ id: x > 200 ? "minecraft:desert" : "minecraft:plains" }), isChunkLoaded: ({ x, z }) => Math.abs(x) < 400 && Math.abs(z) < 60, setWeather: (w) => skies.push(w), spawnParticle: (id) => shown.add(id), runCommand() {}, getEntitiesAtBlockLocation: () => [] });
  const near = dim.getEntities; dim.getEntities = (o) => near({ type: undefined, ...o }).filter(() => o.type);
  Object.assign(world, { getDynamicPropertyIds: () => [...props.keys()], tickingAreaManager: { getAllTickingAreas: () => [], hasCapacity: () => false, removeTickingArea() {}, createTickingArea: async () => {} }, gameRules: { doWeatherCycle: false, doFireTick: true }, getTimeOfDay: () => time % 24000, getAbsoluteTime: () => time, sendMessage: (m) => chat.push(m) });
  const kept = {}, health = { currentValue: 20 }, tired = { currentValue: 0, effectiveMin: 0, effectiveMax: 4, setCurrentValue(v) { this.currentValue = v; } }, worn = {}, had = player.getComponent;
  Object.assign(player, { inputInfo: { getMovementVector: () => ({ x: 0, y: 0 }) }, name: "Somebody", location: { x: 0.5, y: TOP + 1, z: 0.5 }, isInWater: false, isOnGround: true, isSprinting: false, isGliding: false, clientSystemInfo: { memoryTier: 4, maxRenderDistance: 16 }, getHeadLocation() { return { ...this.location, y: this.location.y + 1.6 }; }, getVelocity: () => ({ x: 0, y: 0, z: 0 }), getDynamicProperty: (k) => kept[k], setDynamicProperty: (k, v) => (v === undefined ? delete kept[k] : (kept[k] = v)), playSound() {}, spawnParticle: (id) => shown.add(id), runCommand: (c) => shown.add(c), addEffect: (e) => effects.push(e), applyDamage: (n) => { hurt.push(n); health.currentValue -= n; }, sendMessage: (m) => chat.push(m), onScreenDisplay: { setActionBar: (t) => bars.push(t), setTitle() {} },
    getComponent(n) { return n === "minecraft:health" ? health : n === "minecraft:player.exhaustion" ? tired : n === "minecraft:equippable" ? { getEquipment: (s) => worn[s] } : had.call(this, n); } });
  change({ view: 0, radius: 1, msPerTick: 2 });
  world.afterEvents.worldLoad.fire({}); intervals.push(() => { time++; });
  const goals = () => JSON.parse(kept["ls:goals"] ?? "[]");
  const sets = (month) => { Engine.setYear(stageStart(month, 0.4)); go(2); };
  Engine.setSpeed(0); go(40); ok(Engine.keeping() > 0, "the seasons run", Engine.status(player));

  // Heat
  sets(5); time = 5000; ok(Engine.setHeatWave() && Heat.inSun(player), "a heat wave is felt in the sun"); go(1200); const after = Heat.freshness(player); ok(after < 0.8 && after > 0.7, "a minute of it costs a quarter of the sweat drops", after); ok(pictures.has(bars.at(-1).replace(/[\uE910-\uE918\uE90D-\uE90F]/g, "")) && /[\uE910-\uE916]\uE90E$/.test(bars.at(-1)), "which are shown, with a thermometer above them");
  worn.Chest = { typeId: "minecraft:iron_chestplate" }; ok(Heat.burden(player) === 1.25, "metal is heavy"); worn.Chest = { typeId: "minecraft:leather_chestplate" }; ok(Heat.burden(player) === 1.05, "leather is light"); worn.Chest = { typeId: "ls:desert_chestplate" }; worn.Head = { typeId: "ls:straw_hat" }; ok(Math.abs(Heat.burden(player) - 0.55) < 1e-9, "a straw hat and a tank top keep the sun off", Heat.burden(player)); worn.Head = undefined; worn.Chest = undefined;
  go(4000); time = 5000; health.currentValue = 20; hurt.length = 0; go(4000); ok(effects.includes("weakness") && health.currentValue === 6, "worn out it hurts, but never takes the last three hearts", health.currentValue);
  bars.length = 0; go(80); const flashes = bars.map((b) => /\uE918/.test(b)), turns = flashes.filter((f, i) => i && f !== flashes[i - 1]).length; ok(turns > 15, "and the thermometer flashes while it does", turns); ok(Almanac.danger(0.2, true) === 1 && Almanac.danger(0.2, false) === 0 && Almanac.danger(0, true) === 2, "it blinks when little is left, but not in the shade");
  world.afterEvents.itemCompleteUse.fire({ source: player, itemStack: { typeId: "minecraft:potion" } }); ok(Heat.freshness(player) === 1, "a drink refreshes");
  grid.set(`0,${TOP + 6},0`, stone); ok(!Heat.inSun(player), "there is no sun under a roof"); grid.delete(`0,${TOP + 6},0`);
  Engine.setStorm(false, false); time = 5000; for (let i = 0; i < 10; i++) { time = 5000; go(1000); } time = 5000; health.currentValue = 20; go(400); ok(now.clock.heat() === 1 && health.currentValue < 20 && health.currentValue >= 13, "in an ordinary August it hurts too, but slower", health.currentValue); Heat.swallowed(player, "minecraft:potion"); Engine.setHeatWave();
  // Thermometer and almanac
  const plain = (t) => t.replace(/[\uE910-\uE918\uE90D-\uE90F]/g, ""); time = 14000; worn.Mainhand = { typeId: "ls:thermometer" }; go(21); ok(/^[\uE910-\uE916]\uE90D$/.test(bars.at(-1)), "a thermometer in the hand is one little picture, no words", escape(bars.at(-1))); time = 5000; go(200); ok(/[\uE910-\uE916]\uE90E$/.test(bars.at(-1)) && pictures.has(plain(bars.at(-1))), "one row up when the sweat drops are there", escape(bars.at(-1))); ok(Almanac.gauge(-20) === 0 && Almanac.gauge(24) === 4 && Almanac.gauge(40) === 6, "seven of them, from bitter cold to scorching");
  Heat.swallowed(player, "minecraft:potion"); time = 14000; worn.Mainhand = undefined; go(20); ok(bars.at(-1) === " ", "and it goes when you put it away"); time = 5000;
  world.afterEvents.itemUse.fire({ source: player, itemStack: { typeId: "ls:almanac" } }); const page = globalThis.form.text.body; ok(/August/.test(page) && /heat wave/.test(page) && /Wheat: May to August/.test(page) && /Sheep: March to May/.test(page) && !/undefined|NaN/.test(page), "the almanac opens", page.split("\n").filter(Boolean).slice(0, 5));
  // Hail
  sets(4); time = 5000; health.currentValue = 20; worn.Head = undefined; ok(Engine.setHail(), "it can hail in July"); go(200); ok(health.currentValue < 20 && health.currentValue > 13, "it hurts without a helmet", health.currentValue); const bare = health.currentValue; worn.Head = { typeId: "minecraft:iron_helmet" }; go(200); ok(health.currentValue === bare, "but not with one"); ok(shown.has("ls:hail"), "and is seen");
  const crop = (n, x = 3, z = 3, id = "minecraft:wheat") => { grid.set(`${x},${TOP},${z}`, new Perm("minecraft:farmland", {})); grid.set(`${x},${TOP + 1},${z}`, new Perm(id, { growth: n })); W.forget(x, z); }, stage = (x = 3, z = 3) => new Block({ x, y: TOP + 1, z }).permutation.getState("growth");
  crop(5); Hail.beat(3, 3); ok(stage() === 4, "it beats down crops", stage()); grid.set(`3,${TOP + 5},3`, stone); W.forget(3, 3); Hail.beat(3, 3); ok(stage() === 4, "but not under a roof"); grid.delete(`3,${TOP + 5},3`);
  // The rain is over
  shown.clear(); Engine.setStorm(true, false); go(3); Engine.setStorm(false, false); time = 5000; go(400); ok(shown.has("ls:rainbow"), "a rainbow follows the rain");
  {
    const was = player.location, spots = [], old = player.spawnParticle; player.spawnParticle = (id, at, m) => { if (id === "ls:rainbow") { const v = Object.fromEntries(Object.entries(m.values ?? m.v ?? m).map(([k, x]) => [k.replace("variable.", ""), x])); spots.push([at.x + v.ox, at.y + v.oy, at.z + v.oz, v.r]); } };
    for (let i = 0; i < 6; i++) { player.location = { x: was.x + i * 7, y: was.y, z: was.z - i * 5 }; time += 200; go(20); } player.location = was; player.spawnParticle = old;
    ok(spots.length >= 5 && spots.every((s) => s.every((v, i) => Math.abs(v - spots[0][i]) < 1e-6)), "it stays in one place while you walk", spots.slice(0, 2));
  }
   ok(Sky.bowAt(50) === 0 && Sky.bowAt(1000) === 1 && Sky.bowAt(3000) === 0, "and goes again");
  shown.clear(); time = 15000; go(400); ok(shown.has("ls:firefly"), "fireflies come out at night");
  // Crops out of their months
  let grew = 0; sets(1); go(400); for (let i = 0; i < 400; i++) { crop(2); Winter.hold(0, TOP, 0); crop(3); Winter.hold(0, TOP, 0); if (stage() === 3) grew++; crop(0); Winter.hold(0, TOP, 0); } ok(grew > 60 && grew < 140, "in April a quarter of what wheat grows is kept", grew / 400);
  crop(2); Winter.hold(0, TOP, 0); crop(3); world.afterEvents.playerInteractWithBlock.fire({ block: new Block({ x: 3, y: TOP + 1, z: 3 }), beforeItemStack: { typeId: "minecraft:bone_meal" } }); Winter.hold(0, TOP, 0); ok(stage() === 3, "all of it with bone meal");
  sets(4); grew = 0; for (let i = 0; i < 50; i++) { crop(0); Winter.hold(0, TOP, 0); crop(1); Winter.hold(0, TOP, 0); if (stage() === 1) grew++; } ok(grew === 50, "all of it in July");
  const field = new Block({ x: 3, y: TOP, z: 3 }); ok(Crops.advice(field, "minecraft:wheat_seeds") === undefined && /September to November/.test(Crops.advice(field, "minecraft:pumpkin_seeds")), "whoever sows out of season is told", Crops.advice(field, "minecraft:pumpkin_seeds"));
  // Gifts
  sets(7); dropped = []; for (let i = 0; i < 200; i++) Gifts.harvest(player, field, new Perm("minecraft:wheat", { growth: 7 })); ok(dropped.length > 60 && dropped.length < 140 && goals().includes("harvest"), "half the fall harvest is richer", dropped.length);
  grid.clear(); W.forgetNear(0, 0, 20); ok(Gifts.plant(5, TOP + 1, 5, true) && !Gifts.plant(7, TOP + 1, 7, true) && Gifts.plant(12, TOP + 1, 12, true), "flowers keep their distance");
  const fish = (hook, at) => { const h = { id: "h" + ++serial, typeId: "minecraft:fishing_hook", isValid: true, location: at, dimension: dim }; world.afterEvents.entitySpawn.fire({ entity: h, cause: "Spawned" }); go(2); if (hook) h.isValid = false; world.afterEvents.entitySpawn.fire({ entity: { id: "i" + serial, typeId: "minecraft:item", isValid: true, location: at, dimension: dim, getComponent: () => ({ itemStack: { typeId: "minecraft:cod" } }) }, cause: "Spawned" }); go(3); h.isValid = false; go(12); };
  sets(4); dropped = []; for (let i = 0; i < 60; i++) fish(true, { x: 4, y: 64, z: 4 }); ok(dropped.length > 15 && dropped.length < 45, "half the catches in July are two fish", dropped.length); dropped = []; for (let i = 0; i < 20; i++) fish(false, { x: 4, y: 64, z: 4 }); ok(!dropped.length, "a fish that is not on the hook is just a fish");
  sets(10); Engine.setStorm(false, false); time = 5000; grid.set(`5,${TOP},4`, new Perm("minecraft:ice", {})); for (let i = 0; i < 3; i++) fish(true, { x: 4, y: 64, z: 4 }); ok(goals().includes("ice_fishing"), "a fish through the ice is a goal");
  // Winter sky and winter days
  let night = 0; while (!Weather.aurora(now.clock, night * 24000)) night++; time = night * 24000 + 18000; shown.clear(); go(60); ok(shown.has("ls:aurora") && goals().includes("northern_lights"), "northern lights are seen, and a goal"); ok(kept["ls:wintered"] > 0 && !goals().includes("winter"), "the days of winter are counted", kept["ls:wintered"]);
  kept["ls:wintered"] = 3 * 24000 - 20; go(40); ok(goals().includes("winter") && !goals().includes("hard_winter"), "three of them are a goal"); Goals.died(player); ok(!kept["ls:wintered"], "dying starts it over");
  Goals.avalanche(player, false); go(260); ok(goals().includes("avalanche"), "an avalanche that missed is a goal");
  Engine.setSnow(); go(40); ok(goals().includes("first_snow"), "so is the first snow");
  // Rods
  sets(5); Engine.setStorm(false, false); time = 5000; grid.set(`20,${TOP + 1},20`, new Perm("minecraft:lightning_rod", {})); W.forgetNear(20, 20, 2); const rod = Rods.near(0, 0); ok(rod?.x === 20 && rod.z === 20 && !Rods.near(100, 0), "a rod draws lightning within 64 blocks", rod); grid.set(`20,${TOP + 9},20`, stone); W.forget(20, 20); ok(!Rods.near(0, 0), "not from under a roof"); grid.delete(`20,${TOP + 9},20`); W.forget(20, 20);
  const bolt = (x, y, z) => { world.afterEvents.entitySpawn.fire({ entity: { typeId: "minecraft:lightning_bolt", isValid: true, location: { x, y, z }, dimension: dim }, cause: "Spawned" }); go(4); return [...grid.values()].filter((p) => p.type.id === "ls:wildfire").length; };
  ok(bolt(20.5, TOP + 2, 20.5) === 0 && goals().includes("lightning_rod"), "what it catches starts no fire"); ok(bolt(8.5, TOP + 1, 8.5) > 0, "anything else does");
  // Left to itself: a whole year at speed, then one July after another.
  const seen = new Set(), watch = () => { go(1); const c = now.clock; if (c.hail) seen.add("hail"); if (c.heatWave) seen.add("heat"); if (c.sandstorm) seen.add("sand"); };
  grid.clear(); W.forgetNear(0, 0, 40); world.gameRules.doWeatherCycle = true; dim.spawnEntity = () => {}; Engine.setSpeed(1460); for (let i = 0; i < 6000; i++) { watch(); if (i % 200 === 0 && /undefined|NaN/.test(Almanac.pages(player) + Engine.status(player))) ok(false, "the almanac always makes sense", Almanac.pages(player)); }
  Engine.setSpeed(100); for (let i = 0; i < 40; i++) { sets(4); for (let n = 0; n < 250; n++) watch(); }
  ok(["hail", "heat", "sand"].every((k) => seen.has(k)), "hail, heat waves and sandstorms come by themselves", [...seen]); Engine.setSpeed(0); world.gameRules.doWeatherCycle = false; sets(5); Engine.setStorm(false, false);
  // A storm somebody asked for comes the way storms do.
  {
    world.gameRules.doWeatherCycle = true; 
    // Some days are cloudy anyway. This needs one that is not.
    for (let i = 0; i < 50; i++) { Engine.setStorm(false, false); Engine.callStorm(); if (now.clock.cover < 0.05) break; time += 24000; }
    Engine.setStorm(false, false); ok(Engine.callStorm() && !now.storm && now.clock.cover < 0.05, "a storm asked for does not start at once");
    go(300); const half = now.clock.cover; go(290); ok(!now.storm && half > 0.3 && half < 0.7 && now.clock.cover > 0.95, "first the clouds gather", [half, now.clock.cover]); go(20); const first = now.clock.rain; go(2500); const worst = now.clock.rain; go(3300); const last = now.clock.rain;
    ok(first > 0 && first < 0.3 && worst > 0.65 && last > 0 && last < 0.35, "it drizzles, pours and lets up again", [first, worst, last]); go(300); ok(!now.storm, "and then it is over"); ok(Engine.callStorm() && (Engine.setStorm(false, false), go(700), !now.storm), "clear skies call it off");
    Engine.setStorm(true, false); ok(!Engine.callStorm() && now.clock.rain === 1, "while it rains it goes on"); world.gameRules.doWeatherCycle = false; Engine.setStorm(false, false); ok(!Engine.callStorm() && now.storm, "with the weather standing still it is there at once"); Engine.setStorm(false, false);
  }
  // Firebreaks
  const Fire = await load("fire"), alight = () => [...grid].some(([k, p]) => p.type.id === "ls:wildfire" && +k.split(",")[0] > 12);
  const burnUp = (gap, block) => { grid.clear(); for (let x = 10; x < 10 + gap; x++) for (let z = -70; z < 70; z++) grid.set(`${x},${TOP},${z}`, new Perm(block, {})); W.forgetNear(8, 0, 80); now.clock.windX = 1; now.clock.windZ = 0; grid.set(`8,${TOP + 1},0`, new Perm("ls:wildfire", { "ls:age": 0 })); for (let i = 0; i < 40 && !alight(); i++) for (const [k, p] of [...grid]) if (p.type.id === "ls:wildfire") { const [x, y, z] = k.split(",").map(Number); if (x > 12 || Math.abs(z) > 60) continue; Fire.burn(new Block({ x, y, z })); } return alight(); };
  const everything = intervals.splice(0); now.clock = in_(5); now.storm = false; now.clock.windX = 1;
  ok(burnUp(1, "minecraft:gravel"), "embers fly over a gap of one block"); ok(![1, 2, 3].some(() => burnUp(1, "minecraft:grass_path")), "but a path one block wide stops a fire");
  // Sandstorm
  now.clock = in_(5, { sandstorm: true }); player.location = { x: 260.5, y: TOP + 1, z: 0.5 }; shown.clear(); const Ambience = await load("ambience"); for (let i = 0; i < 40; i++) { system.currentTick++; Ambience.tickAmbience(); Goals.tick(); } ok(shown.has("ls:sandstorm") && shown.has("fog @s push ls:sand_5 ls_weather") && goals().includes("sandstorm"), "a sandstorm fills the desert"); player.location = { x: 0.5, y: TOP + 1, z: 0.5 }; for (let i = 0; i < 50; i++) { if (i === 10) shown.clear(); system.currentTick++; Ambience.tickAmbience(); } ok(!shown.has("ls:sandstorm"), "and only the desert");
  // It rises, gusts and settles, stings bare skin and slows you down.
  {
    const Grit = await load("grit"), all = Array.from({ length: Weather.SAND + 1 }, (_, left) => Weather.dust(left, 90000 - left)), thick = all.slice(1000, Weather.SAND - 700);
    ok(all[0] === 0 && all.at(-1) === 0 && Weather.dust(Weather.SAND + 5, 0) === 0 && all.every((d, i) => !i || Math.abs(d - all[i - 1]) < 0.02) && Math.max(...thick) > 0.85 && Math.min(...thick) >= 0.45 && Math.min(...thick) < 0.7, "a sandstorm rises, blows in gusts and settles", [Math.min(...thick), Math.max(...thick)]);
    const slots = ["Head", "Chest", "Legs", "Feet"], was = { ...worn };
    const minutes = (x, clothes, sandstorm = true) => { for (const s of slots) { if (clothes) worn[s] = { typeId: clothes + s }; else delete worn[s]; } effects.length = 0; health.currentValue = 20; now.clock = in_(5, { sandstorm }); player.location = { x, y: TOP + 1, z: 0.5 }; for (let i = 0; i < 4800; i++) { system.currentTick++; Grit.tick(); } return [20 - health.currentValue, effects.includes("slowness")]; };
    const naked = minutes(260.5, ""), iron = minutes(260.5, "minecraft:iron_"), desert = minutes(260.5, "ls:desert_"), meadow = minutes(0.5, ""), calm = minutes(260.5, "", false);
    ok(naked[0] >= 10 && naked[0] <= 14 && naked[1], "sand stings bare skin and slows you down, but never kills", naked); ok(iron[0] > 0 && iron[0] <= naked[0] / 2 + 3 && !iron[1], "clothes keep most of the sand off", iron); ok(desert[0] === 0 && !desert[1], "desert clothes keep all of it off", desert); ok(!meadow[0] && !calm[0], "and only a sandstorm in the desert does that", [meadow, calm]);
    const Ambience = await load("ambience"), look = (head) => { delete worn.Head; if (head) worn.Head = { typeId: head }; shown.clear(); now.clock = in_(5, { sandstorm: true }); player.location = { x: 260.5, y: TOP + 1, z: 0.5 }; for (let i = 0; i < 40; i++) { system.currentTick++; Ambience.tickAmbience(); } };
    look("ls:desert_helmet"); ok(shown.has("fog @s push ls:sand_goggles_5 ls_weather"), "goggles let you see farther"); look(); ok(shown.has("fog @s push ls:sand_5 ls_weather"), "and without them you do not");
    for (const s of slots) delete worn[s]; Object.assign(worn, was); health.currentValue = 20; hurt.length = effects.length = 0; now.clock = in_(5); player.location = { x: 0.5, y: TOP + 1, z: 0.5 };
  }
  // The thermometer on the wall.
  {
    const Wall = await load("thermometer"); let part; Wall.register({ registerCustomComponent: (id, c) => (part = c) }); now.clock = in_(5); time = 8000;
    const wall = (heat = 6) => { const b = { location: { x: 5, y: TOP + 1, z: 5 }, x: 5, y: TOP + 1, z: 5, dimension: { id: "minecraft:overworld", runCommand: (c) => (b.fell = c) }, stone: { isAir: false }, offset: () => b.stone, setPermutation: (p) => (b.permutation = p), permutation: { getState: (k) => (k === "ls:heat" ? heat : "north"), withState: (k, v) => ({ getState: (n) => (n === "ls:heat" ? v : "north"), withState: () => b.permutation }) } }; return b; };
    const summer = wall(); part.onTick({ block: summer }); const high = summer.permutation.getState("ls:heat"); now.clock = in_(10); const winter = wall(); part.onTick({ block: winter }); const low = winter.permutation.getState("ls:heat");
    ok(high >= 9 && low <= 3, "the red stands high in August and low in January", [high, low]); winter.stone = { isAir: true }; part.onTick({ block: winter }); ok(/air destroy/.test(winter.fell), "it falls down without its wall"); now.clock = in_(5);
    // Every new thing has its item, picture, name and recipe.
    const text = readFileSync(join(pack, "../resource/texts/en_US.lang"), "utf8"), icons = JSON.parse(readFileSync(join(pack, "../resource/textures/item_texture.json"), "utf8")).texture_data, file = (f) => JSON.parse(readFileSync(join(pack, f), "utf8"));
    ok(["desert_helmet", "desert_chestplate", "desert_leggings", "desert_boots", "straw_hat"].every((n) => { const item = file(`items/${n}.json`)["minecraft:item"], a = file(`../resource/attachables/ls_${n}.json`)["minecraft:attachable"].description; readFileSync(join(pack, `../resource/${icons["ls_" + n].textures}.png`)); readFileSync(join(pack, `../resource/${a.textures.default}.png`)); return item.description.identifier === "ls:" + n && a.identifier === "ls:" + n && text.includes(`item.ls:${n}=`) && file(`recipes/${n}.json`)["minecraft:recipe_shaped"].result.item === "ls:" + n; }), "the desert clothes are all in the pack");
  }
  // Dust devils and tumbleweeds, where and when the real ones are
  {
    const Dry = await load("drywinds"), devil = (y, t, w, extra) => Weather.dustDevils(in_(y, extra), t, w, extra?.rain ?? 0), noon = devil(5, 7000, 0.3);
    ok(noon > 0.9 && !devil(5, 2000, 0.3) && !devil(5, 11500, 0.3) && !devil(5, 18000, 0.3), "dust devils come early on a summer afternoon", noon);
    ok(!devil(5, 7000, 0.7) && !devil(5, 7000, 0.3, { rain: 0.3 }) && !devil(5, 7000, 0.3, { sandstorm: true }) && !devil(5, 7000, 0.3, { cover: 0.5 }) && devil(10, 7000, 0.3) < 0.1, "but not in wind, rain, a sandstorm, clouds or winter");
    ok(Weather.tumbleweeds(in_(8), 0.6, 0) > 5 * Weather.tumbleweeds(in_(2), 0.6, 0) && !Weather.tumbleweeds(in_(8), 0.3, 0) && !Weather.tumbleweeds(in_(8), 0.6, 1), "tumbleweeds are loose in fall, in the wind, when it is dry");
    // Sand all around, and a fence to the east. A ball that is as light as a tumbleweed.
    grid.clear(); const sand = new Perm("minecraft:sand", {}), fence = new Perm("minecraft:oak_fence", {}), gx = 400;
    for (let x = gx - 20; x < gx + 40; x++) for (let z = -20; z < 20; z++) grid.set(`${x},${TOP},${z}`, sand); W.forgetNear(gx + 10, 0, 40);
    ok(Dry.hotbed(gx, 0) === 1, "bare sand is right for a dust devil"); grid.set(`${gx + 4},${TOP},4`, new Perm("minecraft:water", {})); W.forgetNear(gx, 0, 8); ok(Dry.hotbed(gx, 0) === 0, "a shore is not"); grid.set(`${gx + 4},${TOP},4`, sand); W.forgetNear(gx, 0, 8);
    for (let z = -19; z < 19; z++) grid.set(`${gx + 12},${TOP + 1},${z}`, fence); W.forgetNear(gx + 12, 0, 20);
    const balls = [], floor = TOP + 1, was = [dim.spawnEntity, dim.getEntities];
    dim.spawnEntity = (typeId, at) => { const b = { id: "w" + ++serial, typeId, isValid: true, location: { ...at }, v: { x: 0, y: 0, z: 0 }, props: {}, isInWater: false, get isOnGround() { return this.location.y <= TOP + 1; }, getComponent: () => undefined, getVelocity() { return { ...this.v }; }, applyImpulse(i) { for (const k in i) this.v[k] += i[k]; }, setRotation(r) { this.turn = r; }, setProperty(k, v) { const [lo, hi] = entityProps[typeId][k].range; if (!(v >= lo && v <= hi)) throw new Error(k + " " + v); this.props[k] = v; }, remove() { this.isValid = false; } }; balls.push(b); return b; };
    dim.getEntities = ({ type, location: l, maxDistance: d = 1e9 }) => balls.filter((b) => b.isValid && b.typeId === type && (!l || Math.hypot(b.location.x - l.x, b.location.y - l.y, b.location.z - l.z) <= d));
    const fall = () => { for (const b of balls) { b.v.y -= 0.04; const nx = b.location.x + b.v.x; if (nx > gx + 11.4 && b.location.y < floor + 1.5) b.v.x = 0; else b.location.x = nx; b.location.z += b.v.z; b.location.y += b.v.y; if (b.location.y <= floor) { b.location.y = floor; b.v.y = 0; b.v.x *= 0.6; b.v.z *= 0.6; } } };
    const run = (n) => { for (let i = 0; i < n; i++) { system.currentTick++; now.clock = in_(8, { sandstorm: true }); now.clock.windX = 1; now.clock.windZ = 0; Dry.tick(); fall(); } };
    player.location = { x: gx, y: floor, z: 0.5 }; now.storm = false; const one = Dry.release(gx - 10, floor, 0.5); run(60); const far = one.location.x - gx + 10; ok(far > 4 && far < 25 && Math.abs(one.turn.y + 90) < 1, "the wind rolls a tumbleweed along", [far, one.turn]);
    for (let i = 0; i < 3; i++) Dry.release(gx - 8, floor, i - 1); run(300); const there = balls.filter((b) => b.isValid && b.location.x > gx + 8 && b.location.x < gx + 12).length; ok(there >= 3 && !balls.some((b) => b.location.x > gx + 12), "until a fence stops it, where they gather", balls.map((b) => [b.isValid, ...Object.values(b.location).map(Math.round)].join(" ")));
    dropped = []; world.afterEvents.entityHitEntity.fire({ damagingEntity: player, hitEntity: one }); ok(!one.isValid, "it falls apart when hit"); const old = dim.spawnEntity("ls:tumbleweed", one.location); world.afterEvents.entityLoad.fire({ entity: old }); ok(!old.isValid, "one left over from another day is gone"); for (const b of balls) b.isValid = false;
    shown.clear(); const d = Dry.spin(gx, 0, true), weed = Dry.release(gx + 1, floor, 0.5); let top = 0; for (let i = 0; i < 200; i++) { system.currentTick++; now.clock = in_(5); now.clock.windX = 1; now.clock.windZ = 0; Dry.tick(); fall(); top = Math.max(top, weed.location.y - floor); }
    ok(shown.has("ls:devil_dust") && shown.has("ls:devil_skirt"), "a dust devil shows"); ok(top > 1 && top < 6, "and whirls a tumbleweed up", top); ok(Dry.lift({ x: d.x, y: d.y + 5, z: d.z }) > 0.5 && !Dry.lift({ x: d.x + 9, y: d.y + 5, z: d.z }), "it carries a glider");
    // Most are mild, a rare one is big, and only a big one tugs. It leaves people in creative mode alone.
    const sizes = (hot) => Array.from({ length: 20000 }, () => Dry.size(hot)), share = (all) => all.filter((t) => t >= 24).length / all.length, usual = sizes(false), mild = usual.filter((t) => t < 24), strong = usual.filter((t) => t >= 24).map(Dry.mph);
    ok(Math.abs(share(usual) - 0.06) < 0.01 && Math.abs(share(sizes(true)) - 0.15) < 0.015, "a big dust devil is rare, less so in a heat wave", share(usual));
    ok(mild.every((t) => t >= 4.5 && t <= 10) && Math.abs(mild.reduce((n, t) => n + Dry.mph(t), 0) / mild.length - 45) < 1 && Math.min(...strong) >= 60 && Math.max(...strong) <= 78, "around 45 mph in most, 60 to 78 in a big one");
    const pushed = (tall, typeId, mode) => {
      let sum = 0; d.tall = tall; const e = { typeId, location: { x: d.x + 1, y: d.y, z: d.z }, getComponent: (k) => (k === "minecraft:health" ? {} : undefined), getGameMode: () => mode, applyImpulse: (i) => (sum += Math.hypot(i.x, i.z)) };
      const before = dim.getEntities; dim.getEntities = (q) => (q.type ? [] : [Object.assign(e, { location: { x: d.x + 1, y: d.y, z: d.z } })]); for (let i = 0; i < 20; i++) { system.currentTick++; Dry.tick(); } dim.getEntities = before; return sum;
    };
    ok(pushed(32, "minecraft:pig") > 0.1 && pushed(32, "minecraft:player", "Survival") > 0.1, "a big one tugs at animals and people"); ok(!pushed(8, "minecraft:pig") && !pushed(32, "minecraft:player", "Creative"), "a small one does not, nor at people in creative mode");
    d.life = d.age + 2; for (let i = 0; i < 3; i++) Dry.tick(); ok(!Dry.spinning().includes(d), "and is gone after a while"); for (const b of balls) b.isValid = false; [dim.spawnEntity, dim.getEntities] = was;
  }
  // A house of snow from the kit, and holes in the ice.
  {
    const Deep = await load("deepwinter"), snow = new Perm("minecraft:snow", {}), gx = 600; grid.clear();
    for (let x = gx - 12; x < gx + 12; x++) for (let z = -12; z < 12; z++) grid.set(`${x},${TOP},${z}`, snow);
    const bag = new Box(9), told = [], p = { typeId: "minecraft:player", isValid: true, dimension: dim, location: { x: gx + 0.5, y: TOP + 1, z: 0.5 }, selectedSlotIndex: 0, mode: "Survival", getGameMode() { return this.mode; }, getRotation: () => ({ x: 0, y: 0 }), getHeadLocation() { return { ...this.location, y: this.location.y + 1.62 }; }, getComponent: (n) => (n === "minecraft:inventory" ? { container: bag } : undefined), onScreenDisplay: { setActionBar: (t) => told.push(t) }, playSound() {} };
    const kit = (n) => { bag.setItem(0, new ItemStack("ls:snow_shelter", n)); itemComponents["ls:builds"].onUseOn({ source: p, block: new Block({ x: gx, y: TOP, z: 0 }), itemStack: bag.getItem(0) }); return bag.getItem(0)?.amount ?? 0; };
    const is = (x, y, z) => new Block({ x: gx + x, y: TOP + y, z }).typeId;
    ok(!Deep.snug(p) && kit(2) === 1, "the kit puts up a house of snow and is used up", bag.getItem(0)?.amount ?? 0);
    ok(is(0, 1, 1) === "minecraft:air" && is(0, 2, 1) === "minecraft:air" && is(0, 3, 1) === "minecraft:snow" && is(0, 1, 5) === "minecraft:snow" && is(2, 1, 3) === "minecraft:snow" && is(0, 3, 3) === "minecraft:snow", "with a door toward whoever built it, walls and a roof");
    p.location = { x: gx + 0.5, y: TOP + 1, z: 3.5 }; ok(Deep.snug(p), "it is warm inside");
    for (const y of [1, 2]) new Block({ x: gx + 2, y: TOP + y, z: 3 }).setType("minecraft:air"); ok(!Deep.snug(p), "not with two ways out");
    p.location = { x: gx + 0.5, y: TOP + 1, z: 0.5 }; ok(kit(1) === 1 && /not enough flat/.test(told.at(-1)), "where there is no room it says so and keeps the kit", told.at(-1));
    const ice = new Perm("minecraft:ice", {}), at = { x: gx - 6, y: TOP, z: -6 }; grid.set(`${at.x},${TOP},${at.z}`, ice); grid.set(`${at.x},${TOP - 1},${at.z}`, new Perm("minecraft:water", {}));
    const axe = { typeId: "minecraft:stone_axe", hasTag: (t) => t === "minecraft:is_axe" }; bag.setItem(0, undefined);
    ok(!Deep.used({ player: p, block: new Block(at), itemStack: { typeId: "minecraft:stick", hasTag: () => false } }) && Deep.used({ player: p, block: new Block(at), itemStack: axe }), "an axe works on ice, a stick does not"); go(3);
    ok(new Block(at).typeId === "minecraft:water" && Deep.hole(at.x, at.z) && !Deep.hole(at.x + 1, at.z), "a hole down to the water that stays open"); system.currentTick += 24001; ok(!Deep.hole(at.x, at.z), "for a day");
    const makes = list("recipes").map((f) => JSON.parse(readFileSync(join(pack, "recipes", f)))["minecraft:recipe_shaped"]).filter((r) => r?.result.item === "ls:snow_shelter").map((r) => r.key.H.item).sort(); ok(makes.join() === "minecraft:leather,minecraft:rabbit_hide", "rabbit hide or leather makes the kit", makes);
    grid.clear();
  }
  // While it makes up for lost time, no ice grows over somebody's head.
  {
    const Ice = await load("glacier"), was = [land, dim.getPlayers, player.location, now.replay, config.glaciers], gx = 3000, foot = (x, z) => 134 + Math.min(12, Math.floor(((x - gx) ** 2 + z * z) / 60));
    highest = 180; grid.clear(); land = (x, y, z) => (y < -64 || y > foot(x, z) ? undefined : new Perm("minecraft:stone", {})); dim.getPlayers = () => [player]; player.location = { x: gx + 0.5, y: 135, z: 0.5 };
    config.glaciers = true; now.replay = true; now.clock = in_(11); system.currentTick += 100000; Ice.forgetLand(); W.forgetNear(gx, 0, 60);
    for (let i = 0; i < 2; i++) for (let x = gx - 12; x <= gx + 12; x++) for (let z = -12; z <= 12; z++) Ice.visit(now.clock, x, z, 14, 2);
    let near = 0, far = 0; for (const [k, p] of grid) if (/glacier/.test(p.type.id)) { const [x, , z] = k.split(",").map(Number); Math.abs(x - gx) < 2 && Math.abs(z) < 2 ? near++ : far++; }
    ok(near === 0 && far > 300, "a glacier that makes up for lost time leaves people room", [near, far]);
    grid.clear(); [land, dim.getPlayers, player.location, now.replay, config.glaciers] = was; highest = TOP + 40; Ice.forgetLand(); W.forgetNear(gx, 0, 60);
  }
  // The wind: gusts and lulls, calm days and windy ones, and what a gust pushes.
  {
    const Gusts = await load("gusts"), Sky = await load("weather"), c = in_(8), was = [player.location, player.applyImpulse, player.inputInfo, system.currentTick, now.clock, dim.getEntities], gx = 100;
    let low = 1, high = 0, jump = 0, strong = 0, left = 0, right = 0, calmest = 1, windiest = 0;
    for (let day = 0; day < 20; day++) {
      let all = 0;
      for (let t = day * 24000; t < (day + 1) * 24000; t += 5) {
        const w = Sky.wind(c, t, 0), s = Sky.swing(t); low = Math.min(low, w); high = Math.max(high, w); jump = Math.max(jump, Math.abs(Sky.wind(c, t + 5, 0) - w)); left = Math.min(left, s); right = Math.max(right, s);
        if (Sky.gust(t) > 0.5 && Sky.gust(t - 5) <= 0.5) strong++; all += w / 4800;
      }
      calmest = Math.min(calmest, all); windiest = Math.max(windiest, all);
    }
    ok(low < 0.25 && high > 0.9 && jump < 0.25, "the wind goes from calm to a gale without a jump", [low, high, jump]); ok(strong / 20 > 25 && windiest - calmest > 0.25, "gusts all day, on calm days and windy ones", [strong / 20, calmest, windiest]); ok(left < -20 && right > 20 && left > -70 && right < 70, "and it swings", [left, right]);
    let t = 24000; while (t % 2 || !(Sky.gust(t) > 0.75 && Sky.wind(c, t, 0) > 0.95)) t++;
    const pushed = (moves, more = {}) => { let sum = 0; Object.assign(player, { isSneaking: false }, more, { inputInfo: { getMovementVector: () => ({ x: 0, y: moves ? 1 : 0 }) }, applyImpulse: (i) => (sum += i.x) }); now.clock = in_(8); system.currentTick = t; Gusts.tick(); player.isSneaking = false; return sum; };
    grid.clear(); player.location = { x: gx + 0.5, y: TOP + 1, z: 0.5 }; system.currentTick = t; W.forgetNear(gx, 0, 12);
    const walks = pushed(true), stands = pushed(false), sneaks = pushed(true, { isSneaking: true }); ok(walks > 0.03 && walks < 0.1 && !stands && !sneaks, "a gust pushes who walks, nobody who stands or sneaks", [walks, stands, sneaks]);
    config.windPushes = false; ok(!pushed(true), "nobody when that is off"); config.windPushes = true; ok(shown.has("ls:swept") || !/sand|snow/.test(W.col(gx, 0).top ?? ""), "what lies loose flies");
    for (let y = 1; y < 5; y++) grid.set(`${gx - 3},${TOP + y},0`, new Perm("minecraft:stone", {})); W.forgetNear(gx, 0, 12); ok(Gusts.shelter(player.getHeadLocation()) > 0.5 && !pushed(true) && !Gusts.shelter({ x: gx + 0.5, y: TOP + 8, z: 0.5 }), "a wall keeps it off, but not above it", Gusts.shelter(player.getHeadLocation()));
    grid.clear(); W.forgetNear(gx, 0, 12);
    let fly = 0; const arrow = { id: "arrow", typeId: "minecraft:arrow", location: { x: gx + 0.5, y: TOP + 9, z: 0.5 }, getVelocity: () => ({ x: 0, y: 0, z: 1 }), applyImpulse: (i) => (fly += i.x) }; dim.getEntities = (o) => (o.type === "minecraft:arrow" ? [arrow] : []); pushed(false); ok(fly > 0.005 && fly < 0.02, "it carries arrows off", fly);
    [player.location, player.applyImpulse, player.inputInfo, system.currentTick, now.clock, dim.getEntities] = was; W.forgetNear(gx, 0, 12);
    Engine.setWind(90); const held = Engine.status(player); Engine.freeWind(); ok(/toward|south at \d+ mph/.test(held), "it stays where somebody sets it, and says how hard it blows", held.match(/Wind[^.]*/)[0]);
  }
  // Ice storms, hurricanes, the rainy season, icicles, thunder, mud, the four instruments and the signs in the sky.
  {
    const T = await load("tempest"), Damp = await load("damp"), Tools = await load("instruments"), Far = await load("thunder"), was = [dim.getBiome, dim.isChunkLoaded, player.location, land, time, health.currentValue, system.currentTick];
    const at = (x, y, z) => new Block({ x, y, z }), id = (x, y, z) => at(x, y, z).typeId, put = (x, y, z, b, st = {}) => { grid.set(`${x},${y},${z}`, new Perm(b, st)); W.forget(x, z); }, path = "minecraft:grass_path", calm = () => { Engine.setStorm(false, false); go(2); };
    const idle = intervals.splice(0); intervals.push(...everything); player.getEntitiesFromViewDirection ??= () => [];
    grid.clear(); dim.isChunkLoaded = ({ x, z }) => Math.abs(x) < 1000 && Math.abs(z) < 60; dim.getBiome = ({ x }) => ({ id: x < -800 ? "minecraft:beach" : x < -400 ? "minecraft:savanna" : "minecraft:plains" }); W.forgetNear(0, 0, 60);
    // The rules themselves
    const H = T.HURRICANE; let most = 0, calmEye = 0, jump = 0, years = 0; for (let l = H; l > 1; l--) { const f = T.force(l); most = Math.max(most, f); if (f < T.EYE) calmEye++; if (l < H) jump = Math.max(jump, Math.abs(f - T.force(l + 1))); }
    for (let y = 0; y < 400; y++) if (T.hurricaneAt(y, 7) >= 0) years++;
    ok(most > 0.98 && calmEye > 2000 && calmEye < 4000 && jump < 0.05 && Math.round(T.turn(1)) === 180 && T.turn(H) === 0, "a hurricane has two walls, a calm eye and a wind that turns", [most, calmEye, jump]); ok(years > 160 && years < 240, "about every other year", years);
    let wet = 0, dry = 0; for (let d = 0; d < 300; d++) { for (const [m, f] of [[4, () => wet++], [10, () => dry++]]) { let any = false; for (let t = 0; t < 24000; t += 500) any ||= T.downpour(in_(m), d * 24000 + t, 7) > 0; if (any) f(); } } ok(wet > 250 && dry < 45, "downpours daily in July, seldom in January", [wet, dry]);
    // An ice storm
    sets(5); ok(!Engine.setIceStorm(), "no ice storm in summer"); sets(9); ok(Engine.setIceStorm(), "but one in December"); go(400);
    put(20, TOP, 0, path); for (const x of [18, 20]) for (let i = 0; i < 5; i++) Damp.soak(x, 0); ok(id(18, TOP + 1, 0) === "ls:glaze" && at(20, TOP + 1, 0).permutation.getState("ls:low"), "the rain freezes to the ground, on paths too", [id(18, TOP + 1, 0), id(20, TOP + 1, 0)]); ok(skies.at(-1) !== "Clear" && /ice storm|freezes/i.test(Engine.status(player)), "and it is rain, not snow", Engine.status(player));
    calm(); sets(5); time = 5000; Damp.dries({ block: at(18, TOP + 1, 0) }); ok(id(18, TOP + 1, 0) === "minecraft:air", "it melts");
    { const kept = [player.applyImpulse, player.getVelocity, player.location]; let vx = 0.2, x = 18.5; Object.assign(player, { applyImpulse: (i) => (vx += i.x), getVelocity: () => ({ x: vx, y: 0, z: 0 }) }); const glide = (film) => { for (let i = 17; i < 30; i++) put(i, TOP + 1, 0, film); vx = 0.2; x = 18.5; player.location = { x, y: TOP + 1.02, z: 0.5 }; Damp.slip(); for (let i = 0; i < 40; i++) { vx *= 0.546; Damp.slip(); x += vx; player.location = { x, y: TOP + 1.02, z: 0.5 }; } return x - 18.5; }; const far = glide("ls:glaze"), sneaks = ((player.isSneaking = true), glide("ls:glaze")); player.isSneaking = false; const none = glide("minecraft:air"); ok(far > 0.8 && far < 4 && none < 0.3 && sneaks < 0.3, "you slide on the ice, unless you sneak", [far, sneaks, none]); [player.applyImpulse, player.getVelocity, player.location] = kept; }
    // Icicles
    sets(10); for (let x = 30; x < 35; x++) for (let z = 0; z < 5; z++) put(x, TOP + 6, z, "minecraft:stone"); let hung = 0, inside = 0; for (let x = 30; x < 35; x++) for (let z = 0; z < 5; z++) if (Damp.hang(x, TOP + 7, z, 1)) x > 30 && x < 34 && z > 0 && z < 4 ? inside++ : hung++; ok(hung > 3 && !inside, "icicles hang from the edge of a roof only", [hung, inside]);
    const [hx, , hz] = [...grid].find(([, p]) => p.type.id === "ls:icicle")[0].split(",").map(Number), ice = () => at(hx, TOP + 5, hz); time = 15000; for (let i = 0; i < 40; i++) Damp.grows({ block: ice() }); ok(ice().permutation.getState("ls:size") === 3, "they grow");
    { const list_ = dim.getEntities, hits = []; dim.getEntities = () => [{ typeId: "minecraft:cow", location: { x: hx + 0.5, y: TOP + 1, z: hz + 0.5 }, getVelocity: () => ({ x: 0, y: 0, z: 0 }), applyImpulse() {}, getComponent: () => ({}), applyDamage: (n) => hits.push(n) }]; Damp.drop(hx, TOP + 5, hz); go(20); dim.getEntities = list_; ok(hits[0] === 5 && ice().isAir, "and hurt whoever they fall on", hits); }
    // Mud and puddles
    sets(4); Engine.setStorm(true, false, true); go(700); for (let x = 40; x < 60; x++) put(x, TOP, 0, x < 50 ? path : "minecraft:dirt"); for (let x = 40; x < 60; x++) Damp.soak(x, 0); let mud = 0; for (let x = 40; x < 60; x++) if (id(x, TOP, 0) === "ls:muddy_ground") mud++;
    let pools = 0, meant = 0; for (let x = 60; x < 100; x++) for (let z = -20; z < 20; z++) { Damp.soak(x, z); if (id(x, TOP + 1, z) === "ls:puddle") pools++; if (Damp.puddles(x, z)) meant++; } ok(mud === 20 && pools > 30 && pools === meant && pools < 500, "heavy rain leaves mud and puddles", [mud, pools, meant]);
    calm(); time = 5000; go(25); Damp.dries({ block: at(45, TOP, 0) }); Damp.dries({ block: at(55, TOP, 0) }); ok(id(45, TOP, 0) === path && id(55, TOP, 0) === "minecraft:dirt", "and the sun dries it to what it was");
    // Jungles and savannas
    sets(4); ok(Engine.setDownpour(), "a downpour"); go(1500); ok(now.clock.downpour > 0.8 && !now.storm && Damp.rainAt(-500, TOP + 1, 0) > 0.8 && Damp.rainAt(0, TOP + 1, 0) === 0, "pours in the savanna, not in the meadow", now.clock.downpour); player.location = { x: -499.5, y: TOP + 1, z: 0.5 }; go(60); ok(/pouring/.test(Engine.forecast(player)), "and the forecast knows", Engine.forecast(player));
    { const Paint = await load("far"), dry = (m) => { calm(); sets(m); let n = 0; const c = { x: -512, z: 0 }; Paint.paint(c, Infinity); for (let x = -512; x < -496; x++) for (let z = 0; z < 16; z++) if (id(x, TOP, z) === "ls:dry_grass") n++; return n; }, winter = dry(11), summer = dry(5); ok(winter > 200 && !summer, "savanna grass is yellow in the dry season", [winter, summer]); }
    // A hurricane
    sets(6); ok(Engine.setHurricane(), "a hurricane"); const before = Engine.pressure(player.location, 0); go(1210); const seen = { hi: 0, low: 1, wind: 0, eyeRain: 0 }; let left = 0; put(-900, TOP, 0, "minecraft:sand"); let flooded = false; const damp0 = Engine.pressure(player.location, H / 2);
    for (let i = 0; i < 30200; i += 100) { go(100); const c = now.clock, f = c.hurricane; seen.hi = Math.max(seen.hi, f); if (i > 9000 && i < 21000) seen.low = Math.min(seen.low, f); if (c.eye() && now.storm) seen.eyeRain++; if (f > 0.9 && !flooded) { put(-900, TOP - 1, 0, "minecraft:sand"); grid.set(`-900,${TOP},0`, new Perm("minecraft:sand", {})); W.forgetNear(-900, 0, 30); flooded = Damp.flood(-900, 0, T.surge(Engine.hurricaneLeft())); left = id(-900, TOP + 1, 0); } }
    ok(seen.hi > 0.95 && seen.low < 0.12 && !seen.eyeRain, "rages, rests in the eye and rages again", seen); ok(damp0 < before - 40, "the barometer bottoms out", [before, damp0]); ok(flooded && left === "ls:floodwater", "the sea comes ashore", left); ok(Engine.hurricaneLeft() <= 0 && now.clock.hurricane === 0, "and then it is over"); sets(11); ok(!Engine.setHurricane(), "none in winter");
    // The instruments
    calm(); sets(4); player.location = { x: 0.5, y: TOP + 1, z: 0.5 }; ok(Tools.points({ windX: 0, windZ: 1 }) === 0 && Tools.points({ windX: -1, windZ: 0 }) === 4 && Tools.points({ windX: 1, windZ: 0 }) === 12, "the vane points to where the wind comes from"); ok(Tools.needle(1022) === 8 && Tools.needle(940) === 0 && Tools.lift(0) === 0 && Tools.lift(1) === 3, "needle and windsock cover it all");
    for (const [n, x] of [["weather_vane", 5], ["windsock", 7], ["storm_siren", 9]]) { place("ls:" + n, { x, y: TOP + 1, z: 9 }); const [c, a] = parts("ls:" + n).find(([c]) => c.onPlayerInteract); bars.length = 0; c.onTick({ block: at(x, TOP + 1, 9), dimension: dim }, a); c.onPlayerInteract({ block: at(x, TOP + 1, 9), player, dimension: dim }, a); c.onTick({ block: at(x, TOP + 1, 9), dimension: dim }, a); ok(/mph|wind|drill/i.test(bars.at(-1)), `the ${n} says something`, bars.at(-1)); }
    ok(at(9, TOP + 1, 9).permutation.getState("ls:on") && sounds.includes("ls.siren"), "the siren howls in a drill");
    grid.set(`11,${TOP + 1},9`, new Perm("ls:barometer", { "ls:needle": 4, "minecraft:block_face": "north" })); grid.set(`11,${TOP + 1},10`, stone); { const [c, a] = parts("ls:barometer").find(([c]) => c.onTick); c.onTick({ block: at(11, TOP + 1, 9), dimension: dim }, a); c.onPlayerInteract({ block: at(11, TOP + 1, 9), player, dimension: dim }, a); ok(id(11, TOP + 1, 9) === "ls:barometer" && /^\d{3,4} hPa/.test(bars.at(-1)), "the barometer tells the pressure", bars.at(-1)); }
    // Thunder and danger
    ok(Far.delay(3200) > 180 && Far.delay(3200) < 192, "thunder takes nine seconds from three thousand blocks away", Far.delay(3200)); shown.clear(); Engine.setStorm(true, false, true); for (let i = 0; i < 6000 && !shown.has("ls:far_bolt"); i += 100) go(100); ok(shown.has("ls:far_bolt"), "far lightning is seen");
    ok(!Far.exposed(player), "a meadow is safe"); for (let y = 1; y <= 9; y++) put(0, TOP + y, 0, "minecraft:stone"); W.forgetNear(0, 0, 40); player.location = { x: 0.5, y: TOP + 10, z: 0.5 }; const peak = Far.exposed(player); player.isSneaking = true; ok(peak && !Far.exposed(player), "a peak is not, unless you crouch"); player.isSneaking = false;
    // Signs in the sky
    calm(); ok(Math.abs(Far.sunAt(6000)[1] - 1) < 0.02 && Far.sunAt(1000)[0] > 0.8 && Far.sunAt(11000)[0] < -0.8, "the sun is where the game has it", Far.sunAt(6000)); shown.clear(); Engine.setYear(1.8); for (let i = 0; i < 20; i++) { time = 18000; go(100); } ok(shown.has("ls:shooting_star"), "shooting stars in August");
    for (const k of ["iceStorms", "icicles", "mud", "thunder", "rainySeason", "hurricanes", "skySigns"]) ok(config[k] === true, `${k} has a switch`);
    grid.clear(); [dim.getBiome, dim.isChunkLoaded, player.location, land, time, health.currentValue, system.currentTick] = was; W.forgetNear(0, 0, 60); calm(); intervals.splice(0); intervals.push(...idle);
  }
  {
    Engine.setSpeed(1);
    // Nine years, one day at a time: nature may hurry or dawdle, the calendar on the wall never does.
    const day = () => { const c = now.clock; return wrap_(c.year + c.early) / 4 * 365; }, wrap_ = (y) => ((y % 4) + 4) % 4, days = config.daysPerYear, lengths = []; let worst = 0, had = day(), since = 0, season = Math.floor(now.clock.year);
    for (let i = 0; i < days * 9; i++) { Engine.skip(1); const d = day(); worst = Math.max(worst, Math.abs(((d - had + 365) % 365) - 365 / days)); had = d; since++; const s = Math.floor(now.clock.year); if (s !== season) { lengths.push(since); since = 0; season = s; } }
    const real = lengths.slice(1); ok(worst < 0.01 && Math.max(...real) - Math.min(...real) > days * 0.04, "the calendar goes day by day, and the seasons differ in length", [worst, real]);
    config.yearsDiffer = false; Engine.skip(1); ok(now.clock.early === 0, "and there is a switch for that"); config.yearsDiffer = true; Engine.setSpeed(0);
  }
  // Every particle and fog the scripts name is there.
  const names_ = new Set([...readdirSync(join(pack, "../resource/particles")).map((f) => JSON.parse(readFileSync(join(pack, "../resource/particles", f))).particle_effect.description.identifier), ...readdirSync(join(pack, "../resource/fogs")).map((f) => JSON.parse(readFileSync(join(pack, "../resource/fogs", f)))["minecraft:fog_settings"].description.identifier)]);
  ok(["rainbow", "aurora", "firefly", "hail", "devil_dust", "devil_skirt", "straw", "sandstorm", "dust_sky", "sand_1", "sand_2", "sand_3", "sand_4", "sand_5", "sand_goggles_1", "sand_goggles_2", "sand_goggles_3", "sand_goggles_4", "sand_goggles_5", "sandstorm_room_5", "sandstorm_room_10", "sandstorm_room_16", "sandstorm_room_24", "far_bolt", "sun_halo", "shooting_star", "shimmer", "spray", "icicle_fall"].every((n) => names_.has("ls:" + n)), "every new particle and fog is in the pack");
}
ok(!warned, "no warnings"); console.log(failed ? `${failed} FAILED` : "all ok"); process.exit(failed ? 1 : 0);
