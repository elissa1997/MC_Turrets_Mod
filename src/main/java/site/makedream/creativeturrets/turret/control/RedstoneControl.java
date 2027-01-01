package site.makedream.creativeturrets.turret.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 红石连接与充能判定。
 * 任一相邻格存在红石信号源方块或当前正被充能时视为“已连接红石”；
 * 连接时无人自动开火开关转为只读并由红石信号实时驱动，断开后恢复手动控制。
 */
public final class RedstoneControl {
	private RedstoneControl() {
	}

	public static boolean isConnected(Level level, BlockPos pos) {
		if (level.hasNeighborSignal(pos)) {
			return true;
		}
		for (Direction dir : Direction.values()) {
			BlockPos neighbor = pos.relative(dir);
			if (!level.isLoaded(neighbor)) {
				continue;
			}
			BlockState state = level.getBlockState(neighbor);
			if (state.isSignalSource()) {
				return true;
			}
		}
		return false;
	}

	public static boolean isPowered(Level level, BlockPos pos) {
		return level.hasNeighborSignal(pos);
	}
}
