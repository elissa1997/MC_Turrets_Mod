package site.makedream.creativeturrets.turret.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public record TurretPose(float yaw, float pitch) {
	// 模型以北方 (-Z) 为零位，旋转中心和炮口坐标采用方块单位。
	public static final double PIVOT_Y = 11.0 / 16;
	public static final double BARREL_LENGTH = 8.0 / 16;

	public static Vec3 pivot(BlockPos pos) {
		return Vec3.atLowerCornerWithOffset(pos, 0.5, PIVOT_Y, 0.5);
	}

	public static Vec3 pivot(BlockPos pos, Direction mount) {
		return MountFrame.pivot(pos, mount, PIVOT_Y);
	}

	public Vec3 muzzle(Vec3 pivot) {
		return pivot.add(Vec3.directionFromRotation(pitch, yaw).scale(BARREL_LENGTH));
	}

	public Vec3 muzzle(Vec3 pivot, Direction mount) {
		return pivot.add(MountFrame.aimDirection(mount, yaw, pitch).scale(BARREL_LENGTH));
	}

	public TurretPose interpolate(TurretPose to, float progress) {
		if (progress >= 1) {
			return to;
		}
		return new TurretPose(Mth.rotLerp(progress, yaw, to.yaw), Mth.lerp(progress, pitch, to.pitch));
	}
}
