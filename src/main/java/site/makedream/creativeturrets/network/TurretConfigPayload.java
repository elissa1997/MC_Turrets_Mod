package site.makedream.creativeturrets.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.UUID;

public record TurretConfigPayload(BlockPos pos, UUID session, TurretConfig config,
		boolean redstoneConnected, boolean redstonePowered) implements CustomPacketPayload {
	public static final Type<TurretConfigPayload> TYPE = new Type<>(CreativeTurrets.id("turret_config"));
	private static final StreamCodec<RegistryFriendlyByteBuf, TurretConfig> CONFIG = StreamCodec.composite(
			ByteBufCodecs.BOOL, TurretConfig::enabled,
			ByteBufCodecs.stringUtf8(32), TurretConfig::mode,
			ByteBufCodecs.VAR_INT, TurretConfig::range,
			ByteBufCodecs.VAR_INT, TurretConfig::damage,
			ByteBufCodecs.VAR_INT, TurretConfig::interval,
			ByteBufCodecs.VAR_INT, TurretConfig::blastRadius,
			ByteBufCodecs.BOOL, TurretConfig::destroyTerrain,
			ByteBufCodecs.BOOL, TurretConfig::ignite,
			TurretConfig::new);
	public static final StreamCodec<RegistryFriendlyByteBuf, TurretConfigPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, TurretConfigPayload::pos,
			UUIDUtil.STREAM_CODEC, TurretConfigPayload::session,
			CONFIG, TurretConfigPayload::config,
			ByteBufCodecs.BOOL, TurretConfigPayload::redstoneConnected,
			ByteBufCodecs.BOOL, TurretConfigPayload::redstonePowered,
			TurretConfigPayload::new);

	@Override
	public Type<TurretConfigPayload> type() {
		return TYPE;
	}

	public static boolean canEdit(ServerPlayer player, BlockPos pos) {
		return player.isAlive() && player.isCreative() && player.isWithinBlockInteractionRange(pos, 0)
				&& player.level().isLoaded(pos) && player.level().getWorldBorder().isWithinBounds(pos)
				&& player.level().getBlockState(pos).is(ModBlocks.TURRET);
	}

	public void submit(ServerPlayer player) {
		boolean saved = canEdit(player, pos) && player.level().getBlockEntity(pos) instanceof TurretBlockEntity turret
				&& turret.applyConfig(session, config);
		player.sendOverlayMessage(Component.translatable(saved ? "message.creativeturrets.saved" : "message.creativeturrets.rejected"));
	}
}
