package site.makedream.creativeturrets.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.TrailParticleOption;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.client.audio.GdfAudioController;
import site.makedream.creativeturrets.client.hud.GdfHud;
import site.makedream.creativeturrets.client.renderer.GdfRenderer;
import site.makedream.creativeturrets.client.renderer.RocketRenderer;
import site.makedream.creativeturrets.client.renderer.TurretRenderer;
import site.makedream.creativeturrets.client.screen.GdfConfigScreen;
import site.makedream.creativeturrets.client.screen.TurretConfigScreen;
import site.makedream.creativeturrets.entity.GdfSeatEntity;
import site.makedream.creativeturrets.network.GdfConfigPayload;
import site.makedream.creativeturrets.network.GdfInputPayload;
import site.makedream.creativeturrets.network.GdfStatePayload;
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.network.TurretRedstonePayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.registry.ModEntities;
import site.makedream.creativeturrets.turret.control.GdfGeometry;
import site.makedream.creativeturrets.turret.control.MountFrame;
import site.makedream.creativeturrets.turret.control.TurretPose;

public class CreativeTurretsClient implements ClientModInitializer {
	private static final DustParticleOptions BRASS_CASING = new DustParticleOptions(0xD8B448, 0.45F);
	private boolean lastSentFiring;
	private float lastSentYaw;
	private float lastSentPitch;

