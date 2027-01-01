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
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.network.GdfConfigPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.control.MountFrame;

import java.util.EnumMap;

public final class GdfBlock extends HorizontalDirectionalBlock implements EntityBlock {
	public static final EnumProperty<Direction> MOUNT = EnumProperty.create("mount", Direction.class);
	private static final MapCodec<GdfBlock> CODEC = simpleCodec(GdfBlock::new);
	// 精简版仅占用中心 1×1 碰撞锚点，宽出的炮管与护板不阻碍行走。
	private static final VoxelShape BASE_SHAPE = Shapes.or(
			Block.box(0, 0, 0, 16, 4, 16),
			Block.box(3, 4, 3, 13, 10, 13),
			Block.box(1, 10, 2, 15, 20, 14)
	);
	private static final EnumMap<Direction, VoxelShape> SHAPES = MountFrame.buildShapes(BASE_SHAPE);

	public GdfBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(MOUNT, Direction.UP));
	}

	@Override
	protected MapCodec<GdfBlock> codec() {
		return CODEC;
	}

	@Override
	public GdfBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new GdfBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
			Level level, BlockState state, BlockEntityType<T> type) {
		if (!(level instanceof ServerLevel server) || type != ModBlocks.GDF_ENTITY) {
			return null;
		}
		return (world, pos, currentState, entity) -> ((GdfBlockEntity) entity).tick(server);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isShiftKeyDown()) {
			if (!player.isCreative()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer editor && GdfConfigPayload.canEdit(editor, pos)
					&& level.getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
				ServerPlayNetworking.send(editor, gdf.beginEdit(editor));
			}
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer operator && level.getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
			return gdf.mount(operator) ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, pos, oldState, movedByPiston);
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
			gdf.updateRedstone(server);
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
			@Nullable Orientation orientation, boolean movedByPiston) {
		super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof GdfBlockEntity gdf) {
			gdf.updateRedstone(server);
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
