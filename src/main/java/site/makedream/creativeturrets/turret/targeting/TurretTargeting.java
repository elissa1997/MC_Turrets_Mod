package site.makedream.creativeturrets.turret.targeting;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.Comparator;
import java.util.Set;

public final class TurretTargeting {
	// MONSTER 分类也包含中立生物和可驯服坐骑。两种蜘蛛无论是否被激怒都可成为目标。
	private static final Set<EntityType<?>> HOSTILES = Set.of(
			EntityTypes.BLAZE, EntityTypes.BOGGED, EntityTypes.BREEZE, EntityTypes.CAVE_SPIDER, EntityTypes.CREAKING,
			EntityTypes.CREEPER, EntityTypes.DROWNED, EntityTypes.ELDER_GUARDIAN, EntityTypes.ENDERMITE,
			EntityTypes.ENDER_DRAGON, EntityTypes.EVOKER, EntityTypes.GHAST, EntityTypes.GIANT,
			EntityTypes.GUARDIAN, EntityTypes.HOGLIN, EntityTypes.HUSK, EntityTypes.ILLUSIONER,
			EntityTypes.MAGMA_CUBE, EntityTypes.PARCHED, EntityTypes.PHANTOM, EntityTypes.PIGLIN_BRUTE,
			EntityTypes.PILLAGER, EntityTypes.RAVAGER, EntityTypes.SHULKER, EntityTypes.SILVERFISH,
			EntityTypes.SKELETON, EntityTypes.SLIME, EntityTypes.SPIDER, EntityTypes.STRAY, EntityTypes.VEX,
			EntityTypes.VINDICATOR, EntityTypes.WARDEN, EntityTypes.WITCH, EntityTypes.WITHER,
			EntityTypes.WITHER_SKELETON, EntityTypes.ZOGLIN, EntityTypes.ZOMBIE, EntityTypes.ZOMBIE_VILLAGER
	);

	private TurretTargeting() {
	}

	public static boolean isHostile(ServerLevel level, Mob mob) {
		return HOSTILES.contains(mob.getType()) && mob.level() == level && mob.isAlive()
				&& !mob.isRemoved() && !mob.isInvulnerable() && mob.isAttackable() && mob.canBeHitByProjectile()
				&& !(mob instanceof Creaking creaking && creaking.isHeartBound())
				&& level.isPositionEntityTicking(mob.blockPosition());
	}

	public static boolean canTarget(ServerLevel level, Vec3 origin, Mob mob, TurretConfig config) {
		return isHostile(level, mob) && origin.distanceToSqr(mob.getBoundingBox().getCenter()) <= config.range() * config.range()
				&& (!AttackMode.FLAME.id.equals(config.mode()) || !mob.fireImmune());
	}

	public static boolean canTarget(ServerLevel level, Vec3 origin, Mob mob, double range, float minPitch, float maxPitch) {
		if (!isHostile(level, mob)) {
			return false;
		}
		Vec3 delta = mob.getBoundingBox().getCenter().subtract(origin);
		if (delta.lengthSqr() > range * range) {
			return false;
		}
		float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
		return pitch >= minPitch && pitch <= maxPitch;
	}

