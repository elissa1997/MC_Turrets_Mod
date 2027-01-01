package site.makedream.creativeturrets.block;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.control.MountFrame;

import java.util.EnumMap;

public final class TurretBlock extends HorizontalDirectionalBlock implements EntityBlock {
	public static final EnumProperty<Direction> MOUNT = EnumProperty.create("mount", Direction.class);
	private static final MapCodec<TurretBlock> CODEC = simpleCodec(TurretBlock::new);
	// 底座和炮身使用固定包围盒，转动的炮管不参与碰撞。
	private static final VoxelShape BASE_SHAPE = Shapes.or(
			Block.box(1, 0, 1, 15, 3, 15),
			Block.box(4, 3, 4, 12, 4, 12),
			Block.box(3, 4, 3, 13, 6, 13),
			Block.box(2, 6, 2, 14, 14, 14)
	);
	private static final EnumMap<Direction, VoxelShape> SHAPES = MountFrame.buildShapes(BASE_SHAPE);

	public TurretBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(MOUNT, Direction.UP));
	}

	@Override
	protected MapCodec<TurretBlock> codec() {
		return CODEC;
	}

	@Override
	public TurretBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TurretBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
			Level level, BlockState state, BlockEntityType<T> type) {
		if (!(level instanceof ServerLevel server) || type != ModBlocks.TURRET_ENTITY) {
			return null;
		}
		return (world, pos, currentState, entity) -> ((TurretBlockEntity) entity).tick(server);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!player.isCreative()) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer editor && TurretConfigPayload.canEdit(editor, pos)
				&& level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
			ServerPlayNetworking.send(editor, turret.beginEdit(editor));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, pos, oldState, movedByPiston);
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
			turret.updateRedstone(server);
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
			@Nullable Orientation orientation, boolean movedByPiston) {
		super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
			turret.updateRedstone(server);
		}
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, MOUNT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState()
				.setValue(FACING, context.getHorizontalDirection())
				.setValue(MOUNT, context.getClickedFace());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.getOrDefault(state.getValue(MOUNT), BASE_SHAPE);
	}
}
