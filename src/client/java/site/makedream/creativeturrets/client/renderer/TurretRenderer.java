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
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.turret.control.MountFrame;
import site.makedream.creativeturrets.turret.control.TurretPose;

import java.util.List;

public final class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity, TurretRenderer.State> {
	private static final ExtraModelKey<List<BlockStateModelPart>> BODY = ExtraModelKey.create();
	private static final ExtraModelKey<List<BlockStateModelPart>> BARREL = ExtraModelKey.create();

	public static void registerModels() {
		ModelLoadingPlugin.register(context -> {
			context.addModel(BODY, part("turret_body"));
			context.addModel(BARREL, part("turret_barrel"));
			context.addModel(RocketRenderer.MODEL, part("rocket"));
		});
	}

	private static SimpleUnbakedExtraModel<List<BlockStateModelPart>> part(String name) {
		var id = CreativeTurrets.id("block/" + name);
		return new SimpleUnbakedExtraModel<>(id, (model, baker) -> List.of(new Variant(id).bake(baker)));
	}

	public static final class State extends BlockEntityRenderState {
		Direction mount;
		TurretPose pose;
		float recoil;
		float beamLength;
		float beamAge;
		List<BlockStateModelPart> body;
		List<BlockStateModelPart> barrel;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(TurretBlockEntity turret, State state, float partialTick, Vec3 camera,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(turret, state, partialTick, camera, breaking);
		var models = Minecraft.getInstance().getModelManager();
		state.body = models.getModel(BODY);
		state.barrel = models.getModel(BARREL);
		state.mount = turret.mount();
		long now = turret.getLevel().getGameTime();
		state.pose = turret.renderPose(now, partialTick);
		float age = now - turret.shotTick() + partialTick;
		state.recoil = 0;
		state.beamLength = 0;
		var shot = turret.lastEffect();
		if (shot != null && age >= 0 && age < 3) {
			if (shot.effect() == TurretMotionPayload.LASER) {
				state.pose = new TurretPose(shot.yaw(), shot.pitch());
				state.beamAge = age;
				state.beamLength = shot.length();
			} else if (shot.effect() == TurretMotionPayload.RECOIL) {
				state.recoil = (age < 1 ? age : (3 - age) / 2) * (0.75F / 16);
			}
		}
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.translate(0.5, 0.5, 0.5);
		stack.mulPose(MountFrame.rotation(state.mount));
		stack.translate(0, TurretPose.PIVOT_Y - 0.5, 0);
		// Java 方块模型朝北，游戏 yaw 为零时朝南。先水平旋转，再绕局部 X 轴俯仰。
		stack.mulPose(Axis.YP.rotationDegrees(180 - state.pose.yaw()));
		stack.pushPose();
		stack.translate(-0.5, -TurretPose.PIVOT_Y, -0.5);
		submitPart(state.body, state, stack, collector);
		stack.popPose();
		stack.mulPose(Axis.XP.rotationDegrees(-state.pose.pitch()));
		if (state.beamLength > 0) {
			// 将原版信标的局部 +Y 轴对齐到炮口的 -Z 轴。
			stack.pushPose();
			stack.translate(0, 0, -TurretPose.BARREL_LENGTH);
			stack.mulPose(Axis.XP.rotationDegrees(-90));
			stack.scale(1, state.beamLength, 1);
			stack.translate(-0.5, 0, -0.5);
			BeaconRenderer.submitBeaconBeam(stack, collector, BeaconRenderer.BEAM_LOCATION, state.beamLength,
					state.beamAge, 0, 1, 0xFF35EEFF, 0.034F, 0.09F);
			stack.popPose();
		}
		stack.translate(-0.5, -TurretPose.PIVOT_Y, -0.5 + state.recoil);
		submitPart(state.barrel, state, stack, collector);
		stack.popPose();
	}

	private static void submitPart(List<BlockStateModelPart> parts, State state, PoseStack stack, SubmitNodeCollector collector) {
		collector.submitBlockModel(stack, Sheets.cutoutBlockItemSheet(), parts, BlockModelRenderState.EMPTY_TINTS,
				state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		if (state.breakProgress != null) {
			collector.submitBreakingBlockModel(stack, parts, state.breakProgress.progress());
		}
	}
}
