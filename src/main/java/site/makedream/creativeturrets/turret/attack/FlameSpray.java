package site.makedream.creativeturrets.turret.attack;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.turret.config.TurretConfig;
import site.makedream.creativeturrets.turret.control.TurretPose;
import site.makedream.creativeturrets.turret.targeting.TurretTargeting;

final class FlameSpray {
	private static final ResourceKey<DamageType> FLAME =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("flame"));
	private static final double MIN_DOT = Math.cos(Math.toRadians(18));

	private FlameSpray() {}

	static float fire(ServerLevel level, BlockPos turret, Vec3 origin, TurretPose pose, Direction mount, Mob primary, TurretConfig config) {
		Vec3 muzzle = pose.muzzle(origin, mount);
		Vec3 forward = muzzle.subtract(origin).normalize();
		Vec3 end = origin.add(forward.scale(config.range()));
		var wall = TurretTargeting.traceBlocks(level, origin, end, turret);
		if (wall != null) {
			end = wall.getLocation();
		}
		var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(FLAME);
		var damage = new DamageSource(type, origin);
		BlockPos feet = primary.blockPosition();
		// 锥体内逐个目标检查遮挡，防止侧翼火焰穿过墙壁或友军。
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(origin, origin).inflate(config.range()),
				m -> TurretTargeting.canTarget(level, origin, m, config))) {
			Vec3 delta = mob.getBoundingBox().getCenter().subtract(origin);
			if (mob != primary && (forward.dot(delta.normalize()) < MIN_DOT
					|| !TurretTargeting.hasClearShot(level, turret, origin, mob))) {
				continue;
			}
			if (mob.hurtServer(level, damage, config.damage()) && config.ignite() && mob.isAlive()) {
				mob.igniteForSeconds(2);
			}
		}
		if (config.ignite()) {
			igniteGround(level, turret, origin, feet);
		}
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.3F, 1.3F);
		return (float) Math.max(0, origin.distanceTo(end) - TurretPose.BARREL_LENGTH);
	}

	private static void igniteGround(ServerLevel level, BlockPos turret, Vec3 origin, BlockPos feet) {
		if (!level.isLoaded(feet) || !level.getWorldBorder().isWithinBounds(feet) || !level.getBlockState(feet).isAir()
				|| TurretTargeting.traceBlocks(level, origin, Vec3.atCenterOf(feet), turret) != null) {
			return;
		}
		for (Direction direction : Direction.values()) {
			var adjacent = feet.relative(direction);
			if (!level.isLoaded(adjacent) || level.getBlockState(adjacent).is(Blocks.TNT)) {
				return;
			}
		}
		if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(feet).inflate(1),
				e -> !(e instanceof Mob mob && TurretTargeting.isHostile(level, mob))).isEmpty()) {
			return;
		}
		var fire = BaseFireBlock.getState(level, feet);
		if (fire.canSurvive(level, feet)) {
			level.setBlockAndUpdate(feet, fire);
		}
	}
}
