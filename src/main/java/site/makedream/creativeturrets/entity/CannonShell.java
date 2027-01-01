package site.makedream.creativeturrets.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.registry.ModEntities;
import site.makedream.creativeturrets.turret.attack.Cannon;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;
import site.makedream.creativeturrets.turret.control.TurretPose;
import site.makedream.creativeturrets.turret.targeting.TurretTargeting;

public final class CannonShell extends Entity implements ItemSupplier {
	private static final double SPEED = 0.85;
	private static final int MAX_AGE = 48;
	private final boolean rocket;
	private final ItemStack model = new ItemStack(Items.FIRE_CHARGE);
	private @Nullable TurretBlockEntity source;
	private TurretConfig shot = TurretConfig.DEFAULT;
	private long expires;
	private double remaining;

	public CannonShell(EntityType<? extends CannonShell> type, Level level) {
		super(type, level);
		rocket = type == ModEntities.ROCKET;
		noPhysics = true;
	}

	public CannonShell(ServerLevel level, TurretBlockEntity source, Vec3 origin, Vec3 muzzle) {
		this(AttackMode.ROCKET.id.equals(source.config().mode()) ? ModEntities.ROCKET : ModEntities.SHELL, level);
		this.source = source;
		shot = source.config();
		expires = level.getGameTime() + MAX_AGE;
		remaining = shot.range() - TurretPose.BARREL_LENGTH;
		setPos(muzzle);
		setDeltaMovement(muzzle.subtract(origin).normalize().scale(rocket ? 0.4 : SPEED));
	}

	@Override
	public void tick() {
		super.tick();
		if (isRemoved()) {
			return;
		}
		Vec3 velocity = getDeltaMovement();
		if (rocket) {
			velocity = velocity.normalize().scale(Math.min(1.35, velocity.length() + 0.08));
			setDeltaMovement(velocity);
		}
		if (!(level() instanceof ServerLevel level)) {
			level().addParticle(rocket ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0, 0);
			if (rocket) {
				for (int i = 0; i < 4; i++) {
					Vec3 trail = position().subtract(velocity.normalize().scale(0.36)).subtract(velocity.scale(i * 0.25));
					level().addParticle(ParticleTypes.FLAME,
							trail.x, trail.y, trail.z, -velocity.x * 0.04, -velocity.y * 0.04, -velocity.z * 0.04);
				}
			}
			setPos(position().add(velocity));
			return;
		}
		// 配置改变、炮塔卸载或拆除时，旧弹失效，尤其不能沿用已关闭的地形破坏权限。
		if (source == null || source.isRemoved() || source.config() != shot || !shot.enabled()
				|| !level.isPositionEntityTicking(source.getBlockPos()) || level.getGameTime() >= expires) {
			discard();
			return;
		}

		Vec3 start = tickCount == 1 ? source.pivot() : position();
		double step = Math.min(remaining, velocity.length());
		Vec3 end = position().add(velocity.normalize().scale(step));
		BlockPos next = BlockPos.containing(end);
		if (!level.isPositionEntityTicking(next) || !level.getWorldBorder().isWithinBounds(next)) {
			discard();
			return;
		}
		var block = TurretTargeting.traceBlocks(level, start, end, source.getBlockPos());
		if (block != null && block.getType() == HitResult.Type.MISS) {
			discard();
			return;
		}
		Vec3 stop = block == null ? end : block.getLocation();
		Entity first = null;
		double closest = start.distanceToSqr(stop);
		// 扫过完整位移，先截断到墙面，再比较实体碰撞点，防止穿墙和高速穿透。
		for (Entity entity : level.getEntities(this, new AABB(start, stop).inflate(1.0E-5),
				e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e.canBeHitByProjectile()))) {
			var box = entity.getBoundingBox();
			Vec3 point = box.contains(start) ? start : box.clip(start, stop).orElse(null);
			if (point != null && start.distanceToSqr(point) <= closest) {
				first = entity;
				stop = point;
				closest = start.distanceToSqr(point);
			}
		}
		if (first != null || block != null) {
			if (first == null || first instanceof Mob mob && TurretTargeting.isHostile(level, mob)) {
				Cannon.explode(level, stop.subtract(velocity.scale(0.001)), shot);
			}
			discard();
			return;
		}
		remaining -= step;
		if (remaining <= 0) {
			discard();
		} else {
			setPos(end);
		}
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	public ItemStack getItem() {
		return model;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {}
}
