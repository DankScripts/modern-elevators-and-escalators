package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

public class LiftTrackBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public LiftTrackBlock() {
        super(Properties.of().mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().strength(2));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction supportDirection = context.getClickedFace().getOpposite();
        Direction facing;
        if (supportDirection.getAxis() != Direction.Axis.Y) {
            facing = supportDirection;
        } else {
            BlockState support = context.getLevel().getBlockState(context.getClickedPos().relative(supportDirection));
            facing = support.getBlock() instanceof LiftTrackBlock ? support.getValue(FACING)
                    : context.getHorizontalDirection();
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                            CollisionContext context) {
        return BlockShapes.horizontalBox(6, 0, 0, 10, 16, 1, state.getValue(FACING));
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    public static final class Floor extends LiftTrackBlock implements EntityBlock {
        private final Supplier<BlockEntityType<LiftFloorData>> blockEntityType;

        public Floor(Supplier<BlockEntityType<LiftFloorData>> blockEntityType) {
            this.blockEntityType = blockEntityType;
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new LiftFloorData(blockEntityType.get(), pos, state);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!LiftControlBlocks.brush(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer serverPlayer) {
                if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), stack)) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("port.mtr.placement_blocked"), true);
                    return ItemInteractionResult.FAIL;
                }
                if (level.getBlockEntity(pos) instanceof LiftFloorData floor) LiftPackets.openFloorEditor(serverPlayer, floor);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
