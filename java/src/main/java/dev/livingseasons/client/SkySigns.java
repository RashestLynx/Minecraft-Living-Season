package dev.livingseasons.client;

import dev.livingseasons.LivingSeasons;
import dev.livingseasons.SeasonConfig;
import dev.livingseasons.core.SeasonClock;
import dev.livingseasons.core.Tempest;
import dev.livingseasons.world.Seasonal;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.QuadParticleRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shimmering heat over hot ground, a ring around the sun before snow, shooting stars on clear nights, and bolts on the horizon. */
public class SkySigns {
	private static final double FAR = 90;
	/** Where the sun has got to, as the sky is drawn. */
	public static float sun;
	private static float halo;
	private static Sign ring;
	private static ClientLevel in;

	static void tick(Minecraft mc, ClientLevel level) {
		if (in != level) {
			in = level;
			ring = null;
			halo = 0;
		}
		if (level.dimension() != Level.OVERWORLD || !SeasonConfig.INSTANCE.skySigns) {
			halo = 0;
			return;
		}
		SeasonClock clock = SeasonClock.current;
		Vec3 eye = mc.gameRenderer.getMainCamera().position();
		BlockPos at = BlockPos.containing(eye);
		long time = Math.floorMod(level.getDayTime(), 24000L);
		var random = level.random;
		boolean dry = level.getRainLevel(1) < 0.1F, day = time > 400 && time < 11600;

		// High, thin clouds of ice come well before the thick ones.
		boolean ringed = dry && day && clock.freezing(66) && clock.cover() > 0.08F && clock.cover() < 0.8F && Seasonal.is(level.getBiome(at).value());
		halo = Mth.approach(halo, ringed ? 1 : 0, 0.01F);
		if (halo > 0 && (ring == null || !ring.isAlive()) && mc.particleEngine.createParticle(LivingSeasons.SUN_HALO, eye.x, eye.y, eye.z, 0, 0, 0) instanceof Sign s) ring = s;

		boolean night = time > 13800 && time < 22200;
		if (dry && night && clock.cover() < 0.3F && Ambience.veil() < 0.3F && random.nextInt(Tempest.meteors(clock) ? 50 : 700) == 0) star(mc, eye, random.nextDouble() * Math.PI * 2);

		boolean hot = Seasonal.sandy(level.getBiome(at)) && clock.month() >= 2 && clock.month() <= 7 || clock.heatWave();
		if (hot && dry && time > 2500 && time < 10000 && Ambience.sand < 0.1F) for (int i = 0; i < 5; i++) {
			double a = random.nextDouble() * Math.PI * 2, r = 9 + random.nextDouble() * 26, x = eye.x + Math.cos(a) * r, z = eye.z + Math.sin(a) * r;
			int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
			if (Math.abs(g - eye.y) < 10 && level.getFluidState(BlockPos.containing(x, g - 1, z)).isEmpty()) level.addParticle(LivingSeasons.SHIMMER, x, g + 0.1 + random.nextDouble() * 0.5, z, 0, 0.018, 0);
		}
	}

	/** One shooting star, somewhere in this direction. */
	public static void star(Minecraft mc, Vec3 eye, double a) {
		mc.particleEngine.createParticle(LivingSeasons.SHOOTING_STAR, eye.x, eye.y, eye.z, a, 0, 0);
	}

	/** For tests: at full strength at once. */
	public static void haloNow() {
		halo = 1;
	}

	/** Towards the sun, the way the game draws it. */
	private static Vector3f toSun() {
		return new Vector3f(0, 1, 0).rotate(new Quaternionf().rotationX((float) (Math.PI / 2 - SeasonClock.current.noonSun())).rotateY((float) (-Math.PI / 2)).rotateX(sun));
	}

	/** Hangs in the sky however far you walk. */
	abstract static class Sign extends SingleQuadParticle {
		Sign(ClientLevel level, double x, double y, double z, SpriteSet sprites, int lifetime) {
			super(level, x, y, z, sprites.get(level.random));
			hasPhysics = false;
			this.lifetime = lifetime;
			follow();
		}

