package site.makedream.creativeturrets.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.turret.control.GdfGeometry;

public final class GdfSeatEntity extends Entity {
	private static final EntityDataAccessor<BlockPos> TURRET_POS =
			SynchedEntityData.defineId(GdfSeatEntity.class, EntityDataSerializers.BLOCK_POS);
	private boolean bound;

	public GdfSeatEntity(EntityType<? extends GdfSeatEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		setInvisible(true);
	}

	public void bind(BlockPos pos) {
		bound = true;
		entityData.set(TURRET_POS, pos.immutable());
	}

	public BlockPos turretPos() {
		return entityData.get(TURRET_POS);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(TURRET_POS, BlockPos.ZERO);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel server)) {
			return;
		}
		BlockPos anchor = turretPos();
		if (!bound || !isVehicle() || !server.isLoaded(anchor)
				|| !(server.getBlockEntity(anchor) instanceof GdfBlockEntity gdf) || gdf.isRemoved()) {
			discard();
			return;
		}
		Vec3 seat = GdfGeometry.seatPosition(anchor, gdf.mount(), gdf.yaw());
		setPos(seat);
		if (gdf.mount() == Direction.UP) {
			setYRot(gdf.yaw());
		}
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		return Vec3.ZERO;
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		BlockPos anchor = turretPos();
		if (!(level().getBlockEntity(anchor) instanceof GdfBlockEntity gdf)) {
			return position().add(0, 0.5, 0);
		}
		Direction mount = gdf.mount();
		if (mount == Direction.UP) {
			float yawRad = (float) Math.toRadians(getYRot());
			double backX = Math.sin(yawRad) * 1.45;
			double backZ = -Math.cos(yawRad) * 1.45;
			return Vec3.atLowerCornerWithOffset(anchor, 0.5 + backX, 0.1, 0.5 + backZ);
		}
		if (mount == Direction.DOWN) {
			return new Vec3(anchor.getX() + 0.5, anchor.getY() - 1.8, anchor.getZ() + 0.5);
		}
		return new Vec3(anchor.getX() + 0.5 + mount.getStepX() * 1.35, anchor.getY() - 0.5,
				anchor.getZ() + 0.5 + mount.getStepZ() * 1.35);
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		// 临时座椅不恢复旧状态，区块重载后立即回收。
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
