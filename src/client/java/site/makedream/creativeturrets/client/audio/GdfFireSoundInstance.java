package site.makedream.creativeturrets.client.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.entity.GdfSeatEntity;
import site.makedream.creativeturrets.turret.control.GdfGeometry;

import java.util.concurrent.CompletableFuture;

public final class GdfFireSoundInstance extends AbstractTickableSoundInstance {
	private static final Identifier SOUND_ID = CreativeTurrets.id("gdf007_fire_synth");
	private static final SoundEvent SOUND_EVENT = SoundEvent.createVariableRangeEvent(SOUND_ID);
	private final BlockPos pos;
	private final GdfAudioStream stream;
	private long lastKeepAliveTick;

	public GdfFireSoundInstance(BlockPos pos, long nowTick, boolean operatorBoost) {
		super(SOUND_EVENT, SoundSource.BLOCKS, RandomSource.create());
		this.pos = pos;
		this.stream = new GdfAudioStream(operatorBoost);
		this.lastKeepAliveTick = nowTick;
		this.x = pos.getX() + 0.5;
		this.y = pos.getY() + GdfGeometry.PIVOT_Y;
		this.z = pos.getZ() + 0.5;
		this.volume = 1.0F;
		this.pitch = 1.0F;
		this.looping = false;
		this.relative = false;
		this.attenuation = Attenuation.LINEAR;
	}

	public void updateState(boolean firing, long nowTick, boolean operatorBoost) {
		this.stream.setOperatorBoost(operatorBoost);
		if (firing) {
			this.lastKeepAliveTick = nowTick;
			this.stream.setFiring(true);
		} else {
			this.stream.setFiring(false);
		}
	}

	@Override
	public WeighedSoundEvents resolve(SoundManager soundManager) {
		WeighedSoundEvents events = new WeighedSoundEvents(SOUND_ID, null);
		Sound synthesized = new Sound(SOUND_ID, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F),
				1, Sound.Type.FILE, true, false, 96);
		events.addSound(synthesized);
		this.sound = synthesized;
		return events;
	}

	@Override
	public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary soundBuffers, Identifier id, boolean looping) {
		return CompletableFuture.completedFuture(stream);
	}

	@Override
	public void tick() {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || !client.level.isLoaded(pos)) {
			stream.close();
			stop();
			return;
		}
		long now = client.level.getGameTime();
		boolean ridingThis = client.player != null
				&& client.player.getVehicle() instanceof GdfSeatEntity seat
				&& seat.turretPos().equals(pos);
		stream.setOperatorBoost(ridingThis);
		// 看门狗：6 tick 未收到续火包则进入余音衰减，防止卡音。
		if (now - lastKeepAliveTick > 6) {
			stream.setFiring(false);
		}
		if (stream.isFinished()) {
			stop();
		}
	}
}
