import { world, system } from "@minecraft/server";
import * as W from "./world.js";
import * as Engine from "./engine.js";
import * as Avalanche from "./avalanche.js";
import * as Fire from "./fire.js";
import * as Ice from "./ice.js";
import * as Leaves from "./leaves.js";
import { tickWarmth, sweepLights } from "./warmth.js";
import { tickAmbience, daylight } from "./ambience.js";
import { registerCommands } from "./menu.js";
import { later } from "./later.js";
import * as Frost from "./frost.js";
import * as Links from "./links.js";
import { tickWinter, tooCold, lookAgain, fed } from "./winter.js";
import * as Crops from "./crops.js";
import * as Heat from "./heat.js";
import * as Thermometer from "./thermometer.js";
import * as Grit from "./grit.js";
import * as Hail from "./hail.js";
import * as Rods from "./rods.js";
import * as Gifts from "./gifts.js";
import * as Goals from "./goals.js";
import * as Almanac from "./almanac.js";
import * as SkyLights from "./skylights.js";
import * as Survive from "./survive.js";
import * as HotAir from "./hotair.js";
import * as Smoke from "./smoke.js";
import * as Leftovers from "./leftovers.js";
import * as DryWinds from "./drywinds.js";
import * as DeepWinter from "./deepwinter.js";
import * as Gusts from "./gusts.js";
import * as Damp from "./damp.js";
import * as Instruments from "./instruments.js";
import * as Thunder from "./thunder.js";

const overworld = (d) => d.id === "minecraft:overworld";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry, customCommandRegistry }) => {
  DeepWinter.register(itemComponentRegistry);
  Fire.registerFire(blockComponentRegistry);
  Thermometer.register(blockComponentRegistry);
  Damp.register(blockComponentRegistry);
  Instruments.register(blockComponentRegistry);
  registerCommands(customCommandRegistry);
});

function every(run) {
  let told = 0;
  system.runInterval(() => {
    try {
      run();
    } catch (e) {
      if (told++ < 20) console.warn(`Living Seasons: ${e} ${e.stack}`);
    }
  }, 1);
}

world.afterEvents.worldLoad.subscribe(() => {
  Engine.start();
  sweepLights();
  every(tickWarmth);
  every(tickAmbience);
  every(walkOnIce);
  every(Links.tick);
  every(tickWinter);
  every(HotAir.tick);
  every(Heat.tick);
  every(Grit.tick);
  every(Hail.tick);
  every(DryWinds.tick);
  every(Gusts.tick);
  every(Gifts.tick);
  every(Goals.tick);
  every(Almanac.tick);
  every(SkyLights.tick);
  Damp.start();
  every(Damp.tick);
  every(Damp.slip);
  every(Damp.tickIcicles);
  every(Thunder.tick);
  every(() => Smoke.tick(daylight));
  Leftovers.start();
  every(Leftovers.tick);
});
system.beforeEvents.shutdown.subscribe(() => {
  Survive.saveFires();
  Engine.stop();
});

world.afterEvents.weatherChange.subscribe(({ dimension, newWeather }) => {
  if (/overworld/.test(dimension)) Engine.weatherChanged(newWeather);
});

/** "I threw one snowball." */
world.afterEvents.projectileHitBlock.subscribe(({ projectile, dimension, location }) => {
  if (overworld(dimension) && (!projectile?.isValid || projectile.typeId === "minecraft:snowball")) Avalanche.trigger(Math.floor(location.x), Math.floor(location.z));
});
world.afterEvents.explosion.subscribe((e) => {
  const blown = e.getImpactedBlocks();
  if (!overworld(e.dimension) || !blown.length) return;
  for (const b of blown) W.forget(b.x, b.z);
  const { x, z } = blown[blown.length >> 1];
  later(2, () => {
    for (let i = 0; i < 4; i++) if (Avalanche.trigger(x + (i - 2) * 4, z + (((i * 3) % 4) - 2) * 4)) return;
  });
});
world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => {
  if (entity.isValid) Survive.spawned(entity, cause);
  if (entity.isValid && overworld(entity.dimension)) {
    Gifts.cast(entity);
    Gifts.landed(entity);
  }
  if (!entity.isValid || entity.typeId !== "minecraft:lightning_bolt" || !overworld(entity.dimension)) return;
  const at = { ...entity.location };
  // What a lightning rod catches starts no fire.
  later(3, () => Rods.caught(at) || Fire.ignite(Math.floor(at.x), Math.floor(at.z), 2));
});

world.afterEvents.playerInteractWithBlock.subscribe(({ block, beforeItemStack }) => {
  if (/bone_meal$|fertilizer$/.test(beforeItemStack?.typeId ?? "") && overworld(block.dimension)) fed(block);
  if (/chest$|barrel$|shulker_box$|:(hopper|dispenser|dropper)$/.test(block.typeId)) Leftovers.opened(block);
  // A hoe or a shovel just changed the ground here. Going by what it was would undo that.
  if (overworld(block.dimension)) W.forget(block.x, block.z);
});
world.beforeEvents.playerInteractWithEntity.subscribe((e) => {
  if (Survive.refuses(e.player, e.target, e.itemStack)) e.cancel = true;
});
world.afterEvents.entityContainerOpened?.subscribe((e) => Leftovers.opened(e.entity));
world.afterEvents.entityLoad.subscribe(({ entity }) => {
  if (entity.isValid) Leftovers.loaded(entity);
  if (entity.isValid) DryWinds.loaded(entity);
});
world.afterEvents.entityHitEntity.subscribe(({ damagingEntity, hitEntity }) => DryWinds.hit(hitEntity, damagingEntity));
world.afterEvents.projectileHitEntity.subscribe((e) => DryWinds.hit(e.getEntityHit()?.entity, e.source));