	@Override
	public void onInitializeClient() {
		TurretRenderer.registerModels();
		GdfRenderer.registerModels();
		EntityRenderers.register(ModEntities.SHELL, context -> new ThrownItemRenderer<>(context, 1.25F, true));
		EntityRenderers.register(ModEntities.ROCKET, RocketRenderer::new);
		EntityRenderers.register(ModEntities.GDF_SEAT, NoopRenderer::new);
		BlockEntityRenderers.register(ModBlocks.TURRET_ENTITY, context -> new TurretRenderer());
		BlockEntityRenderers.register(ModBlocks.GDF_ENTITY, context -> new GdfRenderer());

		ClientPlayNetworking.registerGlobalReceiver(TurretConfigPayload.TYPE, (payload, context) -> {
			var client = context.client();
			if (client.level != null && client.level.isLoaded(payload.pos())
					&& client.level.getBlockEntity(payload.pos()) instanceof TurretBlockEntity) {
				client.gui.setScreen(new TurretConfigScreen(payload));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TurretRedstonePayload.TYPE, (payload, context) -> {
			var screen = context.client().gui.screen();
			if (screen instanceof TurretConfigScreen turretScreen) {
				turretScreen.updateRedstone(payload.pos(), payload.connected(), payload.powered());
			} else if (screen instanceof GdfConfigScreen gdfScreen) {
				gdfScreen.updateRedstone(payload.pos(), payload.connected(), payload.powered());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TurretMotionPayload.TYPE, (motion, context) -> {
			var level = context.client().level;
			if (level != null && level.isLoaded(motion.pos())
					&& level.getBlockEntity(motion.pos()) instanceof TurretBlockEntity turret) {
				turret.receiveMotion(motion, level.getGameTime());
				if (motion.effect() == TurretMotionPayload.FLAME) {
					flames(level, turret.mount(), motion);
				}
			}
		});

		ClientPlayNetworking.registerGlobalReceiver(GdfConfigPayload.TYPE, (payload, context) -> {
			var client = context.client();
			if (client.level != null && client.level.isLoaded(payload.pos())
					&& client.level.getBlockEntity(payload.pos()) instanceof GdfBlockEntity) {
				client.gui.setScreen(new GdfConfigScreen(payload));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(GdfStatePayload.TYPE, (state, context) -> {
			var client = context.client();
			var level = client.level;
			if (level != null && level.isLoaded(state.pos())
					&& level.getBlockEntity(state.pos()) instanceof GdfBlockEntity gdf) {
				long now = level.getGameTime();
				gdf.receiveState(state, now);
				GdfAudioController.onState(state.pos(), state.firing(), now);
				if (state.fired()) {
					spawnGdfShotEffects(client, level, gdf.mount(), state);
				}
			}
		});

		// 乘坐 GDF-007 时拦截左键挖掘/挥拳，避免按住开火误拆炮塔或前方方块。
		ClientPreAttackCallback.EVENT.register((client, player, clickCount) ->
				player.getVehicle() instanceof GdfSeatEntity);

		// 乘坐时替换为防空光学准星。
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, vanilla ->
				(graphics, deltaTracker) -> {
					Minecraft client = Minecraft.getInstance();
					if (GdfHud.isOperating(client)) {
						GdfHud.render(graphics, deltaTracker);
					} else {
						vanilla.extractRenderState(graphics, deltaTracker);
					}
				});

		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> GdfAudioController.stopAll());

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null || client.level == null) {
				lastSentFiring = false;
				return;
			}
			if (!(client.player.getVehicle() instanceof GdfSeatEntity seat)) {
				lastSentFiring = false;
				return;
			}
			Direction mount = client.level.getBlockEntity(seat.turretPos()) instanceof GdfBlockEntity gdf
					? gdf.mount() : Direction.UP;
			// 地面正装时直接钳制玩家俯仰；吊装/侧装保持正常世界视角，由服务端换算至局部限位。
			float pitch = client.player.getXRot();
			if (mount == Direction.UP) {
				float clamped = GdfGeometry.clampPitch(pitch);
				if (clamped != pitch) {
					client.player.setXRot(clamped);
					pitch = clamped;
				}
			}
			float yaw = Mth.wrapDegrees(client.player.getYRot());
			boolean firing = client.gui.screen() == null && client.options.keyAttack.isDown();
			if (firing || firing != lastSentFiring
					|| Math.abs(Mth.wrapDegrees(yaw - lastSentYaw)) > 0.25F
					|| Math.abs(pitch - lastSentPitch) > 0.25F) {
				ClientPlayNetworking.send(new GdfInputPayload(seat.turretPos(), yaw, pitch, firing));
				lastSentFiring = firing;
				lastSentYaw = yaw;
				lastSentPitch = pitch;
			}
		});
	}

	private static void spawnGdfShotEffects(Minecraft client, ClientLevel level, Direction mount, GdfStatePayload state) {
		Vec3 muzzle = GdfGeometry.muzzle(state.pos(), mount, state.yaw(), state.pitch(), state.barrel());
		Vec3 end = new Vec3(state.endX(), state.endY(), state.endZ());
		var random = level.getRandom();

		// 3D 曳光弹迹已在 GdfRenderer 绘制，此处叠加一层短促橙色尾迹与炮口硝烟增强层次。
		level.addParticle(new TrailParticleOption(end, 0xFF7B1A, 4),
				muzzle.x, muzzle.y, muzzle.z, 0, 0, 0);
		Vec3 dir = MountFrame.aimDirection(mount, state.yaw(), state.pitch());
		level.addParticle(ParticleTypes.SMOKE,
				muzzle.x, muzzle.y, muzzle.z,
				dir.x * 0.18 + random.nextGaussian() * 0.02,
				dir.y * 0.18 + 0.03,
				dir.z * 0.18 + random.nextGaussian() * 0.02);

		// 侧面抛出黄铜色弹壳粒子（按安装面方向转换）。
		Vec3 breech = GdfGeometry.breechSide(state.pos(), mount, state.yaw(), state.pitch(), state.barrel());
		float sideSign = state.barrel() == 0 ? -1.0F : 1.0F;
		float rightRad = (float) Math.toRadians(state.yaw() + 90.0F);
		Vec3 ejectDir = MountFrame.localDirToWorld(mount,
				new Vec3(-Math.sin(rightRad) * sideSign * 0.14, 0.16 + random.nextDouble() * 0.06, Math.cos(rightRad) * sideSign * 0.14));
		level.addParticle(BRASS_CASING, breech.x, breech.y, breech.z, ejectDir.x, ejectDir.y, ejectDir.z);

		// 仅对本机操作员施加克制的后坐视角微抖动。
		if (client.player != null && client.player.getVehicle() instanceof GdfSeatEntity seat
				&& seat.turretPos().equals(state.pos())) {
			float kickPitch = -0.18F - random.nextFloat() * 0.14F;
			float kickYaw = (state.barrel() == 0 ? -0.10F : 0.10F) + (random.nextFloat() - 0.5F) * 0.08F;
			float nextPitch = client.player.getXRot() + kickPitch;
			client.player.setXRot(mount == Direction.UP ? GdfGeometry.clampPitch(nextPitch) : Mth.clamp(nextPitch, -90, 90));
			client.player.setYRot(client.player.getYRot() + kickYaw);
		}
	}

	private static void flames(ClientLevel level, Direction mount, TurretMotionPayload shot) {
		var pivot = TurretPose.pivot(shot.pos(), mount);
		var muzzle = new TurretPose(shot.yaw(), shot.pitch()).muzzle(pivot, mount);
		var axis = muzzle.subtract(pivot).normalize();
		var random = level.getRandom();
		int count = (int) Math.ceil(shot.length() * 7);
		for (int i = 0; i < count; i++) {
			double distance = (i + random.nextDouble()) * shot.length() / count;
			double spread = distance * (i % 2 == 0 ? 0.035 : 0.12);
			var point = muzzle.add(axis.scale(distance)).add(random.nextGaussian() * spread,
					random.nextGaussian() * spread, random.nextGaussian() * spread);
			var v = axis.scale(0.08 + random.nextDouble() * 0.1);
			level.addParticle(i % 12 == 11 ? ParticleTypes.SMOKE : ParticleTypes.FLAME,
					point.x, point.y, point.z, v.x, v.y, v.z);
		}
	}
}
