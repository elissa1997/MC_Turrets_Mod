package site.makedream.creativeturrets.turret.control;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class TurretAim {
	private static final float DEGREES_PER_TICK = 15.0F;
	private TurretPose pose;

	public TurretAim(float initialYaw) {
		pose = new TurretPose(initialYaw, 0);
	}

	public TurretPose pose() {
		return pose;
	}

	public boolean track(Vec3 delta) {
		return track(delta, Direction.UP);
	}

	public boolean track(Vec3 worldDelta, Direction mount) {
		float[] local = MountFrame.worldDirToLocal(mount, worldDelta, pose.yaw());
		float targetYaw = local[0];
		float targetPitch = local[1];
		float yaw = Mth.wrapDegrees(Mth.approachDegrees(pose.yaw(), targetYaw, DEGREES_PER_TICK));
		float pitch = Mth.approach(pose.pitch(), targetPitch, DEGREES_PER_TICK);
		if (yaw != pose.yaw() || pitch != pose.pitch()) {
			pose = new TurretPose(yaw, pitch);
		}
		return Math.abs(Mth.wrapDegrees(targetYaw - yaw)) < 0.01F && Math.abs(targetPitch - pitch) < 0.01F;
	}
}