		/** The game leaves out particles behind you, so this one is always said to be right in front of your eyes. */
		private void follow() {
			var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
			Vec3 eye = camera.position();
			var to = camera.forwardVector();
			setPos(eye.x + to.x() * 3, eye.y + to.y() * 3, eye.z + to.z() * 3);
		}

		@Override
		public void tick() {
			if (age++ >= lifetime) remove();
			follow();
		}

		static double far() {
			return FAR * SkyLights.reach(FAR);
		}

		/** Draws it that way off, its face towards you, turned by so much. */
		void draw(QuadParticleRenderState state, Vector3f to, double size, float roll, float partial) {
			double far = far();
			quadSize = (float) (far * size);
			float yaw = (float) Math.atan2(-to.x, -to.z), pitch = (float) Math.asin(Mth.clamp(to.y, -1, 1));
			extractRotatedQuad(state, new Quaternionf().rotationY(yaw).rotateX(pitch).rotateZ(roll), (float) (to.x * far), (float) (to.y * far), (float) (to.z * far), partial);
		}

		@Override
		protected int getLightColor(float partial) {
			return 0xF000F0;
		}

		@Override
		protected Layer getLayer() {
			return Layer.TRANSLUCENT;
		}
	}

	static class Halo extends Sign {
		Halo(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites, Integer.MAX_VALUE);
		}

		@Override
		public void tick() {
			super.tick();
			if (halo <= 0 || ring != this && ring != null) remove();
		}

		@Override
		public void extract(QuadParticleRenderState state, Camera camera, float partial) {
			Vector3f to = toSun();
			setAlpha((float) (0.75 * halo * Math.clamp(to.y * 6, 0, 1)));
			// A ring of 22 degrees.
			draw(state, to, 0.46, 0, partial);
		}

		static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
			return (type, level, x, y, z, a, b, c, random) -> new Halo(level, x, y, z, sprites);
		}
	}

	static class Star extends Sign {
		private final Vector3f from, by;

		Star(ClientLevel level, double x, double y, double z, double a, SpriteSet sprites) {
			super(level, x, y, z, sprites, 9 + level.random.nextInt(8));
			double up = Math.toRadians(28 + level.random.nextInt(35));
			from = new Vector3f((float) (Math.cos(a) * Math.cos(up)), (float) Math.sin(up), (float) (Math.sin(a) * Math.cos(up)));
			// Sideways and down.
			float side = level.random.nextBoolean() ? 1 : -1;
			by = new Vector3f((float) -Math.sin(a) * side, -0.45F - level.random.nextFloat() * 0.4F, (float) Math.cos(a) * side).normalize().mul(0.032F);
		}

		@Override
		public void extract(QuadParticleRenderState state, Camera camera, float partial) {
			float t = age + partial;
			Vector3f to = new Vector3f(from).add(new Vector3f(by).mul(t)).normalize();
			setAlpha((float) Math.sin(Math.PI * Math.min(1, t / lifetime)) * (1 - Ambience.veil()));
			// Its tail points to where it came from: how far that is to the right and up, seen from here.
			Vector3f right = new Vector3f(0, 1, 0).cross(new Vector3f(to).negate()).normalize(), up = new Vector3f(to).negate().cross(right);
			draw(state, to, 0.075, (float) Math.atan2(by.dot(up), by.dot(right)), partial);
		}

		static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
			return (type, level, x, y, z, a, b, c, random) -> new Star(level, x, y, z, a, sprites);
		}
	}

	static class Bolt extends Sign {
		private final double a, size;

		Bolt(ClientLevel level, double x, double y, double z, double a, double size, SpriteSet sprites) {
			super(level, x, y, z, sprites, 7);
			this.a = a;
			this.size = size;
		}

		@Override
		public void extract(QuadParticleRenderState state, Camera camera, float partial) {
			// It flickers once.
			setAlpha(age == 3 ? 0.25F : age > 5 ? 0.4F : 1);
			// Its foot stands on the horizon.
			double tall = 0.3 * size;
			draw(state, new Vector3f((float) Math.cos(a), (float) tall * 0.9F, (float) Math.sin(a)).normalize(), tall, 0, partial);
		}

		static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
			return (type, level, x, y, z, a, size, c, random) -> new Bolt(level, x, y, z, a, size, sprites);
		}
	}
}
