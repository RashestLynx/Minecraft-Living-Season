import { EquipmentSlot, GameMode, system } from "@minecraft/server";
import { now } from "./clock.js";
import * as W from "./world.js";
import { players } from "./engine.js";
import { underRoof } from "./warmth.js";

/** What a sandstorm does to whoever is out in it: it scours bare skin and slows you down. Clothes keep most of it off, a roof all of it. */
const SKIN = [[EquipmentSlot.Head, 0.25], [EquipmentSlot.Chest, 0.35], [EquipmentSlot.Legs, 0.25], [EquipmentSlot.Feet, 0.15]];
/** How much sand still gets in through clothes. */
const LEAKS = 0.25;
/** Seconds from one half heart to the next, with nothing on in the thick of it. It never takes the last three hearts. */
const HURTS = 6, SPARES = 6, EVERY = 10;
/** How far it is to the next half heart, 0 to 1. Only there while a sandstorm blows. */
const wore = new Map();

/** How much of the sand gets through to the skin, 0 to 1. */
export function bare(p) {
  const worn = p.getComponent("minecraft:equippable");
  return SKIN.reduce((sum, [slot, much]) => sum + (worn?.getEquipment(slot) ? much * LEAKS : much), 0);
}

/** How thick the sand flies around somebody. Any roof keeps it off, glass too. */
export function around(p) {
  if (!now.clock.dust || p.isInWater || underRoof(p)) return 0;
  const { x, y, z } = p.getHeadLocation();
  return W.climate(Math.floor(x), Math.floor(y), Math.floor(z)) & W.SANDY ? now.clock.dust : 0;
}

export function tick() {
  if (system.currentTick % EVERY) return;
  if (!now.clock.sandstorm) return wore.clear();
  for (const p of players()) {
    const mode = p.getGameMode();
    if (mode === GameMode.Creative || mode === GameMode.Spectator) continue;
    const dust = around(p);
    if (dust < 0.35) continue;
    const skin = bare(p);
    if (!wore.has(p.id) && skin > LEAKS) p.onScreenDisplay.setActionBar("Sand stings! Clothes keep most of it out, a roof all of it");
    if (skin > 0.4) p.addEffect("slowness", 30, { amplifier: 0, showParticles: false });
    let far = (wore.get(p.id) ?? 0) + (dust * skin * EVERY) / (HURTS * 20);
    if (far >= 1) {
      far = 0;
      if ((p.getComponent("minecraft:health")?.currentValue ?? 0) > SPARES) p.applyDamage(1);
    }
    wore.set(p.id, far);
  }
}
