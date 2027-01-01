package site.makedream.creativeturrets.turret.config;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public record GdfConfig(int range, int damage, int blastRadius, boolean destroyTerrain, boolean friendlyFire,
		boolean autoFire) {
	public static final TurretConfig.Setting RANGE = new TurretConfig.Setting(16, 96, 64);
	public static final TurretConfig.Setting DAMAGE = new TurretConfig.Setting(1, 20, 4);
	public static final TurretConfig.Setting BLAST_RADIUS = new TurretConfig.Setting(0, 4, 1);
	public static final GdfConfig DEFAULT = new GdfConfig(RANGE.initial(), DAMAGE.initial(), BLAST_RADIUS.initial(),
			false, false, false);
	private static final int VERSION = 2;

	public boolean isValid() {
		return RANGE.contains(range) && DAMAGE.contains(damage) && BLAST_RADIUS.contains(blastRadius)
				&& (!destroyTerrain || blastRadius > 0);
	}

	/** 爆炸半径换算为实际方块距离。1 档约 1.5 格，适合高爆曳光弹小范围破片。 */
	public double splashRadiusBlocks() {
		return switch (blastRadius) {
			case 0 -> 0;
			case 1 -> 1.5;
			default -> blastRadius;
		};
	}

	public void save(ValueOutput output) {
		output.putInt("version", VERSION);
		output.putInt("range", range);
		output.putInt("damage", damage);
		output.putInt("blast_radius", blastRadius);
		output.putBoolean("destroy_terrain", destroyTerrain);
		output.putBoolean("friendly_fire", friendlyFire);
		output.putBoolean("auto_fire", autoFire);
	}

	public static GdfConfig load(ValueInput input) {
		double version = input.getDoubleOr("version", VERSION);
		if (version != (int) version || version < 1 || version > VERSION) {
			return DEFAULT;
		}
		int range = readSetting(input, "range", RANGE);
		int damage = readSetting(input, "damage", DAMAGE);
		int radius = readSetting(input, "blast_radius", BLAST_RADIUS);
		boolean destroy = radius > 0 && input.getDoubleOr("destroy_terrain", 0) == 1;
		boolean friendly = input.getDoubleOr("friendly_fire", 0) == 1;
		boolean auto = version >= 2 && input.getDoubleOr("auto_fire", 0) == 1;
		return new GdfConfig(range, damage, radius, destroy, friendly, auto);
	}

	private static int readSetting(ValueInput input, String key, TurretConfig.Setting setting) {
		double value = input.getDoubleOr(key, setting.initial());
		return value == (int) value && setting.contains((int) value) ? (int) value : setting.initial();
	}
}
