package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.function.Supplier;

public abstract class LiftDoorBlock extends LiftControlBlocks.Device {
    public static final BooleanProperty END = BooleanProperty.create("end");
    private final Supplier<Item> placementItem;

    protected LiftDoorBlock(Supplier<BlockEntityType<LiftBlockData>> type, Supplier<Item> placementItem) {
        super(type, LiftBlockData.Kind.DOOR, 0);
        this.placementItem = placementItem;
        BlockState state = stateDefinition.any().setValue(LiftTrackBlock.FACING, Direction.NORTH)
                .setValue(EscalatorBlocks.SIDE, EscalatorBlocks.Side.LEFT)
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER)
                .setValue(END, false).setValue(LiftControlBlocks.TEMP, false)
                .setValue(LiftControlBlocks.UNLOCKED, false);
        if (state.hasProperty(LiftControlBlocks.ODD)) state = state.setValue(LiftControlBlocks.ODD, false);
        registerDefaultState(state);
    }

    @Override public Item asItem() {
        return placementItem.get();
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return BlockShapes.horizontalBox(0, 0, 0, 16, 16, 4, state.getValue(LiftTrackBlock.FACING));
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                     CollisionContext ctx) {
        return level.getBlockEntity(pos) instanceof LiftBlockData data && data.isOpen()
                ? Shapes.empty() : getShape(state, level, pos, ctx);
    }

    @Override protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Direction across = state.getValue(LiftTrackBlock.FACING).getClockWise();
        Direction partner = state.getValue(EscalatorBlocks.SIDE) == EscalatorBlocks.Side.LEFT ? across : across.getOpposite();
        boolean center = state.hasProperty(LiftControlBlocks.ODD) && state.getValue(LiftControlBlocks.ODD);
        Direction vertical = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                ? Direction.UP : Direction.DOWN;
        boolean required = direction == vertical || direction == partner || center && direction == partner.getOpposite();
        return required && !neighbor.is(this) ? Blocks.AIR.defaultBlockState() : state;
    }

    public static BlockPos root(BlockPos pos, BlockState state) {
        BlockPos bottom = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
        return LiftControlBlocks.Panel.root(bottom, state);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockPos root = root(pos, state);
            if (!root.equals(pos)) level.setBlock(root, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                                        BlockPos pos, Player player, InteractionHand hand,
                                                        BlockHitResult hit) {
        if (!LiftControlBlocks.brush(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel serverLevel) {
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), stack)) {
                player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                return ItemInteractionResult.FAIL;
            }
            try {
                var cab = LiftWorldData.get(serverLevel).toggleServiceAtDoor(pos);
                if (cab.isPresent()) {
                    player.displayClientMessage(Component.translatable(cab.get().motion.isOutOfService()
                            ? "port.mtr.emergency_stopped" : "port.mtr.service_restored"), true);
                    return ItemInteractionResult.CONSUME;
                }
            } catch (IllegalArgumentException exception) {
                player.displayClientMessage(Component.translatable("port.mtr.command_rejected", exception.getMessage()), true);
                return ItemInteractionResult.FAIL;
            }
            boolean unlocked = !state.getValue(LiftControlBlocks.UNLOCKED);
            BlockPos root = root(pos, state);
            Direction across = state.getValue(LiftTrackBlock.FACING).getClockWise();
            for (int x = 0; x < LiftControlBlocks.Panel.width(state); x++) {
                for (int y = 0; y < 2; y++) {
                    BlockPos part = root.relative(across, x).above(y);
                    BlockState original = level.getBlockState(part);
                    if (original.is(this)) {
                        level.setBlock(part, original.setValue(LiftControlBlocks.UNLOCKED, unlocked), Block.UPDATE_ALL);
                        if (!unlocked && level.getBlockEntity(part) instanceof LiftBlockData data) data.setOpen(0);
                    }
                }
            }
            player.displayClientMessage(Component.translatable(unlocked
                    ? "gui.mtr.psd_apg_door_unlocked" : "gui.mtr.psd_apg_door_locked"), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    public static final class Even extends LiftDoorBlock {
        public Even(Supplier<BlockEntityType<LiftBlockData>> type, Supplier<Item> item) { super(type, item); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(END, LiftTrackBlock.FACING, BlockStateProperties.DOUBLE_BLOCK_HALF,
                    EscalatorBlocks.SIDE, LiftControlBlocks.TEMP, LiftControlBlocks.UNLOCKED);
        }
    }

    public static final class Odd extends LiftDoorBlock {
        public Odd(Supplier<BlockEntityType<LiftBlockData>> type, Supplier<Item> item) { super(type, item); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(END, LiftTrackBlock.FACING, BlockStateProperties.DOUBLE_BLOCK_HALF,
                    EscalatorBlocks.SIDE, LiftControlBlocks.TEMP, LiftControlBlocks.UNLOCKED, LiftControlBlocks.ODD);
        }
    }
}
