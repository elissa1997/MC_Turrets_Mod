package site.makedream.creativeturrets.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import site.makedream.creativeturrets.CreativeTurrets;

/**
 * 红石状态变化时实时推送给正在打开该炮塔配置界面的玩家。
 */
public record TurretRedstonePayload(BlockPos pos, boolean connected, boolean powered) implements CustomPacketPayload {
	public static final Type<TurretRedstonePayload> TYPE = new Type<>(CreativeTurrets.id("turret_redstone"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TurretRedstonePayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, TurretRedstonePayload::pos,
			ByteBufCodecs.BOOL, TurretRedstonePayload::connected,
			ByteBufCodecs.BOOL, TurretRedstonePayload::powered,
			TurretRedstonePayload::new);

	@Override
	public Type<TurretRedstonePayload> type() {
		return TYPE;
	}
}
