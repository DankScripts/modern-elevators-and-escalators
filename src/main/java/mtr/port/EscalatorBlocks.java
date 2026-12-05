package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Original MTR 3.1.6 escalator shapes, assembly and three-state brush control.
 * Copyright (c) 2022 Jonathan Ho. Distributed under the MIT license.
 */
public final class EscalatorBlocks {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);
    public static final EnumProperty<Orientation> ORIENTATION = EnumProperty.create("orientation", Orientation.class);
    public static final BooleanProperty DIRECTION = BooleanProperty.create("direction");
    public static final BooleanProperty STATUS = BooleanProperty.create("status");

    private EscalatorBlocks() {}

    public enum Side implements StringRepresentable {
        LEFT, RIGHT;

        @Override public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Orientation implements StringRepresentable {
        LANDING_BOTTOM, LANDING_TOP, FLAT, SLOPE, TRANSITION_BOTTOM, TRANSITION_TOP;

        @Override public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public abstract static class Base extends Block {
        private final Supplier<Item> placementItem;

        protected Base(Supplier<Item> placementItem) {
            super(Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .requiresCorrectToolForDrops().strength(2).noOcclusion().pushReaction(PushReaction.BLOCK));
            this.placementItem = placementItem;
        }

        @Override public Item asItem() {
            return placementItem.get();
        }

        @Override public BlockState rotate(BlockState state, Rotation rotation) {
            return state;
        }

        @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                   LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
            if (sideDirection(state) == direction && !neighbor.is(this)) {
                return Blocks.AIR.defaultBlockState();
            }
            return state.setValue(ORIENTATION, orientation(level, pos, state));
        }

        protected Orientation orientation(BlockGetter level, BlockPos pos, BlockState state) {
            Direction facing = state.getValue(FACING);
            BlockPos ahead = pos.relative(facing);
            BlockPos behind = pos.relative(facing.getOpposite());
            boolean aheadSame = level.getBlockState(ahead).is(this);
            boolean aheadUp = level.getBlockState(ahead.above()).is(this);
            boolean behindSame = level.getBlockState(behind).is(this);
            boolean behindDown = level.getBlockState(behind.below()).is(this);
            if (aheadSame && behindSame) return Orientation.FLAT;
            if (aheadUp && behindDown) return Orientation.SLOPE;
            if (aheadUp && behindSame) return Orientation.TRANSITION_BOTTOM;
            if (aheadSame && behindDown) return Orientation.TRANSITION_TOP;
            return behindSame ? Orientation.LANDING_TOP : Orientation.LANDING_BOTTOM;
        }

        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                         CollisionContext context) {
            Orientation orientation = orientation(level, pos, state);
            return orientation == Orientation.SLOPE || orientation == Orientation.TRANSITION_TOP
                    ? Shapes.or(box(0, 0, 0, 16, 8, 16),
                    BlockShapes.horizontalBox(0, 8, 0, 16, 15, 8, state.getValue(FACING)))
                    : Shapes.block();
        }
    }

    public static final class Step extends Base {
        private static final VoxelShape[] RAMPS = rampShapes();

        private static VoxelShape[] rampShapes() {
            VoxelShape[] result = new VoxelShape[4];
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                VoxelShape ramp = Shapes.empty();
                // Keep the surface inside the block so riders continue receiving its movement impulse.
                for (int i = 0; i < 32; i++) {
                    ramp = Shapes.or(ramp, BlockShapes.horizontalBox(0, 0, 15.5 - i * 0.5, 16,
                            0.016 + 15.968 * i / 31.0, 16 - i * 0.5, facing));
                }
                result[facing.get2DDataValue()] = ramp.optimize();
            }
            return result;
        }

        public Step(Supplier<Item> placementItem) {
            super(placementItem);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                    .setValue(SIDE, Side.LEFT).setValue(ORIENTATION, Orientation.LANDING_BOTTOM)
                    .setValue(DIRECTION, false).setValue(STATUS, true));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, SIDE, ORIENTATION, DIRECTION, STATUS);
        }

        @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                   LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
            return direction == Direction.UP && !(neighbor.getBlock() instanceof SideBlock)
                    ? Blocks.AIR.defaultBlockState()
                    : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
        }

        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
            if (!level.isClientSide && player.isCreative() && state.getValue(SIDE) == Side.RIGHT) {
                level.setBlock(pos.relative(sideDirection(state)), Blocks.AIR.defaultBlockState(), 35);
            }
            return super.playerWillDestroy(level, pos, state, player);
        }

        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                         CollisionContext context) {
            Orientation orientation = state.getValue(ORIENTATION);
            if (orientation == Orientation.SLOPE || orientation == Orientation.TRANSITION_TOP) {
                return RAMPS[state.getValue(FACING).get2DDataValue()];
            }
            return orientation == Orientation.FLAT || orientation == Orientation.TRANSITION_BOTTOM
                    ? box(0, 0, 0, 16, 15, 16) : box(1, 0, 1, 15, 15, 15);
        }

        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
            if (state.getValue(STATUS)) {
                Direction facing = state.getValue(FACING);
                double speed = state.getValue(DIRECTION) ? 0.1F : -0.1F;
                if (entity instanceof LivingEntity) {
                    // A rider can overlap several steps; limit their combined belt impulse, not their own speed.
                    var velocity = entity.getDeltaMovement();
                    double sign = state.getValue(DIRECTION) ? 1 : -1;
                    double along = sign * (velocity.x * facing.getStepX() + velocity.z * facing.getStepZ());
                    speed = sign * Math.min(0.21, Math.max(0, 0.42 - along));
                }
                entity.push(facing.getStepX() * speed, 0, facing.getStepZ() * speed);
            }
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                                            BlockPos pos, Player player, InteractionHand hand,
                                                            BlockHitResult hit) {
            if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("mtr:brush")) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide && hand == InteractionHand.MAIN_HAND) {
                boolean direction = state.getValue(DIRECTION);
                boolean running = state.getValue(STATUS);
                updateConnected(level, pos, state.getValue(FACING), !running, !running || direction);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        private void updateConnected(Level level, BlockPos start, Direction facing, boolean direction, boolean running) {
            Set<BlockPos> visited = new HashSet<>();
            ArrayDeque<BlockPos> pending = new ArrayDeque<>();
            pending.add(start);
            while (!pending.isEmpty()) {
                BlockPos pos = pending.removeFirst();
                if (!visited.add(pos) || !level.hasChunkAt(pos)) continue;
                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof Step) || state.getValue(FACING) != facing) continue;
                level.setBlock(pos, state.setValue(DIRECTION, direction).setValue(STATUS, running), 3);
                pending.add(pos.relative(sideDirection(state)));
                for (Direction offset : new Direction[] {facing, facing.getOpposite()}) {
                    BlockPos next = pos.relative(offset);
                    pending.add(next);
                    pending.add(next.above());
                    pending.add(next.below());
                }
            }
        }

        @Override public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float distance) {
            super.fallOn(level, state, pos, entity, 0);
        }
    }

    public static final class SideBlock extends Base {
        public SideBlock(Supplier<Item> placementItem) {
            super(placementItem);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                    .setValue(SIDE, Side.LEFT).setValue(ORIENTATION, Orientation.LANDING_BOTTOM));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, SIDE, ORIENTATION);
        }

        @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                   LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
            return direction == Direction.DOWN && !(neighbor.getBlock() instanceof Step)
                    ? Blocks.AIR.defaultBlockState()
                    : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                                CollisionContext context) {
            Orientation orientation = orientation(level, pos, state);
            boolean right = state.getValue(SIDE) == Side.RIGHT;
            return BlockShapes.horizontalBox(right ? 12 : 0, 0, orientation == Orientation.LANDING_TOP ? 8 : 0,
                    right ? 16 : 4, 16, orientation == Orientation.LANDING_BOTTOM ? 8 : 16,
                    state.getValue(FACING));
        }

        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                                         CollisionContext context) {
            return Shapes.join(getShape(state, level, pos, context),
                    super.getCollisionShape(state, level, pos, context), BooleanOp.AND);
        }

        @Override protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos,
                                                      CollisionContext context) {
            return Shapes.empty();
        }

        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
            if (!level.isClientSide && player.isCreative()) {
                BlockPos base = pos.below();
                if (state.getValue(SIDE) == Side.RIGHT) base = base.relative(sideDirection(state));
                level.setBlock(base, Blocks.AIR.defaultBlockState(), 35);
            }
            return super.playerWillDestroy(level, pos, state, player);
        }
    }

    public static Direction sideDirection(BlockState state) {
        Direction facing = state.getValue(FACING);
        return state.getValue(SIDE) == Side.LEFT ? facing.getClockWise() : facing.getCounterClockWise();
    }

}
