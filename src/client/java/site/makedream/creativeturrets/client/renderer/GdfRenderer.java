package site.makedream.creativeturrets.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.entity.GdfSeatEntity;
import site.makedream.creativeturrets.turret.control.GdfGeometry;
import site.makedream.creativeturrets.turret.control.MountFrame;
import site.makedream.creativeturrets.turret.control.TurretPose;

import java.util.List;

public final class GdfRenderer implements BlockEntityRenderer<GdfBlockEntity, GdfRenderer.State> {
	private static final ExtraModelKey<List<BlockStateModelPart>> BODY = ExtraModelKey.create();
	private static final ExtraModelKey<List<BlockStateModelPart>> BARREL_LEFT = ExtraModelKey.create();
	private static final ExtraModelKey<List<BlockStateModelPart>> BARREL_RIGHT = ExtraModelKey.create();
	private static final ExtraModelKey<List<BlockStateModelPart>> FLASH = ExtraModelKey.create();
	private static final ExtraModelKey<List<BlockStateModelPart>> TRACER = ExtraModelKey.create();
	// 炮管模型沿 Z 轴在 [-16, 32] 内制作，平移 -20/16 后使炮口 (-16) 精确对齐 BARREL_LENGTH = 44/16。
	private static final double BARREL_SHIFT_Z = -20.0 / 16.0;
	private static final int FULL_BRIGHT = 0x00F000F0;
	private static final double TRACER_LENGTH = 4.2;

	public static void registerModels() {
		ModelLoadingPlugin.register(context -> {
			context.addModel(BODY, part("gdf007_body"));
			context.addModel(BARREL_LEFT, part("gdf007_barrel_left"));
			context.addModel(BARREL_RIGHT, part("gdf007_barrel_right"));
			context.addModel(FLASH, part("gdf007_flash"));
			context.addModel(TRACER, part("gdf007_tracer"));
		});
	}

	private static SimpleUnbakedExtraModel<List<BlockStateModelPart>> part(String name) {
		var id = CreativeTurrets.id("block/" + name);
		return new SimpleUnbakedExtraModel<>(id, (model, baker) -> List.of(new Variant(id).bake(baker)));
	}

	public static final class State extends BlockEntityRenderState {
		Direction mount;
		TurretPose pose;
		float leftRecoil;
		float rightRecoil;
		float leftFlash;
		float rightFlash;
		float flashRoll;
		boolean hideBody;
		BlockPos blockPos;
		long nowTick;
		float partialTick;
		List<GdfBlockEntity.Tracer> tracers;
		List<BlockStateModelPart> body;
		List<BlockStateModelPart> barrelLeft;
		List<BlockStateModelPart> barrelRight;
		List<BlockStateModelPart> flash;
		List<BlockStateModelPart> tracer;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public boolean shouldRenderOffScreen() {
		// 炮管伸出中心方块 2.75 格，避免抬头或侧看时被视锥裁剪。
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}

	@Override
	public void extractRenderState(GdfBlockEntity gdf, State state, float partialTick, Vec3 camera,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(gdf, state, partialTick, camera, breaking);
		var models = Minecraft.getInstance().getModelManager();
		state.body = models.getModel(BODY);
		state.barrelLeft = models.getModel(BARREL_LEFT);
		state.barrelRight = models.getModel(BARREL_RIGHT);
		state.flash = models.getModel(FLASH);
		state.tracer = models.getModel(TRACER);
		state.blockPos = gdf.getBlockPos();
		state.mount = gdf.mount();

		// 本机第一人称操作该炮塔时隐藏挡住视线的炮身与瞄具箱，保留双联炮管在视野两侧开火后坐。
		var client = Minecraft.getInstance();
		state.hideBody = client.options.getCameraType().isFirstPerson()
				&& client.player != null
				&& client.player.getVehicle() instanceof GdfSeatEntity seat
				&& seat.turretPos().equals(gdf.getBlockPos());

		long now = gdf.getLevel().getGameTime();
		state.nowTick = now;
		state.partialTick = partialTick;
		state.tracers = gdf.snapshotTracers(now, partialTick);
		state.pose = gdf.renderPose(now, partialTick);

		float leftAge = now - gdf.leftShotTick() + partialTick;
		float rightAge = now - gdf.rightShotTick() + partialTick;
		state.leftRecoil = recoilOffset(leftAge);
		state.rightRecoil = recoilOffset(rightAge);
		state.leftFlash = flashScale(leftAge);
		state.rightFlash = flashScale(rightAge);
		state.flashRoll = ((now * 53L) % 360L);
	}

