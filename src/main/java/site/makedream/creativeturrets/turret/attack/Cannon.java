package site.makedream.creativeturrets.turret.attack;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.entity.CannonShell;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;
import site.makedream.creativeturrets.turret.control.TurretPose;
import site.makedream.creativeturrets.turret.targeting.TurretTargeting;

import java.util.ArrayList;

public final class Cannon {
	private static final ResourceKey<DamageType> BLAST =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("cannon"));
	private static final ResourceKey<DamageType> ROCKET =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("rocket"));

	private Cannon() {
	}

	public static void fire(ServerLevel level, TurretBlockEntity turret, Vec3 origin, TurretPose pose, Direction mount) {
		Vec3 muzzle = pose.muzzle(origin, mount);
		level.addFreshEntity(new CannonShell(level, turret, origin, muzzle));
		boolean rocket = AttackMode.ROCKET.id.equals(turret.config().mode());
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, rocket ? SoundEvents.FIREWORK_ROCKET_LAUNCH
				: SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 0.8F, rocket ? 0.9F : 0.65F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.06, 0.06, 0.06, 0.025);
	}

	public static void explode(ServerLevel level, Vec3 center, TurretConfig shot) {
		int radius = shot.blastRadius();
		var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
				.getOrThrow(AttackMode.ROCKET.id.equals(shot.mode()) ? ROCKET : BLAST);
		var source = new DamageSource(type, center);
		// 先按爆炸前的遮挡计算伤害，不触发原版爆炸的无差别伤害、击退或引燃。
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(center, center).inflate(radius),
				m -> TurretTargeting.isHostile(level, m))) {
			var box = mob.getBoundingBox();
			double distance = Math.sqrt(box.distanceToSqr(center));
			if (distance >= radius || TurretTargeting.traceBlocks(level, center, box.getCenter(), null) != null) {
				continue;
			}
			float damage = distance < 0.01 ? shot.damage() : (float) (shot.damage() * (1 - distance / radius));
			mob.hurtServer(level, source, damage);
		}
		if (shot.destroyTerrain()) {
			breakTerrain(level, center, radius);
		}
		var effect = radius >= 3 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION;
		level.sendParticles(effect, center.x, center.y, center.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y, center.z, radius * 5, 0.25, 0.25, 0.25, 0.08);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.5F, 0.9F);
	}

	public static void breakTerrain(ServerLevel level, Vec3 center, int radius) {
		var blocks = new ArrayList<BlockPos>();
		var origin = BlockPos.containing(center);
		// 先确定暴露在爆心的表层，避免迭代顺序导致同一发炮弹连续穿透多层墙。
		for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -radius, -radius), origin.offset(radius, radius, radius))) {
			if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
				continue;
			}
			var state = level.getBlockState(pos);
			if (state.isAir() || state.hasBlockEntity() || state.is(Blocks.TNT) || !state.getFluidState().isEmpty()
					|| state.getDestroySpeed(level, pos) < 0) {
				continue;
			}
			Vec3 middle = Vec3.atCenterOf(pos);
			double distance = center.distanceTo(middle);
			if (distance >= radius || state.getBlock().getExplosionResistance() > (radius - distance) * 4) {
				continue;
			}
			if (TurretTargeting.traceBlocks(level, center, middle, pos) == null) {
				blocks.add(pos.immutable());
			}
		}
		for (BlockPos pos : blocks) {
			level.destroyBlock(pos, false);
		}
	}
}
