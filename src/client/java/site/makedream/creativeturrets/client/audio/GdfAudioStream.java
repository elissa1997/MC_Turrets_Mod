package site.makedream.creativeturrets.client.audio;

import net.minecraft.client.sounds.AudioStream;
import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 44.1kHz 单声道实时程序化 35mm 双联高炮音频合成流。
 * 按精确 1,100 RPM（每发间隔 54.545 ms / 2405.45 采样点）触发左右交替炮击声，
 * 避免 MC 20Hz tick 量化导致的听觉卡顿，并通过软限幅与多抽头回声消除连射削波。
 */
public final class GdfAudioStream implements AudioStream {
	public static final float SAMPLE_RATE = 44100.0F;
	public static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
	private static final double SAMPLES_PER_SHOT = SAMPLE_RATE * 60.0 / 1100.0;
	private static final int CHUNK_SAMPLES = 2048;
	private static final int TAIL_SAMPLES = (int) (SAMPLE_RATE * 1.35);
	private static final int ECHO_BUFFER_LEN = (int) (SAMPLE_RATE * 0.85);
	private static final int[] ECHO_TAPS = {
			(int) (SAMPLE_RATE * 0.145),
			(int) (SAMPLE_RATE * 0.285),
			(int) (SAMPLE_RATE * 0.470),
			(int) (SAMPLE_RATE * 0.740)
	};
	private static final float[] ECHO_GAINS = {0.26F, 0.19F, 0.13F, 0.08F};

	private final Voice[] voices = new Voice[8];
	private final float[] echoBuf = new float[ECHO_BUFFER_LEN];
	private int echoIdx;
	private float echoLp;
	private float noiseLp;
	private float noiseBp;
	private int rngState = 0x35_007_11;

	private volatile boolean firing = true;
	private volatile boolean operatorBoost;
	private volatile boolean finished;
	private volatile boolean closed;

	private double samplesUntilNextShot = 0.0;
	private int nextBarrel;
	private int tailRemaining = TAIL_SAMPLES;

	public GdfAudioStream(boolean operatorBoost) {
		this.operatorBoost = operatorBoost;
		for (int i = 0; i < voices.length; i++) {
			voices[i] = new Voice();
		}
	}

	public void setFiring(boolean firing) {
		this.firing = firing;
		if (firing) {
			tailRemaining = TAIL_SAMPLES;
		}
	}

	public void setOperatorBoost(boolean operatorBoost) {
		this.operatorBoost = operatorBoost;
	}

	public boolean isFinished() {
		return finished || closed;
	}

	@Override
	public AudioFormat getFormat() {
		return FORMAT;
	}

	@Override
	public @Nullable ByteBuffer read(int expectedSize) {
		if (closed || finished) {
			return null;
		}
		int samples = Math.min(CHUNK_SAMPLES, Math.max(256, expectedSize / 2));
		ByteBuffer buffer = ByteBuffer.allocateDirect(samples * 2).order(ByteOrder.LITTLE_ENDIAN);
		boolean boost = operatorBoost;
		boolean keepFiring = firing;
		int activeCount = 0;

		for (int i = 0; i < samples; i++) {
			if (keepFiring) {
				samplesUntilNextShot -= 1.0;
				if (samplesUntilNextShot <= 0.0) {
					samplesUntilNextShot += SAMPLES_PER_SHOT;
					triggerShot(nextBarrel, boost);
					nextBarrel = 1 - nextBarrel;
					tailRemaining = TAIL_SAMPLES;
				}
			}

			float dry = 0.0F;
			activeCount = 0;
			for (Voice v : voices) {
				if (v.active) {
					dry += v.nextSample();
					activeCount++;
				}
			}

			// 室外多抽头低通回声：连射时形成厚重炮场声浪，松手后自然衰减余音。
			float echo = 0.0F;
			for (int t = 0; t < ECHO_TAPS.length; t++) {
				int readPos = echoIdx - ECHO_TAPS[t];
				if (readPos < 0) {
					readPos += ECHO_BUFFER_LEN;
				}
				echo += echoBuf[readPos] * ECHO_GAINS[t];
			}
			echoLp += 0.14F * (echo - echoLp);
			echoBuf[echoIdx] = dry * 0.55F + echoLp * 0.30F;
			if (++echoIdx >= ECHO_BUFFER_LEN) {
				echoIdx = 0;
			}

			float mixed = dry + echoLp * (boost ? 0.52F : 0.65F);
			// 双曲正切软限幅，保证 1,100 RPM 叠加轰鸣饱满而不破音。
			float limited = (float) Math.tanh(mixed * 0.92);
			short pcm = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(limited * 30500.0F)));
			buffer.putShort(pcm);

