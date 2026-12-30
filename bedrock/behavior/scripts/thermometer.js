import * as W from "./world.js";
import * as Links from "./links.js";
import { fahrenheit, warmthAt } from "./almanac.js";

/** Hangs on a wall. The red in it climbs and sinks with the seasons, the hour and the fires nearby; whoever touches it reads the degrees. */
const BEHIND = { north: [0, 1], south: [0, -1], west: [1, 0], east: [-1, 0] };

/** In °C, the same as the almanac would say there. */
export function measure(block) {
  const { x, y, z } = block.location, d = block.dimension.id;
  if (d !== "minecraft:overworld") return d.endsWith("nether") ? 60 : -20;
  const roof = W.roofOver({ x, y, z });
  return warmthAt(x, y, z, roof, Links.warms({ x: x + 0.5, y, z: z + 0.5 }, () => roof) || W.hearth(x - 3, y - 1, z - 3, x + 3, y + 2, z + 3));
}

/** How high the red stands: 0 is 20 below zero and every step is five degrees. */
export const height = (t) => Math.min(12, Math.max(0, Math.round((t + 20) / 5)));

export function register(registry) {
  registry.registerCustomComponent("ls:thermometer", {
    onTick({ block }) {
      // Without a wall behind it, it falls down.
      const [dx, dz] = BEHIND[block.permutation.getState("minecraft:block_face")] ?? [0, 0], wall = block.offset({ x: dx, y: 0, z: dz });
      if (wall && (dx || dz) && (wall.isAir || wall.isLiquid)) return void block.dimension.runCommand(`setblock ${block.x} ${block.y} ${block.z} air destroy`);
      const now = height(measure(block));
      if (block.permutation.getState("ls:heat") !== now) block.setPermutation(block.permutation.withState("ls:heat", now));
    },
    onPlayerInteract({ block, player }) {
      const t = measure(block);
      player?.onScreenDisplay.setActionBar(`It is ${fahrenheit(t)}°F (${Math.round(t)}°C) here`);
    },
  });
}
