package site.makedream.creativeturrets.blockentity;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.block.TurretBlock;
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.network.TurretRedstonePayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.attack.TurretAttacks;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;
import site.makedream.creativeturrets.turret.control.RedstoneControl;
import site.makedream.creativeturrets.turret.control.TurretAim;
import site.makedream.creativeturrets.turret.control.TurretPose;
import site.makedream.creativeturrets.turret.targeting.TurretTargeting;

import java.util.UUID;

public final class TurretBlockEntity extends BlockEntity {
	private static final int SEARCH_INTERVAL = 5;
	private static final int SYNC_INTERVAL = 2;

	private final Direction mount;
	private final Vec3 origin;
	private final TurretAim aim;
	private TurretConfig config = TurretConfig.DEFAULT;
	private boolean redstoneConnected;
	private boolean redstonePowered;
	private boolean redstoneInitialized;
	private @Nullable UUID editSession;
	private @Nullable UUID editingPlayer;
	private @Nullable Mob target;
	private long nextSearch;
	private long lastShot = -AttackMode.MACHINE_GUN.interval.max();
	private long nextSync;
	private TurretPose syncedPose;
	private TurretPose previousPose;
	private long poseTick;
	private long shotTick = -1;
	private @Nullable TurretMotionPayload lastEffect;

	public TurretBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.TURRET_ENTITY, pos, state);
		mount = state.getValue(TurretBlock.MOUNT);
		origin = TurretPose.pivot(pos, mount);
		aim = new TurretAim(state.getValue(TurretBlock.FACING).toYRot());
		previousPose = syncedPose = aim.pose();
	}

	public Direction mount() {
		return mount;
	}

	public Vec3 pivot() {
		return origin;
	}

	public TurretConfig config() {
		return config;
	}

	public boolean isEffectivelyEnabled() {
		return redstoneConnected ? redstonePowered : config.enabled();
	}

	public TurretConfigPayload beginEdit(ServerPlayer editor) {
		if (level != null) {
			refreshRedstone(level);
		}
		// 旧界面不能覆盖新编辑或同位置重新放置的炮塔。
		editSession = UUID.randomUUID();
		editingPlayer = editor.getUUID();
		return new TurretConfigPayload(worldPosition, editSession, config, redstoneConnected, redstonePowered);
	}

	public boolean applyConfig(UUID session, TurretConfig updated) {
		if (!session.equals(editSession) || !updated.isValid()) {
			return false;
		}
		editSession = null;
		editingPlayer = null;
		// 连接红石时开关只读，保留原有手动设定以便断开红石后恢复。
		TurretConfig effective = redstoneConnected
				? new TurretConfig(config.enabled(), updated.mode(), updated.range(), updated.damage(),
						updated.interval(), updated.blastRadius(), updated.destroyTerrain(), updated.ignite())
				: updated;
		if (!effective.equals(config)) {
			config = effective;
			target = null;
			nextSearch = 0;
			setChanged();
		}
		return true;
	}

	public void updateRedstone(ServerLevel level) {
		boolean prevConnected = redstoneConnected;
		boolean prevPowered = redstonePowered;
		refreshRedstone(level);
		if (prevConnected != redstoneConnected || prevPowered != redstonePowered) {
			if (!isEffectivelyEnabled()) {
				target = null;
			}
			if (editingPlayer != null && level.getServer().getPlayerList().getPlayer(editingPlayer) instanceof ServerPlayer editor) {
				ServerPlayNetworking.send(editor, new TurretRedstonePayload(worldPosition, redstoneConnected, redstonePowered));
			}
		}
	}

	private void refreshRedstone(net.minecraft.world.level.Level level) {
		redstoneConnected = RedstoneControl.isConnected(level, worldPosition);
		redstonePowered = RedstoneControl.isPowered(level, worldPosition);
		redstoneInitialized = true;
	}

	public void tick(ServerLevel level) {
		if (!redstoneInitialized) {
			refreshRedstone(level);
		}
		if (!isEffectivelyEnabled()) {
			target = null;
			return;
		}
		long now = level.getGameTime();
		var shot = updateAttack(level, now);
		TurretPose pose = aim.pose();
		if (shot != null || (now >= nextSync && !pose.equals(syncedPose))) {
			syncedPose = pose;
			nextSync = now + SYNC_INTERVAL;
			if (shot == null) {
				shot = new TurretMotionPayload(worldPosition, pose.yaw(), pose.pitch(), TurretMotionPayload.AIM, 0);
			}
			shot.sendToTracking(this);
		}
	}

	private @Nullable TurretMotionPayload updateAttack(ServerLevel level, long now) {
		boolean searched = now >= nextSearch || (target != null && !TurretTargeting.canTarget(level, origin, target, config));
		if (searched) {
			target = TurretTargeting.nearestVisible(level, worldPosition, origin, config);
			nextSearch = now + SEARCH_INTERVAL;
		}
		if (target == null) {
			return null;
		}
		boolean aligned = aim.track(target.getBoundingBox().getCenter().subtract(origin), mount);
		if (!aligned || now - lastShot < config.interval()) {
			return null;
		}

		// 本 tick 刚搜索过的目标已通过相同射线检查。缓存目标必须在射击前重新检查。
		if (!searched && !TurretTargeting.hasClearShot(level, worldPosition, origin, target)) {
			target = null;
			nextSearch = now + 1;
			return null;
		}
		lastShot = now;
		return TurretAttacks.fire(level, this, origin, aim.pose(), target);
	}

	// 区块首次同步时提供当前朝向，不把临时瞄准状态写入存档。
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = super.getUpdateTag(registries);
		tag.putFloat("yaw", aim.pose().yaw());
		tag.putFloat("pitch", aim.pose().pitch());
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
		config = input.child("config").map(TurretConfig::load).orElse(TurretConfig.DEFAULT);
		previousPose = syncedPose = new TurretPose(input.getFloatOr("yaw", aim.pose().yaw()), input.getFloatOr("pitch", 0));
	}

	public void receiveMotion(TurretMotionPayload motion, long now) {
		TurretPose pose = new TurretPose(motion.yaw(), motion.pitch());
		// 开火帧直接对齐射线，避免曳光已经出现时炮管还在追赶。
		previousPose = motion.fired() ? pose : renderPose(now, 0);
		syncedPose = pose;
		poseTick = now;
		if (motion.fired()) {
			shotTick = now;
			lastEffect = motion;
		}
	}

	public TurretPose renderPose(long now, float partialTick) {
		float elapsed = Math.max(0, now - poseTick + partialTick);
		return previousPose.interpolate(syncedPose, elapsed / SYNC_INTERVAL);
	}

	public @Nullable TurretMotionPayload lastEffect() {
		return lastEffect;
	}

	public long shotTick() {
		return shotTick;
	}

	@Override
	public void setRemoved() {
		editSession = null;
		editingPlayer = null;
		target = null;
		super.setRemoved();
	}
}