			if (!keepFiring && activeCount == 0) {
				tailRemaining--;
			}
		}

		buffer.flip();
		if (!keepFiring && activeCount == 0 && tailRemaining <= 0) {
			finished = true;
		}
		return buffer;
	}

	private void triggerShot(int barrel, boolean boost) {
		Voice chosen = voices[0];
		int oldest = -1;
		for (Voice v : voices) {
			if (!v.active) {
				chosen = v;
				break;
			}
			if (v.age > oldest) {
				oldest = v.age;
				chosen = v;
			}
		}
		// 左右炮管音色轻微错开（±1.5%）+ 微量随机抖动，营造真实双联机械感。
		float barrelTilt = barrel == 0 ? 0.985F : 1.015F;
		float jitter = 1.0F + nextSigned() * 0.018F;
		chosen.start(barrelTilt * jitter, boost);
	}

	private float nextSigned() {
		int x = rngState;
		x ^= x << 13;
		x ^= x >>> 17;
		x ^= x << 5;
		rngState = x;
		return (x / (float) Integer.MAX_VALUE);
	}

	@Override
	public void close() {
		closed = true;
		finished = true;
	}

	private final class Voice {
		boolean active;
		int age;
		float pitchScale;
		float gain;
		float subPhase;
		float bodyPhase;
		float boltPhase1;
		float boltPhase2;
		boolean boost;

		void start(float pitchScale, boolean boost) {
			this.active = true;
			this.age = 0;
			this.pitchScale = pitchScale;
			this.boost = boost;
			this.gain = boost ? 1.18F : 0.96F;
			this.subPhase = 0.0F;
			this.bodyPhase = 0.0F;
			this.boltPhase1 = 0.0F;
			this.boltPhase2 = 0.0F;
		}

		float nextSample() {
			float t = age / SAMPLE_RATE;
			if (t > 0.24F) {
				active = false;
				return 0.0F;
			}
			age++;

			float noise = nextSigned();
			noiseLp += 0.28F * (noise - noiseLp);
			noiseBp += 0.16F * (noiseLp - noiseBp);
			float midNoise = noiseLp - noiseBp;

			// 1. 炮尾低频胸腔冲击（128 Hz 快速扫落至 34 Hz）。
			float subFreq = (34.0F + 94.0F * (float) Math.exp(-t * 34.0F)) * pitchScale;
			subPhase += subFreq / SAMPLE_RATE;
			float subEnv = (float) Math.exp(-t * 17.5F) * Math.min(1.0F, t * 900.0F);
			float sub = (float) Math.sin(subPhase * Math.PI * 2.0) * subEnv * (boost ? 0.92F : 0.72F);

			// 2. 35mm 发射药爆音与炮膛中频共振（短促饱满，不糊成一团）。
			float bodyFreq = (195.0F + 165.0F * (float) Math.exp(-t * 48.0F)) * pitchScale;
			bodyPhase += bodyFreq / SAMPLE_RATE;
			float bodyEnv = (float) Math.exp(-t * 32.0F) * Math.min(1.0F, t * 1400.0F);
			float body = ((float) Math.sin(bodyPhase * Math.PI * 2.0) * 0.45F + midNoise * 1.15F) * bodyEnv * 0.68F;

			// 3. 炮口超音速裂响（极短瞬态，赋予 crisp 冲击边缘）。
			float crackEnv = (float) Math.exp(-t * 110.0F) * Math.min(1.0F, t * 3000.0F);
			float crack = (noise * 0.68F + midNoise * 0.55F) * crackEnv * 0.62F;

			// 4. 炮闩金属复进咔哒声（击发后 18 ms 响起）。
			float bolt = 0.0F;
			float bt = t - 0.018F;
			if (bt > 0.0F && bt < 0.045F) {
				boltPhase1 += (1840.0F * pitchScale) / SAMPLE_RATE;
				boltPhase2 += (3120.0F * pitchScale) / SAMPLE_RATE;
				float boltEnv = (float) Math.exp(-bt * 120.0F) * Math.min(1.0F, bt * 2400.0F);
				bolt = ((float) Math.sin(boltPhase1 * Math.PI * 2.0) * 0.55F
						+ (float) Math.sin(boltPhase2 * Math.PI * 2.0) * 0.35F
						+ noise * 0.25F) * boltEnv * (boost ? 0.26F : 0.14F);
			}

			return (sub + body + crack + bolt) * gain;
		}
	}
}
