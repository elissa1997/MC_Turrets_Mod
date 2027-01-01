package site.makedream.creativeturrets.network;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;

public record TurretMotionPayload(BlockPos pos, float yaw, float pitch, byte effect, float length) implements CustomPacketPayload {
	public static final byte AIM = 0, RECOIL = 1, LASER = 2, FLAME = 3;
	public static final Type<TurretMotionPayload> TYPE = new Type<>(CreativeTurrets.id("turret_motion"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TurretMotionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, TurretMotionPayload::pos,
			ByteBufCodecs.FLOAT, TurretMotionPayload::yaw,
			ByteBufCodecs.FLOAT, TurretMotionPayload::pitch,
			ByteBufCodecs.BYTE, TurretMotionPayload::effect,
			ByteBufCodecs.FLOAT, TurretMotionPayload::length,
			TurretMotionPayload::new);

	@Override
	public Type<TurretMotionPayload> type() {
		return TYPE;
	}

	public boolean fired() {
		return effect != AIM;
	}

	public void sendToTracking(TurretBlockEntity turret) {
		for (var player : PlayerLookup.tracking(turret)) {
			ServerPlayNetworking.send(player, this);
		}
	}
}
