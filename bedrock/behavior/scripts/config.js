import { world } from "@minecraft/server";

/** Settings, saved with the world. Change them in the game with /seasons. */
export const DEFAULTS = {
  /** Minecraft days in a year. A Minecraft day is 20 real minutes, so 365 is about 5 real days. */
  daysPerYear: 365,
  /** Keep the calendar moving on the real clock while nobody is playing. */
  timePassesWhileAway: true,
  leavesFall: true,
  roofsCollapse: true,
  avalanches: true,
  blizzards: true,
  floods: true,
  /** Ice that gathers in high valleys, advances in winter and retreats in summer. */
  glaciers: true,
  /** Sand that the wind heaps up in deserts and moves along. */
  dunes: true,
  wildfires: true,
  /** Half of all thunderstorms: strong wind and lightning all around. */
  severeStorms: true,
  /** Four in ten severe storms bring one, far away. */
  tornadoes: true,
  /** Fog that gathers before dawn in low land and over water, mostly in spring and fall. */
  foggyMornings: true,
  /** Air rises over lava and fire and lifts an elytra. */
  hotAir: true,
  /** A campfire fills a room with smoke that has no way out. */
  smoke: true,
  /** Everybody who walks through snow leaves a trail. */
  footprints: true,
  /** Fields freeze in winter: nothing grows, and snow kills crops. */
  noWinterFarming: true,
  /** How hard winter is on people: 0 off, 1 easy, 2 normal, 3 hard. */
  winterSurvival: 2,
  /** Every animal has its own months for young. */
  breedingSeasons: true,
  /** Every crop has its own months, and grows four times slower in the others. */
  cropSeasons: true,
  /** The sun wears people out in August and in heat waves. */
  summerHeat: true,
  /** Spring flowers, rainbows, fireflies, more fish, a richer harvest, mushrooms, northern lights. */
  seasonGifts: true,
  /** The wind fills deserts and badlands with sand now and then. */
  sandstorms: true,
  /** Three in ten thunderstorms from April to August. */
  hail: true,
  /** Small whirlwinds over bare ground on hot, clear days. They harm nothing. */
  dustDevils: true,
  /** Dry bushes that the wind rolls through dry land, most of them in fall. */
  tumbleweeds: true,
  /** Strong gusts push whoever walks, flies or sails, and carry arrows and dropped things off. */
  windPushes: true,
  /** One storm in four around the first and the last frost: the rain freezes where it lands. */
  iceStorms: true,
  /** They grow on roof edges in winter and may fall on whoever walks below. */
  icicles: true,
  /** Heavy rain leaves puddles and turns paths and bare dirt to mud. */
  mud: true,
  /** Lightning far away first, its thunder later. Hilltops and open water are dangerous. */
  thunder: true,
  /** Jungles and savannas have a downpour most afternoons from May to October. */
  rainySeason: true,
  /** About every second year, in late summer. */
  hurricanes: true,
  /** Heat shimmer, a ring around the sun before snow, shooting stars. */
  skySigns: true,
  /** Every season begins up to 18 days early or late. */
  yearsDiffer: true,
  /** Average number of dry-lightning strikes near each player during a summer drought. */
  droughtLightningPerSummer: 1.5,
  /** Fraction of melted layers that runs off as water instead of soaking into the ground. */
  meltwaterRunoff: 0.3,
  /**
   * How many chunks around each player have seasons, and how many milliseconds a tick they may use. Land further out than
   * the world's own simulation distance is asleep, so nothing can happen there however high this is.
   */
  radius: 4,
  /** How many chunks away the land still gets the look of the season: snow, bare trees, faded grass. 0 turns it off. */
  view: 40,
  msPerTick: 8,
};
/** Where a brand new world starts: early May. By then the highest hills are green too, and winter is far off. */
export const START_YEAR = 0.7;

/** What counts right now. */
export const config = { ...DEFAULTS };
const RULES = ["noWinterFarming", "breedingSeasons", "roofsCollapse", "avalanches", "blizzards", "floods", "glaciers", "dunes", "wildfires", "severeStorms", "tornadoes", "hotAir", "smoke", "cropSeasons", "summerHeat", "sandstorms", "hail", "iceStorms", "icicles", "mud", "thunder", "hurricanes"];
/** How a "Normal" world of the first version with a Stone Age was: nothing that hurts people, breaks things or changes a rule of the game. */
const CALM = { winterSurvival: 0 };
for (const k of RULES) CALM[k] = false;
/** These were chosen in the Stone Age too. Everything else was on. */
const SHARED = ["daysPerYear", "timePassesWhileAway", "droughtLightningPerSummer", "meltwaterRunoff", "radius", "view", "msPerTick"];

const save = () => world.setDynamicProperty("config", JSON.stringify(config));

export function change(changes) {
  for (const k in changes) if (k in DEFAULTS) config[k] = changes[k];
  save();
}

/** What was saved, by any version. Those from 1.19.0 to 2.0.0 had a Stone Age, where everything was on whatever was chosen. */
export function understand(saved) {
  const { mode, normal, stoneAge } = saved, all = { ...DEFAULTS };
  for (const k of mode === "stone" || (!mode && stoneAge && !normal) ? SHARED : Object.keys(DEFAULTS)) if (saved[k] !== undefined) all[k] = saved[k];
  return !mode && normal ? Object.assign(all, CALM) : all;
}

export const FARTHEST = 12;
export const reach = (chunks) => Math.min(FARTHEST, Math.max(1, Math.round(chunks) || DEFAULTS.radius));

export const FARTHEST_VIEW = 64;
export const sight = (chunks) => Math.min(FARTHEST_VIEW, Math.max(0, Number.isFinite(chunks) ? Math.round(chunks) : DEFAULTS.view));

export const toughness = (n) => Math.min(3, Math.max(0, Number.isFinite(n) ? Math.round(n) : DEFAULTS.winterSurvival));

export function loadConfig() {
  try {
    const saved = world.getDynamicProperty("config");
    Object.assign(config, understand(JSON.parse(saved ?? "{}")));
    if (saved !== undefined && /"(mode|normal|stoneAge)"/.test(saved)) save();
  } catch (e) {
    console.warn("Living Seasons: could not read the settings, using defaults");
  }
  config.radius = reach(config.radius);
  config.view = sight(config.view);
  config.winterSurvival = toughness(config.winterSurvival);
}
