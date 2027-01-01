import { clamp, noise } from "./clock.js";
import { wave, mph as usual } from "./weather.js";

/** The rarer weather: hurricanes, ice storms, the rainy season of jungles and savannas, and the pressure of the air. */
/** Ticks a hurricane lasts, and ticks before it in which the sky already gives it away. */
export const HURRICANE = 30000, BREWS = 8000;
/** Below this much force you are in the eye. */
export const EYE = 0.12;
const DAY = 24000;

const smooth = (f) => ((f = clamp(f, 0, 1)), f * f * (3 - 2 * f));

/** The time of year at which the hurricane of this year comes, or -1: every other year has none. Late August to the middle of October. */
export const hurricaneAt = (yearNumber, seed) => (noise(yearNumber, 61, seed) < 0.5 ? -1 : 1.85 + 0.6 * noise(yearNumber, 67, seed));

/** Every one is different. How strong it is at its worst, 0.5 to 1, and how fast it goes by. */
export const mightAt = (yearNumber, seed) => 0.5 + 0.5 * noise(yearNumber, 97, seed);
export const paceAt = (yearNumber, seed) => 0.7 + 0.7 * noise(yearNumber, 101, seed);

/** How much of a hurricane has passed, 0 to 1. */
const at = (left) => 1 - left / HURRICANE;

/** How hard a hurricane blows with this many ticks left of it, 0 when there is none. More than HURRICANE: it is still to come. In the eye it is all but still. */
export function force(left, might = 1) {
  if (!(left > 0) || left > HURRICANE) return 0;
  const a = at(left), wall = smooth(Math.min(a, 1 - a) / 0.42), out = smooth((Math.abs(a - 0.5) - 0.045) / 0.03);
  return 0.05 + (0.16 + 0.84 * wall * might - 0.05) * out;
}

/** How hard it rains in it: in bands that come and go, and not at all in the eye. */
export function rain(left, might = 1) {
  const f = force(left, might);
  return f < EYE ? 0 : clamp((0.2 + 0.9 * f) * (0.75 + 0.25 * wave(left / 420)), 0.25, 1);
}

/** Behind the eye the wind comes from the other side. In degrees. */
export const turn = (left) => (!(left > 0) || left > HURRICANE ? 0 : 180 * smooth((at(left) - 0.46) / 0.08));

/** How high the sea stands above its shore, in eighths of a block. */
export const surge = (left, might = 1) => (!(left > 0) || left > HURRICANE ? 0 : Math.round(14 * might * smooth((Math.min(at(left), 1 - at(left)) - 0.12) / 0.3)));

/** How far the clouds of one that is still to come have gathered. */
export const brewing = (left) => (left <= HURRICANE ? 0 : smooth(1 - (left - HURRICANE) / BREWS));

/** Around the first and the last frost, warm rain can fall on frozen ground. */
export const icy = ({ year }) => (year > 2.8 && year < 3.12) || year > 3.7 || year < 0.1;

/** One in four storms of that time of year, but no blizzard. */
export const iceStorm = (clock, spell) => spell.wet && !spell.thunder && !spell.blizzard && icy(clock) && Math.random() < 0.25;

/** From May to October it pours nearly every afternoon in jungles and savannas. */
export const rainySeason = (clock) => clock.month() >= 2 && clock.month() <= 7;

/** How hard it pours there at this time, 0 when it is dry. In the dry season one day in twelve is wet. */
export function downpour(clock, time, seed) {
  const day = Math.floor(time / DAY);
  if (noise(day, 41, seed) >= (rainySeason(clock) ? 0.9 : 0.085)) return 0;
  const start = 5500 + 3500 * noise(day, 43, seed + 1), length = 2500 + 3000 * noise(day, 47, seed + 2);
  return shower((time - day * DAY - start) / length, 0.7 + 0.3 * noise(day, 53, seed + 3));
}

/** One downpour: it breaks loose fast and drips away slowly. */
export const shower = (at, peak) => (at <= 0 || at >= 1 ? 0 : 0.25 + (peak - 0.25) * smooth(Math.min(at / 0.15, (1 - at) / 0.35)));

/** How yellow the grass is there, 0 to 1: it dries out from November on, and is green again within weeks of the first rain in May. */
export const parch = ({ year }) => (year > 1.5 ? smooth((year - 2.75) / 0.7) : 1 - smooth((year - 0.68) / 0.15));

/** Millibars. drop: how much the weather takes off. */
export const pressure = (time, drop) => 1015 + 7 * (wave(time / 30000 + 300) - 0.5) - drop;

/** Pressure a hurricane takes away: it falls well before, and is lowest in the eye. */
export const hollow = (left, might = 1) => (!(left > 0) ? 0 : left > HURRICANE ? 22 * smooth(1 - (left - HURRICANE) / BREWS) : 22 * smooth(Math.min(1, left / 6000)) + 48 * might * smooth(1 - 2 * Math.abs(at(left) - 0.5)));

/** Nights full of shooting stars: the middle of August and the middle of December. */
export const meteors = ({ year }) => (year > 1.75 && year < 1.87) || (year > 3.12 && year < 3.2);

/** Miles an hour. A hurricane blows harder than any other wind. */
export const mph = (clock, wind) => Math.round(usual(wind) * (1 + 0.9 * clock.hurricane));
