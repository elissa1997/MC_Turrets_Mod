package site.makedream.creativeturrets.turret.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;

/**
 * 炮塔 6 面安装（地面正装、天花板吊装、四向墙面侧装）统一局部↔世界坐标变换。
 * 模型与局部姿态默认以 UP（地面正装）为基准，通过 Direction.getRotation() 映射至目标安装面。
 */
public final class MountFrame {
	private MountFrame() {
	}

	public static Quaternionf rotation(Direction mount) {
		return mount.getRotation();
	}

	public static Quaternionf inverse(Direction mount) {
		return mount.getRotation().invert();
	}

	/** 局部坐标点（以方块中心 (0.5, 0.5, 0.5) 为原点）转换为世界坐标。 */
	public static Vec3 localToWorld(BlockPos pos, Direction mount, double lx, double ly, double lz) {
		Vector3f v = new Vector3f((float) lx, (float) ly, (float) lz);
		mount.getRotation().transform(v);
		return new Vec3(pos.getX() + 0.5 + v.x, pos.getY() + 0.5 + v.y, pos.getZ() + 0.5 + v.z);
	}

	/** 局部向量旋转为世界向量。 */
	public static Vec3 localDirToWorld(Direction mount, Vec3 localDir) {
		Vector3f v = new Vector3f((float) localDir.x, (float) localDir.y, (float) localDir.z);
		mount.getRotation().transform(v);
		return new Vec3(v.x, v.y, v.z);
	}

	/** 局部 (yaw, pitch) 转换为世界方向单位向量。 */
	public static Vec3 aimDirection(Direction mount, float localYaw, float localPitch) {
		return localDirToWorld(mount, Vec3.directionFromRotation(localPitch, localYaw));
	}

	/** 世界方向向量换算为局部 (yaw, pitch)，返回 float[]{yaw, pitch}。 */
	public static float[] worldDirToLocal(Direction mount, Vec3 worldDir, float fallbackYaw) {
		Vector3f v = new Vector3f((float) worldDir.x, (float) worldDir.y, (float) worldDir.z);
		mount.getRotation().invert().transform(v);
		double horizontal = Math.hypot(v.x, v.z);
		float yaw = horizontal < 1.0E-6 ? fallbackYaw : (float) Math.toDegrees(Math.atan2(-v.x, v.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(v.y, horizontal));
		return new float[]{yaw, pitch};
	}

	/** 转轴世界坐标（沿安装面法线偏移）。 */
	public static Vec3 pivot(BlockPos pos, Direction mount, double pivotY) {
		return localToWorld(pos, mount, 0, pivotY - 0.5, 0);
	}

	/** 炮口世界坐标（支持左右横移偏移，兼容单管与双联炮塔）。 */
	public static Vec3 muzzle(BlockPos pos, Direction mount, double pivotY, double barrelLength,
			double sideOffset, float localYaw, float localPitch) {
		Vec3 localForward = Vec3.directionFromRotation(localPitch, localYaw);
		float rightRad = (float) Math.toRadians(localYaw + 90.0F);
		Vec3 localRight = new Vec3(-Math.sin(rightRad), 0, Math.cos(rightRad));
		Vec3 localPoint = new Vec3(0, pivotY - 0.5, 0)
				.add(localRight.scale(sideOffset))
				.add(localForward.scale(barrelLength));
		return localToWorld(pos, mount, localPoint.x, localPoint.y, localPoint.z);
	}

	/** 局部炮管侧后方抛壳口世界坐标。 */
	public static Vec3 breechSide(BlockPos pos, Direction mount, double pivotY,
			double sideOffset, float localYaw, float localPitch) {
		Vec3 localForward = Vec3.directionFromRotation(localPitch, localYaw);
		float rightRad = (float) Math.toRadians(localYaw + 90.0F);
		Vec3 localRight = new Vec3(-Math.sin(rightRad), 0, Math.cos(rightRad));
		Vec3 localPoint = new Vec3(0, pivotY - 0.5, 0)
				.add(localRight.scale(sideOffset))
				.add(localForward.scale(-0.18));
		return localToWorld(pos, mount, localPoint.x, localPoint.y, localPoint.z);
	}

	/** 按 6 面安装方向计算玩家骑乘座椅世界坐标，确保吊装/侧装不卡进墙或天花板。 */
	public static Vec3 seatPosition(BlockPos pos, Direction mount, float localYaw,
			double seatBackOffset, double seatYOffset) {
		if (mount == Direction.UP) {
			float yawRad = (float) Math.toRadians(localYaw);
			double backX = Math.sin(yawRad) * seatBackOffset;
			double backZ = -Math.cos(yawRad) * seatBackOffset;
			return Vec3.atLowerCornerWithOffset(pos, 0.5 + backX, seatYOffset, 0.5 + backZ);
		}
		if (mount == Direction.DOWN) {
			// 天花板吊装：操作员吊在炮塔下方且眼高略低于转轴，头顶不穿天花板。
			return new Vec3(pos.getX() + 0.5, pos.getY() - 1.55, pos.getZ() + 0.5);
		}
		// 墙面侧装：操作员位于突出墙体的炮塔外侧下方，背靠墙面法线外扩避免卡墙。
		Vec3 normal = new Vec3(mount.getStepX(), mount.getStepY(), mount.getStepZ());
		return new Vec3(pos.getX() + 0.5 + normal.x * 1.15, pos.getY() - 0.55, pos.getZ() + 0.5 + normal.z * 1.15);
	}

	/** 预计算 6 个安装方向的碰撞箱，由 UP 基准形状精确旋转生成。 */
	public static EnumMap<Direction, VoxelShape> buildShapes(VoxelShape upShape) {
		EnumMap<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
		for (Direction dir : Direction.values()) {
			if (dir == Direction.UP) {
				map.put(dir, upShape);
				continue;
			}
			Quaternionf q = dir.getRotation();
			VoxelShape rotated = Shapes.empty();
			for (AABB box : upShape.toAabbs()) {
				Vector3f min = new Vector3f((float) (box.minX - 0.5), (float) (box.minY - 0.5), (float) (box.minZ - 0.5));
				Vector3f max = new Vector3f((float) (box.maxX - 0.5), (float) (box.maxY - 0.5), (float) (box.maxZ - 0.5));
				q.transform(min);
				q.transform(max);
				rotated = Shapes.or(rotated, Shapes.box(
						Math.min(min.x, max.x) + 0.5, Math.min(min.y, max.y) + 0.5, Math.min(min.z, max.z) + 0.5,
						Math.max(min.x, max.x) + 0.5, Math.max(min.y, max.y) + 0.5, Math.max(min.z, max.z) + 0.5));
			}
			map.put(dir, rotated);
		}
		return map;
	}
}
