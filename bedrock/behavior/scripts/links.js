import { world, system } from "@minecraft/server";
import { config } from "./config.js";
import * as W from "./world.js";

/**
 * What the seasons and our other mods tell each other. Packs on Bedrock cannot see each other, but they can send
 * messages. Living Furniture has the heaters: it tells where one burns, and wants to know how hard winter is.
 */

/** How far a heater warms indoors, sideways and up or down, alone and as a pair. Out in the wind no farther than a campfire. */
const INDOORS = [8, 14], UP = [4, 6], OUTDOORS = [3, 5];
/** Those that burn in the overworld right now: where, whether indoors, and when they last said so. */
const hot = new Map();
let told, old;

/** Coal in heaters from when they were a part of this one. It is handed over in pieces, and forgotten once it has arrived. */
const PIECE = 40, HEATERS = "heaters";

system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
  if (id === "ls:heat") {
    const [x, y, z, two] = JSON.parse(message);
    hot.set(`${x},${y},${z}`, { x, y, z, two: two ? 1 : 0, roof: W.roofOver({ x, y, z }), at: system.currentTick });
  } else if (id === "ls:land_changed") {
    const [x, z, r] = JSON.parse(message), s = Math.min(200, r);
    W.forgetNear(x, z, s);
  } else if (id === "ls:heaters_taken" && old?.length) {
    old = old.slice(PIECE);
    W.remind(HEATERS, old);
    handOver();
  }
}, { namespaces: ["ls"] });

function handOver() {
  if (old?.length) system.sendScriptEvent("ls:heaters", JSON.stringify(old.slice(0, PIECE)));
}

export function tick() {
  const t = system.currentTick;
  if (t % 20 === 0 && (told !== config.winterSurvival || t % 1200 === 0)) system.sendScriptEvent("ls:winter", String((told = config.winterSurvival)));
  if (old || t % 100) return;
  old = W.reminder(HEATERS) ?? [];
  handOver();
}

/** Is a heater warming this spot? Farther away than a campfire reaches it takes a roof over both. */
export function warms({ x, y, z }, indoors) {
  for (const [key, h] of hot) {
    if (system.currentTick - h.at > 60) {
      hot.delete(key);
      continue;
    }
    const far = Math.hypot(h.x + 0.5 - x, h.z + 0.5 - z), high = Math.abs(h.y - y);
    if ((far <= OUTDOORS[h.two] + 0.5 && high <= 2.5) || (h.roof && far <= INDOORS[h.two] + 0.5 && high <= UP[h.two] + 0.5 && indoors())) return true;
  }
  return false;
}