	private static float recoilOffset(float age) {
		if (age < 0 || age >= 2.2F) {
			return 0.0F;
		}
		float factor = age < 0.6F ? age / 0.6F : Math.max(0.0F, (2.2F - age) / 1.6F);
		return factor * (3.2F / 16.0F);
	}

	private static float flashScale(float age) {
		if (age < 0 || age >= 1.35F) {
			return 0.0F;
		}
		return 1.05F + (1.35F - age) * 0.65F;
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.translate(0.5, 0.5, 0.5);
		stack.mulPose(MountFrame.rotation(state.mount));
		stack.translate(0, GdfGeometry.PIVOT_Y - 0.5, 0);
		stack.mulPose(Axis.YP.rotationDegrees(180 - state.pose.yaw()));

		if (!state.hideBody) {
			stack.pushPose();
			stack.translate(-0.5, -GdfGeometry.PIVOT_Y, -0.5);
			submitPart(state.body, state, stack, collector, state.lightCoords);
			stack.popPose();
		}

		stack.mulPose(Axis.XP.rotationDegrees(-state.pose.pitch()));

		// 左管独立后坐与炮口焰。
		stack.pushPose();
		stack.translate(-0.5, -GdfGeometry.PIVOT_Y, -0.5 + BARREL_SHIFT_Z + state.leftRecoil);
		submitPart(state.barrelLeft, state, stack, collector, state.lightCoords);
		stack.popPose();
		if (state.leftFlash > 0) {
			submitFlash(state, stack, collector, -GdfGeometry.BARREL_OFFSET_X, state.leftFlash, state.flashRoll);
		}

		// 右管独立后坐与炮口焰。
		stack.pushPose();
		stack.translate(-0.5, -GdfGeometry.PIVOT_Y, -0.5 + BARREL_SHIFT_Z + state.rightRecoil);
		submitPart(state.barrelRight, state, stack, collector, state.lightCoords);
		stack.popPose();
		if (state.rightFlash > 0) {
			submitFlash(state, stack, collector, GdfGeometry.BARREL_OFFSET_X, state.rightFlash, state.flashRoll + 45.0F);
		}

		stack.popPose();

		// 全亮 3D 曳光弹迹（橙色尾焰 + 亮黄弹体 + 白热弹尖），昼夜均可清晰辨识高速火链。
		if (!state.tracers.isEmpty()) {
			submitTracers(state, stack, collector);
		}
	}

	private static void submitTracers(State state, PoseStack stack, SubmitNodeCollector collector) {
		double ox = state.blockPos.getX();
		double oy = state.blockPos.getY();
		double oz = state.blockPos.getZ();
		for (GdfBlockEntity.Tracer tracer : state.tracers) {
			double ageTicks = state.nowTick - tracer.birthTick() + state.partialTick;
			if (ageTicks < 0) {
				continue;
			}
			double head = Math.min(tracer.totalDist(), ageTicks * GdfBlockEntity.SHELL_SPEED);
			double tail = Math.max(0.0, head - TRACER_LENGTH);
			double len = head - tail;
			if (len <= 0.15) {
				continue;
			}
			Vec3 dir = tracer.dir();
			Vec3 tailWorld = tracer.start().add(dir.scale(tail));
			float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance()));
			stack.pushPose();
			stack.translate(tailWorld.x - ox, tailWorld.y - oy, tailWorld.z - oz);
			stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
			stack.mulPose(Axis.XP.rotationDegrees(-pitch));
			// 远距离略微加粗，确保高空和远处射击依然醒目。
			float width = 1.0F + (float) Math.min(0.6, head / 80.0);
			stack.scale(width, width, (float) len);
			stack.translate(-0.5, -0.5, -1.0);
			submitPart(state.tracer, state, stack, collector, FULL_BRIGHT);
			stack.popPose();
		}
	}

	private static void submitFlash(State state, PoseStack stack, SubmitNodeCollector collector,
			double offsetX, float scale, float roll) {
		stack.pushPose();
		stack.translate(offsetX, 0, -GdfGeometry.BARREL_LENGTH - 0.16);
		stack.mulPose(Axis.ZP.rotationDegrees(roll));
		stack.scale(scale, scale, scale * 1.4F);
		stack.translate(-0.5, -0.5, -0.5);
		submitPart(state.flash, state, stack, collector, FULL_BRIGHT);
		stack.popPose();
	}

	private static void submitPart(List<BlockStateModelPart> parts, State state, PoseStack stack,
			SubmitNodeCollector collector, int light) {
		collector.submitBlockModel(stack, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS,
				light, OverlayTexture.NO_OVERLAY, 0);
		if (state.breakProgress != null && light != FULL_BRIGHT) {
			collector.submitBreakingBlockModel(stack, parts, state.breakProgress.progress());
		}
	}
}
