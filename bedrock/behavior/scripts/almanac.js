import { rainySeason } from "./tempest.js";
import { EquipmentSlot, system, world } from "@minecraft/server";
import { ActionFormData } from "@minecraft/server-ui";
import { Clock, now, wrap } from "./clock.js";
import { config } from "./config.js";
import * as W from "./world.js";
import * as Crops from "./crops.js";
import * as Survive from "./survive.js";
import * as Goals from "./goals.js";
import { daysUntil, players, forecast } from "./engine.js";
import { leftOf, underRoof, byFire, rowTaken } from "./warmth.js";
import { freshness } from "./heat.js";

/** A book that knows the date, how long it is until winter, what the sky is up to, and what to sow and breed this month. And a thermometer. */
const ALMANAC = "ls:almanac", THERMOMETER = "ls:thermometer";
const ANIMALS = ["sheep", "cow", "pig", "chicken", "rabbit"].map((n) => "minecraft:" + n);
/** °C for every eighth of a year, starting on the first day of spring, down in the valley. */
const YEAR = [2, 11, 18, 24, 17, 8, -2, -10, -1];

// ---------------------------------------------------------------- how warm it is

const midday = (time) => Math.cos(((time - 8000) / 24000) * 2 * Math.PI);

/** Only for reading: what freezes and what melts is up to the clock, and this always agrees with it. */
export function outside(clock, y, snowy, time, rain) {
  const at = clock.local(y) * 2, i = Math.min(7, Math.floor(at));
  // Warmest early in the afternoon, coldest before dawn.
  const t = YEAR[i] + (YEAR[i + 1] - YEAR[i]) * (at - i) + 4 * midday(time) - 3 * rain + clock.chill + (clock.heatWave ? 8 : 0);
  if (clock.freezing(y)) return Math.min(-1, t) - (clock.blizzard ? 8 * rain : 0);
  if (snowy) return Math.min(-2, t - 14);
  return clock.rime > 0.2 ? Math.min(0, t) : Math.max(1, t);
}

/** Where there are no seasons: deserts burn by day and are cold at night, jungles hardly change. */
export const seasonless = (clock, dry, time) => (dry ? 28 + 12 * midday(time) : 27 + 3 * midday(time)) + 0.5 * clock.chill + (clock.heatWave ? 5 : 0);

export const fahrenheit = (c) => Math.round(c * 1.8 + 32);

/** In °C, at any spot. Walls keep out some of the cold and some of the heat, and a fire warms. */
export function warmthAt(x, y, z, roof, fire) {
  const climate = W.climate(x, y, z), time = world.getTimeOfDay();
  let t = climate & 3 ? outside(now.clock, y, (climate & 2) > 0, time, now.clock.rain) : seasonless(now.clock, (climate & W.SANDY) > 0, time);
  if (roof) t += (12 - t) * 0.25;
  return fire ? t + 14 : t;
}

/** The same where somebody stands. */
export function temperature(p) {
  const { x, y, z } = p.getHeadLocation();
  return warmthAt(Math.floor(x), Math.floor(y), Math.floor(z), underRoof(p), byFire(p));
}

const FROM = [-8, 0, 10, 18, 26, 34];
/** Which of seven pictures shows it, 0 to 6: from bitter cold to scorching. */
export const gauge = (t) => FROM.filter((from) => t >= from).length;

function holdsThermometer(p) {
  const worn = p.getComponent("minecraft:equippable");
  return p.dimension.id === "minecraft:overworld" && !!worn && (worn.getEquipment(EquipmentSlot.Mainhand)?.typeId === THERMOMETER || worn.getEquipment(EquipmentSlot.Offhand)?.typeId === THERMOMETER);
}

/** Below this much warmth or freshness the thermometer starts to blink. */
const LOW = 0.3;
/** 0 = fine, 1 = little left, 2 = it hurts. exposed: out in it right now. */
export const danger = (left, exposed) => (left > LOW || !exposed ? 0 : left > 0 ? 1 : 2);

/**
 * A little thermometer above the hunger bar: while you hold one, and by itself as soon as the cold or the sun wears you down.
 * It blinks when little is left, and flashes and shakes while it hurts. This is what the action bar has to say for it, after the
 * flames or sweat if there are any: which picture, and how many rows up. Our ui/hud_screen.json draws it.
 */
