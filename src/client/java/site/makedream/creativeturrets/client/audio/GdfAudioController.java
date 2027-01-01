package site.makedream.creativeturrets.client.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import site.makedream.creativeturrets.entity.GdfSeatEntity;

import java.util.HashMap;
import java.util.Map;

public final class GdfAudioController {
	private static final Map<BlockPos, GdfFireSoundInstance> ACTIVE = new HashMap<>();

	private GdfAudioController() {
	}

	public static void onState(BlockPos pos, boolean firing, long nowTick) {
		Minecraft client = Minecraft.getInstance();
		boolean ridingThis = client.player != null
				&& client.player.getVehicle() instanceof GdfSeatEntity seat
				&& seat.turretPos().equals(pos);

		GdfFireSoundInstance existing = ACTIVE.get(pos);
		if (existing != null && !existing.isStopped()) {
			existing.updateState(firing, nowTick, ridingThis);
			if (!firing) {
				ACTIVE.remove(pos);
			}
			return;
		}
		if (existing != null) {
			ACTIVE.remove(pos);
		}
		if (firing) {
			GdfFireSoundInstance instance = new GdfFireSoundInstance(pos.immutable(), nowTick, ridingThis);
			ACTIVE.put(pos.immutable(), instance);
			client.getSoundManager().play(instance);
		}
	}

	public static void stopAll() {
		ACTIVE.clear();
	}
}