	public static @Nullable Mob nearestVisible(ServerLevel level, BlockPos pos, Vec3 origin,
			double range, float minPitch, float maxPitch) {
		var candidates = level.getEntitiesOfClass(Mob.class, new AABB(origin, origin).inflate(range),
				mob -> canTarget(level, origin, mob, range, minPitch, maxPitch));
		candidates.sort(Comparator.comparingDouble(mob -> origin.distanceToSqr(mob.getBoundingBox().getCenter())));
		for (Mob candidate : candidates) {
			if (findVisibleAimPoint(level, pos, origin, candidate, minPitch, maxPitch) != null) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * 为露出 1 格掩体或射击孔的目标依次探测可见瞄准点：中心 -> 胸口/头部 -> 头顶 -> 下半身 -> 两侧边缘。
	 * 仅返回同时满足俯仰限位、无方块遮挡且无其他生物挡线的真实可见点。
	 */
	public static @Nullable Vec3 findVisibleAimPoint(ServerLevel level, BlockPos turret, Vec3 origin,
			Mob target, float minPitch, float maxPitch) {
		AABB box = target.getBoundingBox();
		double cx = (box.minX + box.maxX) * 0.5;
		double cz = (box.minZ + box.maxZ) * 0.5;
		double h = box.maxY - box.minY;
		double dx = box.maxX - box.minX;
		double dz = box.maxZ - box.minZ;
		double sideX = -dz * 0.25;
		double sideZ = dx * 0.25;

		Vec3[] samples = {
				new Vec3(cx, box.minY + h * 0.50, cz),
				new Vec3(cx, box.minY + h * 0.78, cz),
				new Vec3(cx, box.minY + h * 0.88, cz),
				new Vec3(cx, box.minY + h * 0.28, cz),
				new Vec3(cx + sideX, box.minY + h * 0.75, cz + sideZ),
				new Vec3(cx - sideX, box.minY + h * 0.75, cz - sideZ)
		};
		for (Vec3 point : samples) {
			Vec3 delta = point.subtract(origin);
			float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
			if (pitch < minPitch || pitch > maxPitch) {
				continue;
			}
			if (hasClearPoint(level, turret, origin, target, point)) {
				return point;
			}
		}
		return null;
	}

	private static boolean hasClearPoint(ServerLevel level, BlockPos turret, Vec3 origin, Mob target, Vec3 point) {
		if (traceBlocks(level, origin, point, turret) != null) {
			return false;
		}
		AABB targetBox = target.getBoundingBox();
		Vec3 hit = targetBox.contains(origin) ? origin : targetBox.clip(origin, point).orElse(point);
		for (Entity other : level.getEntities(target, new AABB(origin, hit).inflate(1.0E-5),
				e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e.canBeHitByProjectile()))) {
			AABB box = other.getBoundingBox();
			if (box.contains(origin) || box.contains(hit) || box.clip(origin, hit).isPresent()) {
				return false;
			}
		}
		return true;
	}

	public static @Nullable Mob nearestVisible(ServerLevel level, BlockPos pos, Vec3 origin, TurretConfig config) {
		var candidates = level.getEntitiesOfClass(Mob.class, new AABB(origin, origin).inflate(config.range()),
				mob -> canTarget(level, origin, mob, config));
		candidates.sort(Comparator.comparingDouble(mob -> origin.distanceToSqr(mob.getBoundingBox().getCenter())));
		for (Mob candidate : candidates) {
			if (hasClearShot(level, pos, origin, candidate)) {
				return candidate;
			}
		}
		return null;
	}

	public static boolean hasClearShot(ServerLevel level, BlockPos turret, Vec3 origin, Mob target) {
		Vec3 end = target.getBoundingBox().getCenter();
		// 从转轴开始，仅跳过炮塔自身。炮口贴墙时也不能越过紧邻的方块。
		if (traceBlocks(level, origin, end, turret) != null) {
			return false;
		}

		// 任何更靠前的实体都会阻挡本次射击，包括创造玩家和非敌对生物。
		AABB targetBox = target.getBoundingBox();
		Vec3 hit = targetBox.contains(origin) ? origin : targetBox.clip(origin, end).orElse(end);
		for (Entity other : level.getEntities(target, new AABB(origin, hit).inflate(1.0E-5),
				e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e.canBeHitByProjectile()))) {
			AABB box = other.getBoundingBox();
			if (box.contains(origin) || box.contains(hit) || box.clip(origin, hit).isPresent()) {
				return false;
			}
		}
		return true;
	}

	// null 表示畅通。未加载的区块只阻断射线，不产生爆炸落点。
	public static @Nullable BlockHitResult traceBlocks(ServerLevel level, Vec3 start, Vec3 end, @Nullable BlockPos ignored) {
		return BlockGetter.traverseBlocks(start, end, level, (world, pos) -> {
			if (pos.equals(ignored)) {
				return null;
			}
			var chunk = world.getChunkSource().getChunkNow(
					SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
			if (chunk == null) {
				return BlockHitResult.miss(start, Direction.UP, pos.immutable());
			}
			var shape = chunk.getBlockState(pos).getCollisionShape(world, pos);
			return shape.clip(start, end, pos);
		}, world -> null);
	}
}
