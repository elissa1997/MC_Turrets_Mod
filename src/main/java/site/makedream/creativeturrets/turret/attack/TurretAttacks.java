package site.makedream.creativeturrets.turret.attack;

import net.minecraft.core.particles.ParticleTypes;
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
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.control.TurretPose;

public final class TurretAttacks {
	private static final ResourceKey<DamageType> LASER =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("laser"));

	private TurretAttacks() {}

	public static TurretMotionPayload fire(ServerLevel level, TurretBlockEntity turret, Vec3 origin, TurretPose pose, Mob target) {
		var config = turret.config();
		var mount = turret.mount();
		byte effect = TurretMotionPayload.RECOIL;
		float length = 0;
		switch (AttackMode.find(config.mode())) {
			case MACHINE_GUN -> MachineGun.fire(level, origin, pose, mount, target, config.damage());
			case CANNON, ROCKET -> Cannon.fire(level, turret, origin, pose, mount);
			case LASER -> {
				effect = TurretMotionPayload.LASER;
				length = laser(level, origin, pose.muzzle(origin, mount), target, config.damage());
			}
			case FLAME -> {
				effect = TurretMotionPayload.FLAME;
				length = FlameSpray.fire(level, turret.getBlockPos(), origin, pose, mount, target, config);
			}
		}
		return new TurretMotionPayload(turret.getBlockPos(), pose.yaw(), pose.pitch(), effect, length);
	}

	// 公共开火检查已确认目标是沿射线第一个可命中的实体。
	private static float laser(ServerLevel level, Vec3 origin, Vec3 muzzle, Mob target, int damage) {
		var box = target.getBoundingBox();
		Vec3 hit = box.contains(origin) ? origin : box.clip(origin, box.getCenter()).orElse(box.getCenter());
		var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(LASER);
		target.hurtServer(level, new DamageSource(type, origin), damage);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.45F, 1.8F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, hit.x, hit.y, hit.z, 6, 0.06, 0.06, 0.06, 0.07);
		return (float) Math.max(0, origin.distanceTo(hit) - TurretPose.BARREL_LENGTH);
	}
}
