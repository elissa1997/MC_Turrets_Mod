package site.makedream.creativeturrets.blockentity;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.block.GdfBlock;
import site.makedream.creativeturrets.entity.GdfSeatEntity;
import site.makedream.creativeturrets.network.GdfConfigPayload;
import site.makedream.creativeturrets.network.GdfStatePayload;
import site.makedream.creativeturrets.network.TurretRedstonePayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.registry.ModEntities;
import site.makedream.creativeturrets.turret.attack.Cannon;
import site.makedream.creativeturrets.turret.config.GdfConfig;
import site.makedream.creativeturrets.turret.control.GdfGeometry;
import site.makedream.creativeturrets.turret.control.MountFrame;
import site.makedream.creativeturrets.turret.control.RedstoneControl;
import site.makedream.creativeturrets.turret.control.TurretPose;
import site.makedream.creativeturrets.turret.targeting.TurretTargeting;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class GdfBlockEntity extends BlockEntity {
	private static final ResourceKey<DamageType> AUTOCANNON =
			ResourceKey.create(Registries.DAMAGE_TYPE, CreativeTurrets.id("autocannon_35mm"));
	public static final double SHELL_SPEED = 3.8;
	// 35mm 高初速弹道在 64～96 格内几乎平直，取消下坠以匹配 3D 曳光并避免半途撞地。
	private static final double SHELL_GRAVITY = 0.0;
	private static final int MAX_SHELL_AGE = 45;
	private static final int SYNC_INTERVAL = 2;
	private static final int SEARCH_INTERVAL = 6;
	private static final float AUTO_ALIGN_TOLERANCE = 1.2F;
	private static final int MAX_CLIENT_TRACERS = 48;

	private final Direction mount;
	private final Vec3 pivot;
	private final List<ActiveShell> shells = new ArrayList<>();
	private GdfConfig config = GdfConfig.DEFAULT;
	private boolean redstoneConnected;
	private boolean redstonePowered;
	private boolean redstoneInitialized;
	private @Nullable UUID editSession;
	private @Nullable UUID editingPlayer;
	private @Nullable GdfSeatEntity seat;
	private @Nullable Mob autoTarget;
	private @Nullable Vec3 autoAimPoint;
	private long nextSearch;
	private float yaw;
	private float pitch;
	private float targetYaw;
	private float targetPitch;
	private boolean inputFiring;
	private boolean wasFiring;
	private double roundsDue;
	private int nextBarrel;
	private long nextSync;

	// 客户端插值、双管独立后坐与 3D 曳光弹迹列表。
	private final List<Tracer> clientTracers = new ArrayList<>();
	private TurretPose previousPose;
	private TurretPose syncedPose;
	private long poseTick;
	private long leftShotTick = -10;
	private long rightShotTick = -10;
	private boolean clientFiring;

	public record Tracer(Vec3 start, Vec3 dir, double totalDist, long birthTick) {
	}

	public GdfBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.GDF_ENTITY, pos, state);
		mount = state.getValue(GdfBlock.MOUNT);
		pivot = GdfGeometry.pivot(pos, mount);
		yaw = targetYaw = state.getValue(GdfBlock.FACING).toYRot();
		pitch = targetPitch = 0;
		previousPose = syncedPose = new TurretPose(yaw, pitch);
	}

	public Direction mount() {
		return mount;
	}

	public GdfConfig config() {
		return config;
	}

	public float yaw() {
		return yaw;
	}

	public float pitch() {
		return pitch;
	}

	public boolean isClientFiring() {
		return clientFiring;
	}

	public boolean isEffectivelyAutoFire() {
		return redstoneConnected ? redstonePowered : config.autoFire();
	}

	public boolean mount(ServerPlayer player) {
		if (seat != null && !seat.isRemoved() && seat.isVehicle()) {
			return false;
		}
		if (!(player.level() instanceof ServerLevel server)) {
			return false;
		}
		GdfSeatEntity created = new GdfSeatEntity(ModEntities.GDF_SEAT, server);
		created.bind(worldPosition);
		Vec3 seatPos = GdfGeometry.seatPosition(worldPosition, mount, yaw);
		created.setPos(seatPos);
		created.setYRot(mount == Direction.UP ? yaw : player.getYRot());
		if (!server.addFreshEntity(created)) {
			return false;
		}
		if (!player.startRiding(created, true, true)) {
			created.discard();
			return false;
		}
		seat = created;
		autoTarget = null;
		autoAimPoint = null;
		targetYaw = yaw;
		targetPitch = pitch;
		inputFiring = false;
		roundsDue = 0;
		return true;
	}

	public void receiveInput(ServerPlayer player, float desiredWorldYaw, float desiredWorldPitch, boolean firing) {
		if (seat == null || seat.isRemoved() || seat.getFirstPassenger() != player) {
			return;
		}
		if (mount == Direction.UP) {
			targetYaw = Mth.wrapDegrees(desiredWorldYaw);
			targetPitch = GdfGeometry.clampPitch(desiredWorldPitch);
		} else {
			// 吊装/侧装时玩家保持正常世界视角，服务端将瞄准方向解算至局部转角并限位。
			Vec3 worldDir = Vec3.directionFromRotation(desiredWorldPitch, desiredWorldYaw);
			float[] local = MountFrame.worldDirToLocal(mount, worldDir, targetYaw);
			targetYaw = Mth.wrapDegrees(local[0]);
			targetPitch = GdfGeometry.clampPitch(local[1]);
		}
		inputFiring = firing;
	}

	public GdfConfigPayload beginEdit(ServerPlayer editor) {
		if (level != null) {
			refreshRedstone(level);
		}
		editSession = UUID.randomUUID();
		editingPlayer = editor.getUUID();
		return new GdfConfigPayload(worldPosition, editSession, config, redstoneConnected, redstonePowered);
	}

	public boolean applyConfig(UUID session, GdfConfig updated) {
		if (!session.equals(editSession) || !updated.isValid()) {
			return false;
		}
		editSession = null;
		editingPlayer = null;
		// 红石连接时无人自动开关只读，保留原有手动值以便断开红石后恢复。
		GdfConfig effective = redstoneConnected
				? new GdfConfig(updated.range(), updated.damage(), updated.blastRadius(),
						updated.destroyTerrain(), updated.friendlyFire(), config.autoFire())
				: updated;
		if (!effective.equals(config)) {
			config = effective;
			autoTarget = null;
			autoAimPoint = null;
			nextSearch = 0;
			shells.clear();
			setChanged();
		}
		return true;
	}

	public void updateRedstone(ServerLevel level) {
		boolean prevConnected = redstoneConnected;
		boolean prevPowered = redstonePowered;
		refreshRedstone(level);
		if (prevConnected != redstoneConnected || prevPowered != redstonePowered) {
			if (!isEffectivelyAutoFire()) {
				autoTarget = null;
				autoAimPoint = null;
			}
			if (editingPlayer != null && level.getServer().getPlayerList().getPlayer(editingPlayer) instanceof ServerPlayer editor) {
				ServerPlayNetworking.send(editor, new TurretRedstonePayload(worldPosition, redstoneConnected, redstonePowered));
			}
		}
	}

	private void refreshRedstone(Level level) {
		redstoneConnected = RedstoneControl.isConnected(level, worldPosition);
		redstonePowered = RedstoneControl.isPowered(level, worldPosition);
		redstoneInitialized = true;
	}

	public void tick(ServerLevel level) {
		if (!redstoneInitialized) {
			refreshRedstone(level);
		}
		long now = level.getGameTime();
		boolean occupied = seat != null && !seat.isRemoved() && seat.isVehicle()
				&& seat.getFirstPassenger() instanceof ServerPlayer player && player.isAlive();
		boolean firingNow;
		if (!occupied) {
			if (seat != null) {
				if (!seat.isRemoved()) {
					seat.discard();
				}
				seat = null;
			}
			inputFiring = false;
			firingNow = updateAutoFire(level, now);
		} else {
			autoTarget = null;
			autoAimPoint = null;
			yaw = Mth.wrapDegrees(Mth.approachDegrees(yaw, targetYaw, GdfGeometry.MAX_YAW_RATE));
			pitch = GdfGeometry.clampPitch(Mth.approach(pitch, targetPitch, GdfGeometry.MAX_PITCH_RATE));
			firingNow = inputFiring;
		}

		boolean firedThisTick = false;
		if (firingNow) {
			roundsDue = Math.min(2.0, roundsDue + GdfGeometry.ROUNDS_PER_TICK);
			while (roundsDue >= 1.0) {
				roundsDue -= 1.0;
				fireRound(level, occupied);
				firedThisTick = true;
			}
		} else {
			roundsDue = 0;
		}

		// 即使无人操作，也继续结算已在飞行中的炮弹。
		if (!shells.isEmpty()) {
			tickShells(level);
		}

		TurretPose current = new TurretPose(yaw, pitch);
		if (!firedThisTick && (firingNow != wasFiring || (now >= nextSync && !current.equals(syncedPose)))) {
			syncedPose = current;
			nextSync = now + SYNC_INTERVAL;
			new GdfStatePayload(worldPosition, yaw, pitch, (byte) 0, firingNow, false, 0, 0, 0).sendToTracking(this);
		}
		wasFiring = firingNow;
	}

	private boolean updateAutoFire(ServerLevel level, long now) {
		// 红石仅控制无人自动射击，连接红石时由信号实时驱动。
		if (!isEffectivelyAutoFire()) {
			autoTarget = null;
			autoAimPoint = null;
			return false;
		}
		boolean searched = now >= nextSearch
				|| (autoTarget != null && !canTargetMounted(level, autoTarget));
		if (searched) {
			autoTarget = nearestVisibleMounted(level);
			nextSearch = now + SEARCH_INTERVAL;
		}
		if (autoTarget == null) {
			autoAimPoint = null;
			return false;
		}

		Vec3 visiblePoint = findVisibleAimPointMounted(level, autoTarget);
		if (visiblePoint == null) {
			autoTarget = null;
			autoAimPoint = null;
			nextSearch = now + 1;
			return false;
		}

		// MC 地面生物站立时 deltaMovement.y 恒约 -0.0784（重力），若不剔除会导致远程提前打地。
		Vec3 velocity = autoTarget.getDeltaMovement();
		double vy = autoTarget.onGround() ? 0.0 : velocity.y;
		double travelTicks = Math.min(12.0, pivot.distanceTo(visiblePoint) / SHELL_SPEED);
		Vec3 leadOffset = new Vec3(velocity.x, vy, velocity.z).scale(travelTicks);
		Vec3 aimPos = visiblePoint.add(leadOffset);
		if (leadOffset.lengthSqr() > 1.0E-4
				&& TurretTargeting.traceBlocks(level, pivot, aimPos, worldPosition) != null) {
			aimPos = visiblePoint;
		}
		autoAimPoint = aimPos;

		float[] local = MountFrame.worldDirToLocal(mount, aimPos.subtract(pivot), yaw);
		targetYaw = local[0];
		targetPitch = GdfGeometry.clampPitch(local[1]);
		yaw = Mth.wrapDegrees(Mth.approachDegrees(yaw, targetYaw, GdfGeometry.MAX_YAW_RATE));
		pitch = GdfGeometry.clampPitch(Mth.approach(pitch, targetPitch, GdfGeometry.MAX_PITCH_RATE));

		return Math.abs(Mth.wrapDegrees(targetYaw - yaw)) <= AUTO_ALIGN_TOLERANCE
				&& Math.abs(targetPitch - pitch) <= AUTO_ALIGN_TOLERANCE;
	}

	private boolean canTargetMounted(ServerLevel level, Mob mob) {
		if (!TurretTargeting.isHostile(level, mob)) {
			return false;
		}
		Vec3 delta = mob.getBoundingBox().getCenter().subtract(pivot);
		if (delta.lengthSqr() > config.range() * (double) config.range()) {
			return false;
		}
		float[] local = MountFrame.worldDirToLocal(mount, delta, yaw);
		return local[1] >= GdfGeometry.MIN_PITCH && local[1] <= GdfGeometry.MAX_PITCH;
	}

	private @Nullable Mob nearestVisibleMounted(ServerLevel level) {
		var candidates = level.getEntitiesOfClass(Mob.class, new AABB(pivot, pivot).inflate(config.range()),
				mob -> canTargetMounted(level, mob));
		candidates.sort(java.util.Comparator.comparingDouble(mob -> pivot.distanceToSqr(mob.getBoundingBox().getCenter())));
		for (Mob candidate : candidates) {
			if (findVisibleAimPointMounted(level, candidate) != null) {
				return candidate;
			}
		}
		return null;
	}

	private @Nullable Vec3 findVisibleAimPointMounted(ServerLevel level, Mob target) {
		if (mount == Direction.UP) {
			return TurretTargeting.findVisibleAimPoint(level, worldPosition, pivot, target,
					GdfGeometry.MIN_PITCH, GdfGeometry.MAX_PITCH);
		}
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
			float[] local = MountFrame.worldDirToLocal(mount, point.subtract(pivot), yaw);
			if (local[1] < GdfGeometry.MIN_PITCH || local[1] > GdfGeometry.MAX_PITCH) {
				continue;
			}
			if (TurretTargeting.traceBlocks(level, pivot, point, worldPosition) == null) {
				return point;
			}
		}
		return null;
	}

	private void fireRound(ServerLevel level, boolean manual) {
		int barrel = nextBarrel;
		nextBarrel = 1 - nextBarrel;
		Vec3 muzzle = GdfGeometry.muzzle(worldPosition, mount, yaw, pitch, barrel);
		Vec3 dir;
		Vec3 tracerEnd;
		if (manual) {
			Vec3 lookDir = MountFrame.aimDirection(mount, yaw, pitch);
			Vec3 eye = GdfGeometry.eyePosition(worldPosition, mount, yaw);
			Vec3 maxPoint = eye.add(lookDir.scale(config.range()));
			var blockHit = TurretTargeting.traceBlocks(level, eye, maxPoint, worldPosition);
			double convergeDist = blockHit != null ? Math.max(5.0, eye.distanceTo(blockHit.getLocation())) : Math.min(config.range(), 48.0);
			Vec3 aimPoint = eye.add(lookDir.scale(convergeDist));
			dir = aimPoint.subtract(muzzle).normalize();
			tracerEnd = blockHit != null && blockHit.getLocation().distanceToSqr(muzzle) > 4.0
					? blockHit.getLocation()
					: muzzle.add(dir.scale(Math.min(config.range(), 48)));
		} else {
			Vec3 aimPoint = autoAimPoint != null ? autoAimPoint
					: pivot.add(MountFrame.aimDirection(mount, yaw, pitch).scale(Math.min(config.range(), 32.0)));
			double dist = Math.min(config.range(), muzzle.distanceTo(aimPoint));
			dir = aimPoint.subtract(muzzle).normalize();
			var blockHit = TurretTargeting.traceBlocks(level, muzzle, muzzle.add(dir.scale(config.range())), worldPosition);
			tracerEnd = blockHit != null && blockHit.getLocation().distanceToSqr(muzzle) > 4.0
					&& blockHit.getLocation().distanceToSqr(muzzle) < dist * dist
					? blockHit.getLocation()
					: muzzle.add(dir.scale(Math.max(1.0, dist)));
		}
		Vec3 vel = dir.scale(SHELL_SPEED);
		shells.add(new ActiveShell(muzzle, vel, config.range(), config,
				manual && seat != null ? seat.getFirstPassenger() : null, 0));
		syncedPose = new TurretPose(yaw, pitch);
		nextSync = level.getGameTime() + SYNC_INTERVAL;
		new GdfStatePayload(worldPosition, yaw, pitch, (byte) barrel, true, true,
				(float) tracerEnd.x, (float) tracerEnd.y, (float) tracerEnd.z).sendToTracking(this);
	}

	private void tickShells(ServerLevel level) {
		var iterator = shells.iterator();
		while (iterator.hasNext()) {
			ActiveShell shell = iterator.next();
			shell.age++;
			if (shell.age > MAX_SHELL_AGE || shell.remaining <= 0) {
				iterator.remove();
				continue;
			}
			Vec3 start = shell.pos;
			double step = Math.min(shell.remaining, shell.vel.length());
			Vec3 end = start.add(shell.vel.normalize().scale(step));
			BlockPos blockAt = BlockPos.containing(end);
			if (!level.isPositionEntityTicking(blockAt) || !level.getWorldBorder().isWithinBounds(blockAt)) {
				iterator.remove();
				continue;
			}

			var blockHit = TurretTargeting.traceBlocks(level, start, end, worldPosition);
			if (blockHit != null && blockHit.getType() == HitResult.Type.MISS) {
				iterator.remove();
				continue;
			}
			Vec3 stop = blockHit == null ? end : blockHit.getLocation();
			Entity hitEntity = null;
			double closest = start.distanceToSqr(stop);
			for (Entity entity : level.getEntities((Entity) null, new AABB(start, stop).inflate(0.1),
					e -> e.isAlive() && !e.isSpectator() && !(e instanceof GdfSeatEntity)
							&& e != shell.operator && (e instanceof LivingEntity || e.canBeHitByProjectile()))) {
				var box = entity.getBoundingBox().inflate(0.08);
				Vec3 point = box.contains(start) ? start : box.clip(start, stop).orElse(null);
				if (point != null && start.distanceToSqr(point) <= closest) {
					hitEntity = entity;
					stop = point;
					closest = start.distanceToSqr(point);
				}
			}

			if (hitEntity != null || blockHit != null) {
				detonateShell(level, stop.subtract(shell.vel.normalize().scale(0.05)), hitEntity, shell.shot, shell.operator);
				iterator.remove();
				continue;
			}

			shell.pos = end;
			if (SHELL_GRAVITY != 0.0) {
				shell.vel = shell.vel.add(0, -SHELL_GRAVITY, 0);
			}
			shell.remaining -= step;
		}
	}

	private void detonateShell(ServerLevel level, Vec3 center, @Nullable Entity direct, GdfConfig shot,
			@Nullable Entity operator) {
		var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(AUTOCANNON);
		DamageSource source = new DamageSource(type, operator, operator);

		if (direct instanceof LivingEntity living && canDamage(level, living, shot, operator)) {
			living.hurtServer(level, source, shot.damage());
		}

		double radius = shot.splashRadiusBlocks();
		if (radius > 0) {
			float splashMax = Math.max(1.0F, shot.damage() * 0.5F);
			for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class,
					new AABB(center, center).inflate(radius),
					e -> e != direct && e.isAlive() && !e.isSpectator() && canDamage(level, e, shot, operator))) {
				var box = living.getBoundingBox();
				double dist = Math.sqrt(box.distanceToSqr(center));
				if (dist >= radius || TurretTargeting.traceBlocks(level, center, box.getCenter(), null) != null) {
					continue;
				}
				float dmg = dist < 0.05 ? splashMax : (float) (splashMax * (1.0 - dist / radius));
				living.hurtServer(level, source, dmg);
			}
			if (shot.destroyTerrain() && shot.blastRadius() > 0) {
				Cannon.breakTerrain(level, center, Math.max(1, (int) Math.round(radius)));
			}
		}

		level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.SMOKE, center.x, center.y, center.z, 3, 0.12, 0.12, 0.12, 0.04);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 4, 0.08, 0.08, 0.08, 0.12);
	}

	private static boolean canDamage(ServerLevel level, LivingEntity entity, GdfConfig shot, @Nullable Entity operator) {
		if (entity == operator) {
			return false;
		}
		if (entity instanceof Player) {
			return shot.friendlyFire();
		}
		if (entity instanceof Mob mob && TurretTargeting.isHostile(level, mob)) {
			return true;
		}
		return shot.friendlyFire();
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = super.getUpdateTag(registries);
		tag.putFloat("yaw", yaw);
		tag.putFloat("pitch", pitch);
		return tag;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		config.save(output.child("config"));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		config = input.child("config").map(GdfConfig::load).orElse(GdfConfig.DEFAULT);
		yaw = targetYaw = input.getFloatOr("yaw", yaw);
		pitch = targetPitch = GdfGeometry.clampPitch(input.getFloatOr("pitch", 0));
		previousPose = syncedPose = new TurretPose(yaw, pitch);
	}

	public void receiveState(GdfStatePayload state, long now) {
		TurretPose next = new TurretPose(state.yaw(), state.pitch());
		previousPose = state.fired() ? next : renderPose(now, 0);
		syncedPose = next;
		yaw = state.yaw();
		pitch = state.pitch();
		poseTick = now;
		clientFiring = state.firing();
		if (state.fired()) {
			if (state.barrel() == 0) {
				leftShotTick = now;
			} else {
				rightShotTick = now;
			}
			Vec3 muzzle = GdfGeometry.muzzle(worldPosition, mount, state.yaw(), state.pitch(), state.barrel());
			Vec3 delta = new Vec3(state.endX(), state.endY(), state.endZ()).subtract(muzzle);
			double dist = delta.length();
			if (dist > 0.5) {
				clientTracers.removeIf(t -> now - t.birthTick > 24 || (now - t.birthTick) * SHELL_SPEED > t.totalDist + 4.5);
				while (clientTracers.size() >= MAX_CLIENT_TRACERS) {
					clientTracers.removeFirst();
				}
				clientTracers.add(new Tracer(muzzle, delta.scale(1.0 / dist), dist, now));
			}
		}
	}

	public List<Tracer> snapshotTracers(long now, float partialTick) {
		clientTracers.removeIf(t -> now - t.birthTick > 24 || (now - t.birthTick + partialTick) * SHELL_SPEED > t.totalDist + 4.5);
		return clientTracers.isEmpty() ? List.of() : List.copyOf(clientTracers);
	}

	public TurretPose renderPose(long now, float partialTick) {
		float elapsed = Math.max(0, now - poseTick + partialTick);
		return previousPose.interpolate(syncedPose, elapsed / SYNC_INTERVAL);
	}

	public long leftShotTick() {
		return leftShotTick;
	}

	public long rightShotTick() {
		return rightShotTick;
	}

	@Override
	public void setRemoved() {
		editSession = null;
		editingPlayer = null;
		autoTarget = null;
		autoAimPoint = null;
		inputFiring = false;
		wasFiring = false;
		clientFiring = false;
		clientTracers.clear();
		shells.clear();
		if (seat != null) {
			if (!seat.isRemoved()) {
				seat.discard();
			}
			seat = null;
		}
		super.setRemoved();
	}

	private static final class ActiveShell {
		Vec3 pos;
		Vec3 vel;
		double remaining;
		final GdfConfig shot;
		final @Nullable Entity operator;
		int age;

		ActiveShell(Vec3 pos, Vec3 vel, double remaining, GdfConfig shot, @Nullable Entity operator, int age) {
			this.pos = pos;
			this.vel = vel;
			this.remaining = remaining;
			this.shot = shot;
			this.operator = operator;
			this.age = age;
		}
	}
}
