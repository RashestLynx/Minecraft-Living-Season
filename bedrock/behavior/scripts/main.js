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
import { ate, tickFood, opened, openedElsewhere, broken, eating } from "./food.js";
import * as Pot from "./pot.js";
import * as Links from "./links.js";
import * as Tin from "./tin.js";
import * as Timber from "./timber.js";
import * as Reindeer from "./reindeer.js";
import * as Workers from "./workers/main.js";
import { tickWinter, tooCold, lookAgain } from "./winter.js";
import * as Survive from "./survive.js";
import * as StoneAge from "./stoneage.js";
import * as Phone from "./phone.js";
import * as HotAir from "./hotair.js";
import * as Smoke from "./smoke.js";

const overworld = (d) => d.id === "minecraft:overworld";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry, itemComponentRegistry, customCommandRegistry }) => {
  Fire.registerFire(blockComponentRegistry);
  Pot.register(blockComponentRegistry);
  Workers.register(itemComponentRegistry);
  StoneAge.register(blockComponentRegistry);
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
  every(tickFood);
  every(Pot.tick);
  every(Links.tick);
  every(Reindeer.tick);
  every(tickWinter);
  every(Phone.tick);
  every(StoneAge.tick);
  every(HotAir.tick);
  every(() => Smoke.tick(daylight));
  Workers.start();
  every(Workers.tick);
});
system.beforeEvents.shutdown.subscribe(() => {
  Survive.saveFires();
  StoneAge.saveRacks();
  Engine.stop();
});

world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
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
  if (!entity.isValid || entity.typeId !== "minecraft:lightning_bolt" || !overworld(entity.dimension)) return;
  const { x, z } = entity.location;
  later(3, () => Fire.ignite(Math.floor(x), Math.floor(z), 2));
});

world.afterEvents.playerInteractWithBlock.subscribe(({ player, block }) => {
  opened(player, block);
  Pot.usedBlock(block);
  // A hoe or a shovel just changed the ground here. Going by what it was would undo that.
  if (overworld(block.dimension)) W.forget(block.x, block.z);
});
world.beforeEvents.playerInteractWithEntity.subscribe((e) => {
  if (Workers.touched(e.player, e.target, e.itemStack) || Survive.refuses(e.player, e.target, e.itemStack)) e.cancel = true;
  else Pot.touched(e.player, e.target);
});
// The window itself opening and closing says it best, where the game tells us.
world.afterEvents.entityContainerOpened?.subscribe((e) => {
  Pot.touched(e.openSource?.entity, e.entity);
  openedElsewhere(e.openSource?.entity, e.entity);
  Workers.opened(e.openSource?.entity, e.entity);
});
world.afterEvents.entityContainerClosed?.subscribe((e) => {
  Pot.left(e.closeSource?.entity, e.entity);
  Workers.closed(e.closeSource?.entity, e.entity);
});
world.afterEvents.entityLoad.subscribe(({ entity }) => entity.isValid && Workers.loaded(entity));
world.afterEvents.entityDie.subscribe(({ deadEntity }) => deadEntity && Workers.died(deadEntity));
world.afterEvents.entityDie.subscribe(({ deadEntity, damageSource }) => StoneAge.died(deadEntity, damageSource));
world.afterEvents.entityHitBlock.subscribe(({ damagingEntity, hitBlock }) => StoneAge.struck(damagingEntity, hitBlock));
world.afterEvents.entityHitEntity.subscribe(({ damagingEntity, hitEntity }) => {
  Pot.struck(damagingEntity, hitEntity);
});
world.afterEvents.itemStartUse.subscribe(({ source, itemStack }) => {
  eating(source, true);
});
world.afterEvents.itemStopUse.subscribe(({ source }) => {
  eating(source, false);
});
world.afterEvents.itemCompleteUse.subscribe(({ source, itemStack }) => ate(source, itemStack));

/** Nothing takes root in frozen ground. */
world.beforeEvents.playerInteractWithBlock.subscribe((e) => {
  const { player, block, itemStack } = e;
  if (StoneAge.used(e) || Survive.tendFire(e)) return void (e.cancel = true);
  if (!itemStack || !tooCold(block, itemStack.typeId)) return;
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
world.afterEvents.playerPlaceBlock.subscribe(({ player, block }) => {
  // A roof closed just now counts at once, for smoke and shelter.
  if (overworld(block.dimension)) W.forget(block.x, block.z);
  Pot.placed(block);
  StoneAge.placed(player, block);
  if (block.typeId === Survive.CAMPFIRE && overworld(block.dimension)) {
    Survive.forgetFire(block);
    lookAgain(block.x, block.z);
  }
  W.forgetNear(block.x, block.z, 2);
});
world.afterEvents.blockExplode.subscribe(({ block, explodedBlockPermutation }) => Tin.blownUp(block, explodedBlockPermutation));
world.afterEvents.playerBreakBlock.subscribe(({ player, block, brokenBlockPermutation, itemStackBeforeBreak }) => {
  Tin.mined(player, block, brokenBlockPermutation, itemStackBeforeBreak);
  StoneAge.mined(player, block, brokenBlockPermutation, itemStackBeforeBreak);
  Timber.cut(player, block, brokenBlockPermutation);
  broken(block);
  Pot.broken(player, block, brokenBlockPermutation);
  if (!overworld(block.dimension)) return;
  if (brokenBlockPermutation.type.id === Survive.CAMPFIRE) Survive.forgetFire(block);
  W.forgetNear(block.x, block.z, 2);
  if (brokenBlockPermutation.type.id === W.THIN) W.put(block.x, block.y, block.z, W.perm("minecraft:water", { liquid_depth: 0 }));
});

/** Frozen farmland and crops are dug up as what they really are, so they drop what they should. */
world.beforeEvents.playerBreakBlock.subscribe((e) => {
  const { player, block } = e;
  if (StoneAge.tooHard(player, block, e.itemStack)) return void (e.cancel = true);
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

world.afterEvents.itemUse.subscribe(({ source, itemStack }) => {
  Phone.used(source, itemStack);
});
