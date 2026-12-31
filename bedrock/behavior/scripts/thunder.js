import { GameMode, MolangVariableMap, system, world } from "@minecraft/server";
import { clamp, now } from "./clock.js";
import { config } from "./config.js";
import * as W from "./world.js";
import { col, NONE } from "./world.js";
import { players, strike } from "./engine.js";
import { rainAt } from "./damp.js";
import { meteors } from "./tempest.js";
import { later } from "./later.js";

/** Lightning beyond the land you can see, danger on hilltops and open water, and what else there is to see in the sky. */
/** Blocks that sound goes in a tick, and the furthest and the closest bolts. */
const SOUND = 343 / 20, FAR = 3200, CLOSE = 500, SKY = 90, RING = 40;
const near = (p) => Math.min(1, ((p.clientSystemInfo?.maxRenderDistance ?? 12) * 16 * 0.6) / SKY);

function send(p, id, at, values) {
  const m = new MolangVariableMap();
  for (const k in values) m.setFloat("variable." + k, values[k]);
  try {
    p.spawnParticle(id, at, m);
  } catch (e) {
    /* between two worlds */
  }
}

/** Ticks until the thunder of a bolt this far away is heard. */
export const delay = (blocks) => Math.round(blocks / SOUND);

/** One bolt, this many blocks away. */
export function flash(p, blocks, a = Math.random() * Math.PI * 2) {
  const eye = p.getHeadLocation(), k = clamp((blocks - CLOSE) / (FAR - CLOSE), 0, 1), far = SKY * near(p), r = far * 0.3 * (1 - 0.65 * k);
  send(p, "ls:far_bolt", eye, { ox: Math.cos(a) * far, oy: r * 0.9, oz: Math.sin(a) * far, r });
  later(delay(blocks), () => p.isValid && p.playSound("ambient.weather.thunder", { volume: 1.1 - 0.85 * k, pitch: 0.85 - 0.3 * k + 0.1 * Math.random() }));
}

const WARNING = 70, ONCE = 2400, AROUND = 24, HIGHER = 5;
const charged = new Map();

/** Is this the highest spot for a long way around, or open water? A roof, or crouching down, is safe. */
export function exposed(p) {
  const mode = p.getGameMode(), { x, y, z } = p.location, bx = Math.floor(x), by = Math.floor(y), bz = Math.floor(z), h = p.getHeadLocation();
  if (mode === GameMode.Creative || mode === GameMode.Spectator || p.isSneaking || rainAt(bx, by, bz) < 0.3 || W.roofOver({ x: bx, y: Math.floor(h.y), z: bz })) return false;
  let lower = 0, wet = 0, seen = 0;
  for (let i = 0; i < 16; i++) {
    const a = (i * Math.PI) / 8, r = i % 2 ? AROUND / 2 : AROUND, c = col(bx + Math.round(Math.cos(a) * r), bz + Math.round(Math.sin(a) * r));
    if (c.g === NONE) continue;
    seen++;
    if (c.g <= by - HIGHER) lower++;
    if (c.water && c.g <= by + 1) wet++;
  }
  const on = p.getComponent("minecraft:riding")?.entityRidingOn, afloat = p.isInWater || /boat|raft/.test(on?.typeId ?? "");
  return seen >= 12 && (lower >= seen - 1 || (afloat && wet >= seen - 2));
}

export function charge(p) {
  charged.set(p.id, WARNING);
  p.onScreenDisplay.setActionBar("Your hair stands on end! Crouch down, or get under a roof!");
  p.playSound("item.trident.riptide_1", { volume: 0.25, pitch: 2 });
}

