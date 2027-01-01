package site.makedream.creativeturrets.turret.attack;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.TrailParticleOption;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.turret.control.TurretPose;

public final class MachineGun {
	private static final ResourceKey<DamageType> BULLET =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("machine_gun"));

	private MachineGun() {
	}

	public static void fire(ServerLevel level, Vec3 origin, TurretPose pose, Direction mount, Mob target, float damage) {
		var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BULLET);
		Vec3 center = target.getBoundingBox().getCenter();
		Vec3 hit = target.getBoundingBox().clip(origin, center).orElse(center);
		Vec3 muzzle = pose.muzzle(origin, mount);
		// 贴身目标可能已包住炮口，避免曳光反向穿回炮塔。
		if (origin.distanceToSqr(hit) < origin.distanceToSqr(muzzle)) {
			hit = muzzle;
		}
		target.hurtServer(level, new DamageSource(type, origin), damage);
		level.sendParticles(new TrailParticleOption(hit, 0xFFD064, 3),
				muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.DISPENSER_LAUNCH, SoundSource.BLOCKS, 0.4F, 1.6F);
	}
}
