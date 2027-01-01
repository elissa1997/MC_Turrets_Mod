package site.makedream.creativeturrets.turret.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 精简版厄利孔 GDF-007 几何基准（方块单位，支持 6 面安装）。
 * 模型以北方 (-Z) 为零位，左右炮管中心位于 X = ±0.3125（±5/16 格），俯仰轴高 Y = 1.0625（17/16 格）。
 */
public final class GdfGeometry {
	public static final double PIVOT_Y = 17.0 / 16.0;
	public static final double BARREL_OFFSET_X = 5.0 / 16.0;
	public static final double BARREL_LENGTH = 44.0 / 16.0;
	public static final double SEAT_BACK_OFFSET = 12.0 / 16.0;
	/** MC 玩家骑乘挂点默认向下偏移 0.6 格、眼高 1.62 格；10/16 可使第三人称坐姿贴合座椅、第一人称视线越过炮塔顶部。 */
	public static final double SEAT_Y_OFFSET = 10.0 / 16.0;
	public static final double PLAYER_RIDING_EYE_OFFSET = 1.62 - 0.6;
	/** 局部俯仰约定：负值为抬头，正值为低头。对应真实高炮俯角 -70° 到仰角 +85°。 */
	public static final float MIN_PITCH = -85.0F;
	public static final float MAX_PITCH = 70.0F;
	public static final float MAX_YAW_RATE = 14.0F;
	public static final float MAX_PITCH_RATE = 10.0F;
	/** 双联装 1,100 发/分，20 tick/s 下每 tick 累加 11/12 发。 */
	public static final double ROUNDS_PER_TICK = 1100.0 / 1200.0;

	private GdfGeometry() {
	}

	public static float clampPitch(float pitch) {
		return Mth.clamp(pitch, MIN_PITCH, MAX_PITCH);
	}

	public static Vec3 pivot(BlockPos pos) {
		return pivot(pos, Direction.UP);
	}

	public static Vec3 pivot(BlockPos pos, Direction mount) {
		return MountFrame.pivot(pos, mount, PIVOT_Y);
	}

	/** barrel: 0 为左管（面向炮口时的左侧），1 为右管。 */
	public static Vec3 muzzle(Vec3 pivot, float yaw, float pitch, int barrel) {
		Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
		double side = barrel == 0 ? -BARREL_OFFSET_X : BARREL_OFFSET_X;
		float rightRad = (float) Math.toRadians(yaw + 90.0F);
		Vec3 right = new Vec3(-Math.sin(rightRad), 0, Math.cos(rightRad));
		return pivot.add(right.scale(side)).add(forward.scale(BARREL_LENGTH));
	}

	public static Vec3 muzzle(BlockPos pos, Direction mount, float localYaw, float localPitch, int barrel) {
		double side = barrel == 0 ? -BARREL_OFFSET_X : BARREL_OFFSET_X;
		return MountFrame.muzzle(pos, mount, PIVOT_Y, BARREL_LENGTH, side, localYaw, localPitch);
	}

	public static Vec3 breechSide(BlockPos pos, Direction mount, float localYaw, float localPitch, int barrel) {
		double side = barrel == 0 ? -0.48 : 0.48;
		return MountFrame.breechSide(pos, mount, PIVOT_Y, side, localYaw, localPitch);
	}

	public static Vec3 seatPosition(BlockPos pos, Direction mount, float localYaw) {
		return MountFrame.seatPosition(pos, mount, localYaw, SEAT_BACK_OFFSET, SEAT_Y_OFFSET);
	}

	public static Vec3 eyePosition(BlockPos pos, Direction mount, float localYaw) {
		return seatPosition(pos, mount, localYaw).add(0, PLAYER_RIDING_EYE_OFFSET, 0);
	}
}
