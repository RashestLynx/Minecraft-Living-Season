package dev.livingseasons;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** config/living_seasons.json has what a new world starts with. After that every world keeps its own. On a server the file is where they are looked up. */
public class SeasonConfig {
	/** Minecraft days in a year. A Minecraft day is 20 real minutes, so 365 is about 5 real days. 26280 follows the real-life calendar. */
	public double daysPerYear = 365;
	/** Keep the calendar moving on the real clock while nobody is playing. */
	public boolean timePassesWhileAway = true;
	/** Where a brand new world starts: 0 spring, 1 summer, 2 fall, 3 winter. 0.7 = early May: by then the highest hills are green too, and winter is far off. */
	public double startYear = 0.7;
	/** Fields freeze in winter: nothing grows, and snow kills crops. */
	public boolean noWinterFarming = true;
	/** Getting through the winter: the cold outside, firewood, scarce animals. 0 = off, 1 = easy, 2 = normal, 3 = hard. */
	public int winterSurvival = 2;
	/** Every animal has its own months for young. */
	public boolean breedingSeasons = true;
	public boolean leavesFall = true;
	public boolean roofsCollapse = true;
	public boolean avalanches = true;
	public boolean blizzards = true;
	public boolean floods = true;
	/** Ice that gathers in high valleys, advances in winter and retreats in summer. */
	public boolean glaciers = true;
	/** Sand that the wind heaps up in deserts and moves along. */
	public boolean dunes = true;
	public boolean wildfires = true;
	/** Half of all thunderstorms: strong wind and lightning all around. */
	public boolean severeStorms = true;
	/** Four in ten severe storms bring one, far away. */
	public boolean tornadoes = true;
	/** Fog that gathers before dawn in low land and over water, mostly in spring and fall. */
	public boolean foggyMornings = true;
	/** Air rises over lava and fire and lifts an elytra. */
	public boolean hotAir = true;
	/** A campfire fills a room with smoke that has no way out. */
	public boolean smoke = true;
	/** Everybody who walks through snow leaves a trail. */
	public boolean footprints = true;
	/** Every crop has its own months. Outside them it grows at a quarter of the pace. */
	public boolean cropSeasons = true;
	/** The sun of late summer wears you out. */
	public boolean summerHeat = true;
	/** Something good in every season: flowers, rainbows, fireflies, more fish, richer harvests, mushrooms and northern lights. */
	public boolean seasonGifts = true;
	/** Now and then the wind fills the desert with sand. */
	public boolean sandstorms = true;
	/** Some thunderstorms bring hail. */
	public boolean hail = true;
	/** Small whirlwinds over bare ground on hot, clear days. They harm nothing. */
	public boolean dustDevils = true;
	/** Dry bushes that the wind rolls through dry land, most of them in fall. */
	public boolean tumbleweeds = true;
	/** Strong gusts push whoever walks, flies or sails, and carry arrows and dropped things off. */
	public boolean windPushes = true;
	/** Freezing rain in late fall and late winter: ice on the ground, icicles, and branches that snap. */
	public boolean iceStorms = true;
	/** They grow on the edges of roofs in winter, and fall on those who walk under them. */
	public boolean icicles = true;
	/** Heavy rain leaves puddles, and turns paths and bare earth to mud. */
	public boolean mud = true;
	/** Lightning far away that you hear later than you see it, and that strikes those who stand on a hilltop or swim in open water. */
	public boolean thunder = true;
	/** Jungles and savannas have a rainy season and a dry one. */
	public boolean rainySeason = true;
	/** Every other year one comes in from the sea, late in summer or early in fall. */
	public boolean hurricanes = true;
	/** Shimmering heat, a ring around the sun before snow, and shooting stars. */
	public boolean skySigns = true;
	/** Every season begins up to 18 days early or late. */
	public boolean yearsDiffer = true;
	/** How many chunks away the land has seasons. Only land the game shows (its render distance) can have them. */
	public int seasonDistance = 32;
	/** Average number of dry-lightning strikes near each player during a summer drought. 0 disables them. */
	public double droughtLightningPerSummer = 1.5;
	/** Fraction of melted layers that runs off as water instead of soaking into the ground. */
	public double meltwaterRunoff = 0.3;

	private static final Gson GSON = new Gson();

