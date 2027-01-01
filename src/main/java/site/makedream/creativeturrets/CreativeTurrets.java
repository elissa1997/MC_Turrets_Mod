package site.makedream.creativeturrets;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.network.GdfConfigPayload;
import site.makedream.creativeturrets.network.GdfInputPayload;
import site.makedream.creativeturrets.network.GdfStatePayload;
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.network.TurretRedstonePayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.registry.ModEntities;

public class CreativeTurrets implements ModInitializer {
	public static final String MOD_ID = "creativeturrets";

	@Override
	public void onInitialize() {
		ModBlocks.register();
		ModEntities.register();
		PayloadTypeRegistry.clientboundPlay().register(TurretMotionPayload.TYPE, TurretMotionPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TurretConfigPayload.TYPE, TurretConfigPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TurretConfigPayload.TYPE, TurretConfigPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TurretRedstonePayload.TYPE, TurretRedstonePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TurretConfigPayload.TYPE, (payload, context) -> payload.submit(context.player()));

		PayloadTypeRegistry.clientboundPlay().register(GdfStatePayload.TYPE, GdfStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GdfConfigPayload.TYPE, GdfConfigPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GdfConfigPayload.TYPE, GdfConfigPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GdfInputPayload.TYPE, GdfInputPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GdfConfigPayload.TYPE, (payload, context) -> payload.submit(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(GdfInputPayload.TYPE, (payload, context) -> payload.apply(context.player()));

		// MC 26.2 在潜行且手持物品时会跳过方块交互，改在 UseBlockCallback 中优先拦截并打开配置 GUI。
		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!player.isShiftKeyDown() || !player.isCreative()) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hitResult.getBlockPos();
			BlockState state = world.getBlockState(pos);
			if (!state.is(ModBlocks.TURRET) && !state.is(ModBlocks.GDF007)) {
				return InteractionResult.PASS;
			}
			if (hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.SUCCESS;
			}
			if (player instanceof ServerPlayer editor) {
				if (state.is(ModBlocks.TURRET) && TurretConfigPayload.canEdit(editor, pos)
						&& world.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
					ServerPlayNetworking.send(editor, turret.beginEdit(editor));
				} else if (state.is(ModBlocks.GDF007) && GdfConfigPayload.canEdit(editor, pos)
						&& world.getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
					ServerPlayNetworking.send(editor, gdf.beginEdit(editor));
				}
			}
			return InteractionResult.SUCCESS;
		});
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
