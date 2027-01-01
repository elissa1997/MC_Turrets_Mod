package site.makedream.creativeturrets.turret.config;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public record TurretConfig(boolean enabled, String mode, int range, int damage, int interval,
		int blastRadius, boolean destroyTerrain, boolean ignite) {
	public static final Setting BLAST_RADIUS = new Setting(1, 5, 3);
	public static final TurretConfig DEFAULT = defaults(AttackMode.MACHINE_GUN);
	private static final int VERSION = 3;

	public static TurretConfig defaults(AttackMode mode) {
		return new TurretConfig(true, mode.id, mode.range.initial(), mode.damage.initial(),
				mode.interval.initial(), BLAST_RADIUS.initial(), false, false);
	}

	public record Setting(int min, int max, int initial) {
		public boolean contains(int value) {
			return value >= min && value <= max;
		}

		private int read(ValueInput input, String key) {
			double value = input.getDoubleOr(key, initial);
			return value == (int) value && contains((int) value) ? (int) value : initial;
		}
	}

	public boolean isValid() {
		AttackMode type = AttackMode.find(mode);
		return type != null && type.range.contains(range) && type.damage.contains(damage)
				&& type.interval.contains(interval) && BLAST_RADIUS.contains(blastRadius)
				&& (!destroyTerrain || type.explosive()) && (!ignite || type == AttackMode.FLAME);
	}

	public void save(ValueOutput output) {
		output.putInt("version", VERSION);
		output.putBoolean("enabled", enabled);
		output.putString("mode", mode);
		output.putInt("range", range);
		output.putInt("damage", damage);
		output.putInt("interval_ticks", interval);
		output.putInt("blast_radius", blastRadius);
		output.putBoolean("destroy_terrain", destroyTerrain);
		output.putBoolean("ignite", ignite);
	}

	public static TurretConfig load(ValueInput input) {
		double version = input.getDoubleOr("version", 1);
		if (version != (int) version || version < 1 || version > VERSION) {
			return DEFAULT;
		}
		AttackMode type = AttackMode.find(input.getStringOr("mode", DEFAULT.mode));
		if (type == null || version == 1 || (version == 2 && type != AttackMode.CANNON)) {
			type = AttackMode.MACHINE_GUN;
		}
		// 原版 getBooleanOr 会将任意非零字节视作 true。危险选项只接受明确的 1。
		return new TurretConfig(input.getDoubleOr("enabled", 1) == 1, type.id,
				type.range.read(input, "range"), type.damage.read(input, "damage"), type.interval.read(input, "interval_ticks"),
				type.explosive() ? BLAST_RADIUS.read(input, "blast_radius") : BLAST_RADIUS.initial(),
				type.explosive() && input.getDoubleOr("destroy_terrain", 0) == 1,
				type == AttackMode.FLAME && input.getDoubleOr("ignite", 0) == 1);
	}
}
