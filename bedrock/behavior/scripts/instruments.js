import { system } from "@minecraft/server";
import { clamp, now } from "./clock.js";
import * as Gusts from "./gusts.js";
import * as Tempest from "./tempest.js";
import * as Tornado from "./tornado.js";
import { pressure } from "./engine.js";

/** The weather vane, the windsock, the barometer and the storm siren. */
const FROM = ["north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"];
const BEHIND = { north: [0, 1], south: [0, -1], west: [1, 0], east: [-1, 0] };
const here = (b) => b.dimension.id === "minecraft:overworld";

/** Where the wind comes from, in sixteenths of a circle: 0 is north, 4 is east. */
export const points = (clock) => ((Math.round((Math.atan2(-clock.windX, clock.windZ) * 180) / Math.PI / 22.5) % 16) + 16) % 16;
/** 0 hangs down, 3 stands straight out. */
export const lift = (wind) => clamp(Math.floor(wind / 0.2), 0, 3);
/** 1020 millibars and more is 8, and every step down is four. The last one is for hurricanes. */
export const needle = (millibars) => clamp(Math.round((millibars - 988) / 4), 0, 8);

const windOn = (b) => (here(b) ? Gusts.at({ x: b.x + 0.5, y: b.y + 1.1, z: b.z + 0.5 }) : 0);
const fall = (b) => void b.dimension.runCommand(`setblock ${b.x} ${b.y} ${b.z} air destroy`);
function show(b, states) {
  let p = b.permutation;
  for (const k in states) if (p.getState(k) !== states[k]) p = p.withState(k, states[k]);
  if (p !== b.permutation) b.setPermutation(p);
}
const gone = (b) => b && (b.isAir || b.isLiquid);

function vane(sock) {
  return {
    onTick({ block: b }) {
      if (gone(b.below())) return fall(b);
      const wind = windOn(b), states = wind >= 0.04 ? { "ls:points": points(now.clock) } : {};
      if (sock) states["ls:lift"] = lift(wind);
      show(b, states);
    },
    onPlayerInteract({ block: b, player }) {
      const mph = Tempest.mph(now.clock, windOn(b));
      player?.onScreenDisplay.setActionBar(mph < 1 ? "No wind here" : `Wind from the ${FROM[Math.floor((points(now.clock) + 1) / 2) % 8]}, ${mph} mph (${Math.round(mph * 1.609)} km/h)`);
    },
  };
}

/** Blocks from which a siren notices a tornado, and ticks one howl lasts. */
const NOTICES = 300, HOWL = 100;
/** Sirens somebody is trying out, and until when. */
const drills = new Map();
const key = (b) => `${b.x},${b.y},${b.z},${b.dimension.id}`;

export const danger = ({ x, z }) => (Tornado.current() ? Math.hypot(Tornado.current().x - x, Tornado.current().z - z) < NOTICES : false) || now.clock.hurricane > 0.7;

const siren = {
  onTick({ block: b }) {
    const t = system.currentTick, until = drills.get(key(b)) ?? 0, was = b.permutation.getState("ls:on"), on = until > t || (here(b) && danger(b));
    if (until && until <= t) drills.delete(key(b));
    show(b, { "ls:on": on });
    if (on && (!was || t % HOWL < 20)) b.dimension.playSound("ls.siren", { x: b.x + 0.5, y: b.y + 0.8, z: b.z + 0.5 }, { volume: 5 });
  },
  onPlayerInteract({ block: b, player }) {
    drills.set(key(b), system.currentTick + 2 * HOWL);
    player?.onScreenDisplay.setActionBar("Just a drill");
  },
};

const barometer = {
  onTick({ block: b }) {
    const [dx, dz] = BEHIND[b.permutation.getState("minecraft:block_face")] ?? [0, 0];
    if ((dx || dz) && gone(b.offset({ x: dx, y: 0, z: dz }))) return fall(b);
    show(b, { "ls:needle": needle(here(b) ? pressure(b.location, 0) : 1015) });
  },
  onPlayerInteract({ block: b, player }) {
    if (!here(b)) return player?.onScreenDisplay.setActionBar("1015 hPa, steady");
    const at = pressure(b.location, 0), turn = pressure(b.location, 1200) - at;
    player?.onScreenDisplay.setActionBar(`${Math.round(at)} hPa, ${turn < -3 ? "falling fast: a storm is close" : turn < -0.4 ? "falling: bad weather ahead" : turn > 0.4 ? "rising: it is clearing up" : "steady"}`);
  },
};

export function register(registry) {
  registry.registerCustomComponent("ls:weather_vane", vane(false));
  registry.registerCustomComponent("ls:windsock", vane(true));
  registry.registerCustomComponent("ls:barometer", barometer);
  registry.registerCustomComponent("ls:storm_siren", siren);
}
