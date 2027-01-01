package site.makedream.creativeturrets.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import site.makedream.creativeturrets.entity.CannonShell;

import java.util.List;

public final class RocketRenderer extends EntityRenderer<CannonShell, RocketRenderer.State> {
	static final ExtraModelKey<List<BlockStateModelPart>> MODEL = ExtraModelKey.create();

	public RocketRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static final class State extends EntityRenderState {
		float yaw, pitch;
		List<BlockStateModelPart> parts;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(CannonShell entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		var motion = entity.getDeltaMovement();
		state.yaw = (float) Math.atan2(-motion.x, -motion.z);
		state.pitch = (float) Math.atan2(motion.y, motion.horizontalDistance());
		state.parts = Minecraft.getInstance().getModelManager().getModel(MODEL);
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.mulPose(Axis.YP.rotation(state.yaw));
		stack.mulPose(Axis.XP.rotation(state.pitch));
		stack.scale(0.8F, 0.8F, 0.8F);
		stack.translate(-0.5, -0.5, -0.5);
		collector.submitBlockModel(stack, Sheets.cutoutBlockItemSheet(), state.parts, BlockModelRenderState.EMPTY_TINTS,
				state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		stack.popPose();
	}
}