	/** What counts right now. */
	public static SeasonConfig INSTANCE = new SeasonConfig();
	/** What the file says. */
	private static SeasonConfig file = new SeasonConfig();

	/** Opens a world with what was chosen for it. */
	public static void use(String chosen) {
		SeasonConfig c = GSON.fromJson(chosen, SeasonConfig.class);
		c.share(file);
		INSTANCE = c;
	}

	/** Changes a setting. */
	public static void edit(Consumer<SeasonConfig> how) {
		SeasonConfig c = INSTANCE.copy();
		how.accept(c);
		file.share(c);
		file.save();
		INSTANCE = c;
	}

	/** Makes the choices of this world those of the file. */
	public static void intoFile() {
		file = INSTANCE.copy();
		file.save();
	}

	public static String choices() {
		return GSON.toJson(INSTANCE);
	}

	public static String fromFile() {
		return GSON.toJson(file);
	}

	/** Everything on, as it is without any choice. */
	public static String everything() {
		return GSON.toJson(new SeasonConfig());
	}

	/** The world is closed. */
	public static void leave() {
		INSTANCE = file.copy();
	}

	/** How a world on "Normal" from version 1.18.0 was: nothing that hurts people, breaks things or changes a rule of the game. */
	public static String calm() {
		SeasonConfig c = file.copy();
		c.winterSurvival = 0;
		c.iceStorms = c.icicles = c.mud = c.thunder = c.hurricanes = c.cropSeasons = c.summerHeat = c.sandstorms = c.hail = c.noWinterFarming = c.breedingSeasons = c.roofsCollapse = c.avalanches = c.blizzards = c.floods = c.glaciers = c.dunes = c.wildfires = c.severeStorms = c.tornadoes = c.hotAir = c.smoke = false;
		return GSON.toJson(c);
	}

	private SeasonConfig copy() {
		return GSON.fromJson(GSON.toJson(this), SeasonConfig.class);
	}

	/** Takes over what is the same in every world. */
	private void share(SeasonConfig from) {
		daysPerYear = from.daysPerYear;
		timePassesWhileAway = from.timePassesWhileAway;
		startYear = from.startYear;
		seasonDistance = from.seasonDistance;
		droughtLightningPerSummer = from.droughtLightningPerSummer;
		meltwaterRunoff = from.meltwaterRunoff;
	}

	public void save() {
		try {
			Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("living_seasons.json"), new GsonBuilder().setPrettyPrinting().create().toJson(this));
		} catch (Exception e) {
			LivingSeasons.LOG.warn("Could not save settings", e);
		}
	}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("living_seasons.json");
		SeasonConfig read = read(file);
		INSTANCE = read != null ? read : new SeasonConfig();
		// A file that could not be read stays as it is, so that it can be corrected on the spot.
		if (read != null) INSTANCE.save();
		SeasonConfig.file = INSTANCE.copy();
	}

	/** What a settings file says, or null if it makes no sense. That one is copied first, because the next change of a setting writes over it. */
	public static SeasonConfig read(Path file) {
		SeasonConfig c = null;
		try {
			if (Files.exists(file)) c = GSON.fromJson(Files.readString(file), SeasonConfig.class);
		} catch (Exception e) {
			LivingSeasons.LOG.warn("Could not read {}, using defaults", file, e);
			keep(file);
			return null;
		}
		if (c == null) c = new SeasonConfig();
		// New worlds used to start in late August, and older settings files still say so.
		if (c.startYear == 1.9) c.startYear = new SeasonConfig().startYear;
		if (!(c.daysPerYear >= 1)) c.daysPerYear = 1;
		c.seasonDistance = Math.clamp(c.seasonDistance, 4, 32);
		return c;
	}

	/** Copies a broken settings file to the first free name next to it, unless the same one was kept before. */
	private static void keep(Path file) {
		try {
			for (int i = 1; ; i++) {
				Path copy = file.resolveSibling(file.getFileName() + ".broken" + (i == 1 ? "" : "-" + i));
				if (!Files.exists(copy)) {
					Files.copy(file, copy);
					LivingSeasons.LOG.warn("Your settings were kept in {}", copy);
					return;
				}
				if (Files.mismatch(file, copy) < 0) return;
			}
		} catch (Exception e) {
			LivingSeasons.LOG.warn("Could not keep a copy of {}", file, e);
		}
	}
}
