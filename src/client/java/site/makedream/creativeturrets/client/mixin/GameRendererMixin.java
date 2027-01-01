package site.makedream.creativeturrets.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.makedream.creativeturrets.client.hud.GdfHud;

/**
 * 乘坐 GDF-007 第一人称瞄准时隐藏右下角原版手部/物品。
 * MC 26.2 与 Fabric API 无公开事件可取消 renderItemInHand，故使用最小客户端 Mixin。
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void creativeturrets$hideHandOnGdf(CameraRenderState cameraState, float deltaPartialTick,
			Matrix4fc modelViewMatrix, CallbackInfo ci) {
		if (GdfHud.isOperating(minecraft)) {
			ci.cancel();
		}
	}
}