function danger(here, storm) {
  if (!storm) return charged.clear();
  for (const p of here) {
    const left = charged.get(p.id);
    if (left === undefined) {
      if (system.currentTick % 20 === 0 && W.rnd(ONCE / 20) === 0 && exposed(p)) charge(p);
      continue;
    }
    if (left % 6 === 0) {
      const up = new MolangVariableMap();
      up.setVector3("variable.direction", { x: 0, y: 1, z: 0 });
      W.puff("minecraft:electric_spark_particle", p.location.x, p.getHeadLocation().y + 0.3, p.location.z, up);
    }
    if (left > 0) {
      charged.set(p.id, left - 1);
      continue;
    }
    charged.delete(p.id);
    // Whoever got down in time only gets a fright.
    const hit = exposed(p), a = Math.random() * Math.PI * 2, r = hit ? 0 : 9 + W.rnd(5);
    strike(Math.floor(p.location.x + Math.cos(a) * r), Math.floor(p.location.z + Math.sin(a) * r), !hit);
  }
}

/** Towards the sun: it rises in the east and stands highest at noon. */
export function sunAt(time) {
  const f = (((time / 24000 - 0.25) % 1) + 1) % 1, a = (f + (0.5 - Math.cos(f * Math.PI) / 2 - f) / 3) * 2 * Math.PI;
  return [-Math.sin(a), Math.cos(a)];
}

export function tick() {
  const clock = now.clock, tick = system.currentTick, time = world.getTimeOfDay(), here = players();
  if (config.thunder) {
    danger(here, now.storm && clock.flashes >= 1 && clock.hurricane < 0.9);
    for (const p of here) {
      const { x, y, z } = p.location, tropic = W.climate(Math.floor(x), Math.floor(y), Math.floor(z)) & W.TROPIC;
      const close = tropic ? Math.max(0, clock.downpour - 0.55) * 1.6 : clock.flashes;
      if (close > 0 && Math.random() < 1 / (420 - 270 * close)) flash(p, FAR + (CLOSE - FAR) * close * (0.6 + 0.4 * Math.random()));
    }
  }
  if (!config.skySigns) return;
  const dry = clock.rain < 0.1, night = time > 13800 && time < 22200, day = time > 400 && time < 11600;
  const ring = dry && day && tick % RING === 0 && clock.freezing(66) && clock.cover > 0.08 && clock.cover < 0.8, stars = dry && night && clock.cover < 0.3 && now.fog < 0.3, hot = dry && time > 2500 && time < 10000 && clock.dust < 0.1;
  if (!ring && !stars && !(hot && tick % 2 === 0)) return;
  for (const p of here) {
    const eye = p.getHeadLocation(), climate = W.climate(Math.floor(eye.x), Math.floor(eye.y), Math.floor(eye.z)), far = SKY * near(p);
    if (ring && climate & 3) halo(p, eye, time, far);
    if (stars && W.rnd(meteors(clock) ? 50 : 700) === 0) star(p, eye, Math.random() * Math.PI * 2, far);
    if (hot && ((climate & W.SANDY && clock.month() >= 2 && clock.month() <= 7) || clock.heatWave)) for (let i = 0; i < 4; i++) {
      const a = Math.random() * Math.PI * 2, r = 9 + Math.random() * 26, x = eye.x + Math.cos(a) * r, z = eye.z + Math.sin(a) * r, c = col(Math.floor(x), Math.floor(z));
      if (c.g !== NONE && !c.water && Math.abs(c.g - eye.y) < 10) send(p, "ls:shimmer", { x, y: c.g + 0.3 + Math.random() * 0.5, z }, {});
    }
  }
}

/** A ring of 22 degrees around the sun. */
export function halo(p, eye, time, far = SKY * near(p)) {
  const [x, y] = sunAt(time);
  send(p, "ls:sun_halo", eye, { ox: x * far, oy: y * far, oz: 0, r: far * 0.46, power: 0.75 * clamp(y * 6, 0, 1) });
}

export function star(p, eye, a, far = SKY * near(p)) {
  const up = ((28 + Math.random() * 35) * Math.PI) / 180, side = Math.random() < 0.5 ? 1 : -1, down = 0.45 + Math.random() * 0.4, fast = far * 0.55;
  send(p, "ls:shooting_star", { x: eye.x + Math.cos(a) * Math.cos(up) * far, y: eye.y + Math.sin(up) * far, z: eye.z + Math.sin(a) * Math.cos(up) * far }, { dx: -Math.sin(a) * side, dy: -down, dz: Math.cos(a) * side, speed: fast, r: far * 0.075 });
}
