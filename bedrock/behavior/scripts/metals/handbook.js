import { ActionFormData } from "@minecraft/server-ui";
import { HOW, SIDE, ORE_PAGES, MIX_PAGES, PART_PAGES } from "./table.js";

const mix = ([name, picture, needs, n]) => [name, picture, `Put into an Arc Furnace, with fuel:\n\n- ${needs.split(", ").join("\n- ")}\n\nMakes ${n}.\n`];
const part = ([name, picture, shape, n]) => [name, picture, `At the Gunsmith Table:\n\n${shape}\n\nMakes ${n}.\n`];
const CHAPTERS = [["Ores", "raw_tungsten", ORE_PAGES], ["Mixed metals", "steel_ingot", MIX_PAGES.map(mix)], ["Gun parts", "receiver", PART_PAGES.map(part)]];
const show = (f, player, then) => void f.show(player).then((r) => r.selection !== undefined && then(r.selection)).catch(() => {});

export function read(player) {
  const f = new ActionFormData().title("Metal Handbook").body(`${HOW}\n\n${SIDE}`);
  for (const [name, picture] of CHAPTERS) f.button(name, `textures/items/metals/${picture}`);
  show(f, player, (i) => chapter(player, CHAPTERS[i]));
}

function chapter(player, all) {
  const f = new ActionFormData().title(all[0]).button("Back");
  for (const [name, picture] of all[2]) f.button(name, picture);
  show(f, player, (i) => (i ? page(player, all, all[2][i - 1]) : read(player)));
}

function page(player, all, [name, picture, text]) {
  show(new ActionFormData().title(name).body(text).button("Back to the list", picture), player, () => chapter(player, all));
}
