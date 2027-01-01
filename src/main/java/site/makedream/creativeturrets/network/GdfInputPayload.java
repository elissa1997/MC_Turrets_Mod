package site.makedream.creativeturrets.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.entity.GdfSeatEntity;

public record GdfInputPayload(BlockPos pos, float yaw, float pitch, boolean firing) implements CustomPacketPayload {
	public static final Type<GdfInputPayload> TYPE = new Type<>(CreativeTurrets.id("gdf_input"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GdfInputPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, GdfInputPayload::pos,
			ByteBufCodecs.FLOAT, GdfInputPayload::yaw,
			ByteBufCodecs.FLOAT, GdfInputPayload::pitch,
			ByteBufCodecs.BOOL, GdfInputPayload::firing,
			GdfInputPayload::new);

	@Override
	public Type<GdfInputPayload> type() {
		return TYPE;
	}

	public void apply(ServerPlayer player) {
		if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
			return;
		}
		if (player.getVehicle() instanceof GdfSeatEntity seat && seat.turretPos().equals(pos)
				&& player.level().isLoaded(pos)
				&& player.level().getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
			gdf.receiveInput(player, yaw, pitch, firing);
		}
	}
}
