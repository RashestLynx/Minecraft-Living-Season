package dev.livingseasons.net;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.core.SeasonClock;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** sky: everything that is either there or not, one bit each. */
public record SeasonPayload(double year, double perTick, float windX, float windZ, float fog, float rime, int sky, float rain, float cover, float chill, float dust, float hurricane, float downpour, float flashes, float early, float soak) implements CustomPacketPayload {
	private static final int BLIZZARD = 1, SEVERE = 2, FLURRY = 4, HAIL = 8, HEAT = 16, SAND = 32, ICE = 64;
	public static final Type<SeasonPayload> TYPE = new Type<>(LivingSeasons.id("clock"));
	public static final StreamCodec<ByteBuf, SeasonPayload> CODEC = StreamCodec.of((buf, p) -> {
		buf.writeDouble(p.year).writeDouble(p.perTick).writeFloat(p.windX).writeFloat(p.windZ).writeFloat(p.fog).writeFloat(p.rime);
		ByteBufCodecs.VAR_INT.encode(buf, p.sky);
		for (float f : new float[]{p.rain, p.cover, p.chill, p.dust, p.hurricane, p.downpour, p.flashes, p.early, p.soak}) buf.writeFloat(f);
	}, buf -> new SeasonPayload(buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), ByteBufCodecs.VAR_INT.decode(buf),
		buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

	public static SeasonPayload of(SeasonClock c) {
		int sky = (c.blizzard() ? BLIZZARD : 0) | (c.severe() ? SEVERE : 0) | (c.flurry() ? FLURRY : 0) | (c.hail() ? HAIL : 0) | (c.heatWave() ? HEAT : 0) | (c.sandstorm() ? SAND : 0) | (c.ice() ? ICE : 0);
		return new SeasonPayload(c.year(), c.yearPerTick(), c.windX(), c.windZ(), c.fog(), c.rime(), sky, c.rain(), c.cover(), c.chill(), c.dust(), c.hurricane(), c.downpour(), c.flashes(), c.early(), c.soak());
	}

	private boolean has(int bit) {
		return (sky & bit) != 0;
	}

	public SeasonClock clock() {
		return new SeasonClock(year, perTick, windX, windZ, has(BLIZZARD), has(SEVERE), fog, has(FLURRY), rime, has(HAIL), has(HEAT), has(SAND), rain, cover, chill, dust, has(ICE), hurricane, downpour, flashes, early, soak);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
