package dev.livingseasons.world;

import com.mojang.serialization.Codec;
import dev.livingseasons.LivingSeasons;
import dev.livingseasons.SeasonConfig;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Every world keeps its own settings. */
public class WorldSettings {
	private static final AttachmentType<String> CHOICES = AttachmentRegistry.createPersistent(LivingSeasons.id("choices"), Codec.STRING);
	/**
	 * From versions 1.18.0 to 2.0.0, which had a Stone Age where everything was on, and "Normal" where one could choose.
	 * True is Normal, and so is every world since.
	 */
	private static final AttachmentType<Boolean> MODE = AttachmentRegistry.createPersistent(LivingSeasons.id("plays_as_normal"), Codec.BOOL);
	/** The same in the first of them. */
	private static final AttachmentType<Boolean> OLD_AGES = AttachmentRegistry.createPersistent(LivingSeasons.id("stone_age"), Codec.BOOL);
	private static final AttachmentType<Boolean> OLD_NORMAL = AttachmentRegistry.createPersistent(LivingSeasons.id("normal_minecraft"), Codec.BOOL);
	/** Fields can be worked in winter. For each player, so that their own game knows it as well. */
	private static final AttachmentType<Boolean> WINTER_FIELDS = AttachmentRegistry.create(LivingSeasons.id("winter_fields"), b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private static ServerLevel overworld;

	/** Loads this class before any world does. */
	public static void init() {
	}

	/** fresh: this world was made a moment ago. */
	static void start(ServerLevel level, boolean fresh) {
		overworld = level;
		boolean server = level.getServer().isDedicatedServer();
		String chosen;
		if (level.hasAttached(MODE)) {
			if (!level.getAttachedOrElse(MODE, true)) chosen = SeasonConfig.everything();
			else chosen = server ? SeasonConfig.fromFile() : level.getAttachedOrElse(CHOICES, SeasonConfig.fromFile());
		} else if (!fresh && level.getAttachedOrElse(OLD_NORMAL, false)) chosen = SeasonConfig.calm();
		else if (!fresh && level.getAttachedOrElse(OLD_AGES, false)) chosen = SeasonConfig.everything();
		else chosen = SeasonConfig.fromFile();
		SeasonConfig.use(chosen);
		level.setAttached(MODE, true);
		level.setAttached(CHOICES, SeasonConfig.choices());
		// The file is read again at the next start, so it has to say the same.
		if (server) SeasonConfig.intoFile();
	}

	/** Remembers what was chosen, and tells everybody. */
	static void keep() {
		if (overworld == null) return;
		overworld.setAttached(CHOICES, SeasonConfig.choices());
		if (overworld.getServer().isDedicatedServer()) SeasonConfig.intoFile();
		for (ServerPlayer p : overworld.getServer().getPlayerList().getPlayers()) tell(p);
	}

	public static void tell(ServerPlayer p) {
		boolean fields = !SeasonConfig.INSTANCE.noWinterFarming;
		if (p.getAttachedOrElse(WINTER_FIELDS, false) != fields) p.setAttached(WINTER_FIELDS, fields);
	}

	/** Works on both sides. */
	public static boolean winterFields(Player p) {
		return p.level().isClientSide() ? p.getAttachedOrElse(WINTER_FIELDS, false) : !SeasonConfig.INSTANCE.noWinterFarming;
	}
}