export function thermometer(p, rows, risk = 0, hot = false) {
  const t = system.currentTick, flash = risk === 2 ? (t >> 2) % 2 === 0 : risk === 1 && t % 24 < 8;
  return String.fromCharCode(flash ? (hot ? 0xe918 : 0xe917) : 0xe910 + gauge(temperature(p)), 0xe90d + rows);
}

const showing = new Set();
export function tick() {
  if (system.currentTick % 10) return;
  for (const p of players()) {
    if (leftOf(p) < 1 || freshness(p) < 1) {
      showing.delete(p.id);
      continue;
    }
    const icon = holdsThermometer(p) ? thermometer(p, rowTaken(p) ? 1 : 0) : "";
    if (icon) p.onScreenDisplay.setActionBar(icon);
    else if (showing.has(p.id)) p.onScreenDisplay.setActionBar(" ");
    if (icon) showing.add(p.id);
    else showing.delete(p.id);
  }
}

// ---------------------------------------------------------------- what the book says

/** Minecraft days until the ground freezes here, or thaws. */
export function coming(clock, y, days = (by) => (by * config.daysPerYear) / 4) {
  const frozen = clock.freezing(y);
  for (let by = 0.005; by < 4; by += 0.005) {
    if (new Clock(wrap(clock.year + by)).freezing(y) === frozen) continue;
    const n = Math.max(1, Math.round(days(by)));
    return `The frost ${frozen ? "ends" : "comes"} in ${n} day${n === 1 ? "" : "s"}.`;
  }
  return frozen ? "Up here it is always winter." : "It never freezes here.";
}

const nameOf = (id) => id.slice(10, 11).toUpperCase() + id.slice(11);
const names = (all) => all.join(", ") || "Nothing";

export function pages(p) {
  const clock = now.clock, { x, y, z } = p.location, at = [Math.floor(x), Math.floor(y), Math.floor(z)], t = temperature(p), month = clock.month();
  const seasons = (W.climate(...at) & 3) > 0, today = [`§l${clock.date()}§r, ${clock.stage()}`, `${Math.round(t)} °C / ${fahrenheit(t)} °F`, seasons ? coming(clock, at[1], daysUntil) : W.climate(...at) & W.TROPIC && clock.downpour >= 0 ? (rainySeason(clock) ? "It is the rainy season, until November." : "It is the dry season, until May.") : "This land has no winter.", forecast(p)];
  if (!seasons) return today.join("\n\n");
  // Winter grows nothing at all, whatever the settings say about the rest of the year.
  const growing = month < 9 ? Crops.all().filter((c) => !config.cropSeasons || Crops.inSeason(c, month)).map(Crops.nameOf) : [];
  const cold = Survive.harsh() > 0 && clock.freezing(at[1]), young = cold ? [] : ANIMALS.filter((a) => !config.breedingSeasons || Survive.inSeason(a, month)).map(nameOf);
  today.push(`§lAt this time of year§r\nGrowing well: ${names(growing)}\nHaving young: ${names(young)}`);
  if (config.cropSeasons) today.push("§lWhen to sow§r\n" + Crops.all().map((c) => `${Crops.nameOf(c)}: ${Crops.when(c)}`).join("\n"));
  if (config.breedingSeasons) today.push("§lWhen animals have young§r\n" + ANIMALS.map((a) => `${nameOf(a)}: ${Survive.mating(a)}`).join("\n"));
  return today.join("\n\n");
}

/** Somebody opened the book. */
export function used(p, item) {
  if (item !== ALMANAC) return;
  if (p.dimension.id !== "minecraft:overworld") return p.sendMessage("There are no seasons here, and no sky to read.");
  p.playSound("item.book.page_turn", { volume: 0.6 });
  new ActionFormData().title("Almanac").body(pages(p)).button("Goals of the year").button("Close").show(p).then(({ canceled, selection }) => {
    if (!canceled && selection === 0 && p.isValid) return Goals.open(p);
  }).catch((e) => console.warn(`Living Seasons: ${e}`));
}
