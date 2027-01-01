package site.makedream.creativeturrets.network;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;

public record GdfStatePayload(BlockPos pos, float yaw, float pitch, byte barrel, boolean firing, boolean fired,
		float endX, float endY, float endZ) implements CustomPacketPayload {
	public static final Type<GdfStatePayload> TYPE = new Type<>(CreativeTurrets.id("gdf_state"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GdfStatePayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, GdfStatePayload::pos,
			ByteBufCodecs.FLOAT, GdfStatePayload::yaw,
			ByteBufCodecs.FLOAT, GdfStatePayload::pitch,
			ByteBufCodecs.BYTE, GdfStatePayload::barrel,
			ByteBufCodecs.BOOL, GdfStatePayload::firing,
			ByteBufCodecs.BOOL, GdfStatePayload::fired,
			ByteBufCodecs.FLOAT, GdfStatePayload::endX,
			ByteBufCodecs.FLOAT, GdfStatePayload::endY,
			ByteBufCodecs.FLOAT, GdfStatePayload::endZ,
			GdfStatePayload::new);

	@Override
	public Type<GdfStatePayload> type() {
		return TYPE;
	}

	public void sendToTracking(GdfBlockEntity turret) {
		for (var player : PlayerLookup.tracking(turret)) {
			ServerPlayNetworking.send(player, this);
		}
	}
}