/** Nothing takes root in frozen ground. */
world.beforeEvents.playerInteractWithBlock.subscribe((e) => {
  const { player, block, itemStack } = e;
  if (DeepWinter.used(e) || Survive.tendFire(e)) return void (e.cancel = true);
  if (!itemStack) return;
  if (!tooCold(block, itemStack.typeId)) {
    const word = e.isFirstEvent === false ? undefined : Crops.advice(block, itemStack.typeId);
    if (word) later(0, () => player.isValid && player.onScreenDisplay.setActionBar(word));
    return;
  }
  e.cancel = true;
  later(0, () => player.isValid && player.onScreenDisplay.setActionBar("The ground is frozen. Nothing grows until spring."));
});

/** Straw, faded grass and frozen ground are still what they were: a tool or a plant turns the block back so it can do its work. */
world.beforeEvents.playerInteractWithBlock.subscribe(({ block, itemStack }) => {
  const id = itemStack?.typeId;
  if (!id || (block.typeId !== W.DRY && block.typeId !== W.FROZEN) || !(W.isPlant(id) || /_hoe$|_shovel$|sapling|propagule|azalea$|bone_meal/.test(id))) return;
  const { x, y, z } = block;
  later(0, () => {
    Frost.unfreeze(x, y, z);
    if (W.typeAt(x, y, z) === W.DRY) W.put(x, y, z, W.perm(W.GRASS));
  });
});

/** Anything built or dug changes what the seasons see there. */
world.afterEvents.playerPlaceBlock.subscribe(({ block }) => {
  // A roof closed just now counts at once, for smoke and shelter.
  if (overworld(block.dimension)) W.forget(block.x, block.z);
  if (block.typeId === Survive.CAMPFIRE && overworld(block.dimension)) {
    Survive.forgetFire(block);
    lookAgain(block.x, block.z);
  }
  W.forgetNear(block.x, block.z, 2);
});
world.afterEvents.playerBreakBlock.subscribe(({ block, player, brokenBlockPermutation }) => {
  if (!overworld(block.dimension)) return;
  Damp.unsettle(block.location);
  Gifts.harvest(player, block, brokenBlockPermutation);
  if (brokenBlockPermutation.type.id === Survive.CAMPFIRE) Survive.forgetFire(block);
  W.forgetNear(block.x, block.z, 2);
  if (brokenBlockPermutation.type.id === W.THIN) W.put(block.x, block.y, block.z, W.perm("minecraft:water", { liquid_depth: 0 }));
});

/** Frozen farmland and crops are dug up as what they really are, so they drop what they should. */
world.beforeEvents.playerBreakBlock.subscribe((e) => {
  const { player, block } = e;
  if (block.typeId !== W.FIELD && block.typeId !== W.FROZEN_CROP) return;
  e.cancel = true;
  const { x, y, z } = block, creative = player.getGameMode() === "Creative";
  later(0, () => {
    const b = W.block(x, y, z);
    if (!b || !Frost.thawAt(b)) return;
    if (creative) W.clear(x, y, z);
    else W.smash(x, y, z);
    W.forgetNear(x, z, 2);
  });
});

world.afterEvents.itemUse.subscribe(({ source, itemStack }) => Almanac.used(source, itemStack.typeId));
world.afterEvents.itemCompleteUse.subscribe(({ source, itemStack }) => Heat.swallowed(source, itemStack.typeId));
world.afterEvents.entityDie.subscribe(({ deadEntity }) => deadEntity.typeId === "minecraft:player" && Goals.died(deadEntity), { entityTypes: ["minecraft:player"] });
world.afterEvents.playerLeave.subscribe(({ playerId }) => Goals.left(playerId));

world.beforeEvents.entityHurt.subscribe((e) => {
  if (e.damageSource.cause === "fall" && overworld(e.hurtEntity.dimension) && Leaves.cushions(e.hurtEntity)) e.cancel = true;
});

/** Thin ice holds you if you walk. It cracks, then gives way, if you sprint or drop onto it. */
const fell = new Map();
function walkOnIce() {
  for (const p of Engine.players()) {
    const v = p.getVelocity().y, was = fell.get(p.id) ?? 0;
    fell.set(p.id, v);
    if (!p.isOnGround) continue;
    const landed = was < -0.5;
    if (!landed && !(p.isSprinting && system.currentTick % 5 === 0)) continue;
    const { x, y, z } = p.location;
    Ice.crack(Math.floor(x), Math.floor(y - 0.1), Math.floor(z));
  }
}
