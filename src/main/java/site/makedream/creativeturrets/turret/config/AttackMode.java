package site.makedream.creativeturrets.turret.config;

import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.turret.config.TurretConfig.Setting;

public enum AttackMode {
	MACHINE_GUN("machine_gun", 32, 16, 2, 1, 4),
	CANNON("cannon", 32, 16, 10, 10, 30),
	ROCKET("rocket", 32, 24, 12, 12, 40),
	LASER("laser", 32, 20, 5, 2, 8),
	FLAME("flame", 8, 6, 2, 2, 4);

	private static final AttackMode[] MODES = values();
	public final String id;
	public final Setting range;
	public final Setting damage;
	public final Setting interval;

	AttackMode(String id, int maxRange, int range, int damage, int minInterval, int interval) {
		this.id = id;
		this.range = new Setting(1, maxRange, range);
		this.damage = new Setting(1, 40, damage);
		this.interval = new Setting(minInterval, 200, interval);
	}

	public boolean explosive() {
		return this == CANNON || this == ROCKET;
	}

	public AttackMode next() {
		return MODES[(ordinal() + 1) % MODES.length];
	}

	public static @Nullable AttackMode find(String id) {
		for (AttackMode mode : MODES) {
			if (mode.id.equals(id)) {
				return mode;
			}
		}
		return null;
	}
}
