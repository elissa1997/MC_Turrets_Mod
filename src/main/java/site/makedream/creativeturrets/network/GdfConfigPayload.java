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
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.GdfConfig;

import java.util.UUID;

public record GdfConfigPayload(BlockPos pos, UUID session, GdfConfig config,
		boolean redstoneConnected, boolean redstonePowered) implements CustomPacketPayload {
	public static final Type<GdfConfigPayload> TYPE = new Type<>(CreativeTurrets.id("gdf_config"));
	private static final StreamCodec<RegistryFriendlyByteBuf, GdfConfig> CONFIG = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, GdfConfig::range,
			ByteBufCodecs.VAR_INT, GdfConfig::damage,
			ByteBufCodecs.VAR_INT, GdfConfig::blastRadius,
			ByteBufCodecs.BOOL, GdfConfig::destroyTerrain,
			ByteBufCodecs.BOOL, GdfConfig::friendlyFire,
			ByteBufCodecs.BOOL, GdfConfig::autoFire,
			GdfConfig::new);
	public static final StreamCodec<RegistryFriendlyByteBuf, GdfConfigPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, GdfConfigPayload::pos,
			UUIDUtil.STREAM_CODEC, GdfConfigPayload::session,
			CONFIG, GdfConfigPayload::config,
			ByteBufCodecs.BOOL, GdfConfigPayload::redstoneConnected,
			ByteBufCodecs.BOOL, GdfConfigPayload::redstonePowered,
			GdfConfigPayload::new);

	@Override
	public Type<GdfConfigPayload> type() {
		return TYPE;
	}

	public static boolean canEdit(ServerPlayer player, BlockPos pos) {
		return player.isAlive() && player.isCreative() && player.isWithinBlockInteractionRange(pos, 0)
				&& player.level().isLoaded(pos) && player.level().getWorldBorder().isWithinBounds(pos)
				&& player.level().getBlockState(pos).is(ModBlocks.GDF007);
	}

	public void submit(ServerPlayer player) {
		boolean saved = canEdit(player, pos) && player.level().getBlockEntity(pos) instanceof GdfBlockEntity gdf
				&& gdf.applyConfig(session, config);
		player.sendOverlayMessage(Component.translatable(saved ? "message.creativeturrets.saved" : "message.creativeturrets.rejected"));
	}
}
