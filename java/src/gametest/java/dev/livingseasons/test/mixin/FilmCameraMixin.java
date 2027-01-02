package dev.livingseasons.test.mixin;

import dev.livingseasons.test.FilmCam;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class FilmCameraMixin {
	@Shadow private boolean detached;

	@Shadow protected abstract void setRotation(float yaw, float pitch);

	@Shadow protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "setup", at = @At("TAIL"))
	private void film(Level level, Entity entity, boolean third, boolean mirrored, float partial, CallbackInfo ci) {
		if (!FilmCam.on) return;
		Vec3 base = FilmCam.follow ? entity.getPosition(partial) : Vec3.ZERO;
		detached = true;
		setRotation((float) FilmCam.at(3, partial), (float) FilmCam.at(4, partial));
		setPosition(base.x + FilmCam.at(0, partial), base.y + FilmCam.at(1, partial), base.z + FilmCam.at(2, partial));
	}
}
