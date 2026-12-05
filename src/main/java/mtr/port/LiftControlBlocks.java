package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

public final class LiftControlBlocks {
    public static final BooleanProperty UNLOCKED = BooleanProperty.create("unlocked");
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty TEMP = BooleanProperty.create("temp");
    public static final BooleanProperty ODD = BooleanProperty.create("odd");

    private LiftControlBlocks() {}

    public static boolean brush(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("mtr:brush");
    }

    public static boolean linker(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return id.equals("mtr:lift_buttons_link_connector") || id.equals("mtr:lift_buttons_link_remover");
    }

    public abstract static class Device extends Block implements EntityBlock {
        private final Supplier<BlockEntityType<LiftBlockData>> type;
        public final LiftBlockData.Kind kind;

        protected Device(Supplier<BlockEntityType<LiftBlockData>> type, LiftBlockData.Kind kind, int light) {
            super(Properties.of().mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().strength(2)
                    .noOcclusion().lightLevel(state -> light).pushReaction(PushReaction.BLOCK));
            this.type = type;
            this.kind = kind;
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new LiftBlockData(type.get(), pos, state, kind);
        }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                                BlockEntityType<T> actualType) {
            return actualType != type.get() ? null : (world, pos, blockState, entity) -> {
                if (entity instanceof LiftBlockData data) {
                    if (world.isClientSide) LiftBlockData.clientTick(world, pos, blockState, data);
                    else LiftBlockData.serverTick(world, pos, blockState, data);
                }
            };
        }
    }

    public static final class Buttons extends Device {
        public Buttons(Supplier<BlockEntityType<LiftBlockData>> type) {
            super(type, LiftBlockData.Kind.BUTTONS, 0);
            registerDefaultState(stateDefinition.any().setValue(LiftTrackBlock.FACING, Direction.NORTH)
                    .setValue(UNLOCKED, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LiftTrackBlock.FACING, UNLOCKED);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(LiftTrackBlock.FACING, context.getHorizontalDirection());
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return BlockShapes.horizontalBox(4, 0, 0, 12, 16, 1, state.getValue(LiftTrackBlock.FACING));
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                                            BlockPos pos, Player player, InteractionHand hand,
                                                            BlockHitResult hit) {
            if (linker(stack)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
            if (brush(stack)) {
                if (!level.isClientSide && hand == InteractionHand.MAIN_HAND) {
                    boolean unlocked = !state.getValue(UNLOCKED);
                    level.setBlock(pos, state.setValue(UNLOCKED, unlocked), Block.UPDATE_ALL);
                    player.displayClientMessage(Component.translatable(unlocked
                            ? "gui.mtr.lift_buttons_unlocked" : "gui.mtr.lift_buttons_locked"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            if (!state.getValue(UNLOCKED)) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("port.mtr.call_station_locked"), true);
                }
                return InteractionResult.FAIL;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                if (!LiftWorldData.get(serverPlayer.serverLevel()).call(pos, hit.getLocation().y - Math.floor(hit.getLocation().y) > 0.25)) {
                    player.displayClientMessage(Component.translatable("port.mtr.no_linked_lift"), true);
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    public abstract static class Panel extends Device {
        public final boolean flat;

        protected Panel(Supplier<BlockEntityType<LiftBlockData>> type, boolean flat) {
            super(type, LiftBlockData.Kind.PANEL, 5);
            this.flat = flat;
            BlockState state = stateDefinition.any().setValue(LiftTrackBlock.FACING, Direction.NORTH)
                    .setValue(EscalatorBlocks.SIDE, EscalatorBlocks.Side.LEFT);
            if (state.hasProperty(ODD)) state = state.setValue(ODD, false);
            if (state.hasProperty(TEMP)) state = state.setValue(TEMP, false).setValue(LEFT, false);
            registerDefaultState(state);
        }

        public static int width(BlockState state) {
            return state.hasProperty(ODD) ? 3 : 2;
        }

        public static BlockPos root(BlockPos pos, BlockState state) {
            int offset = state.getValue(EscalatorBlocks.SIDE) == EscalatorBlocks.Side.LEFT ? 0
                    : state.hasProperty(ODD) && !state.getValue(ODD) ? 2 : 1;
            return pos.relative(state.getValue(LiftTrackBlock.FACING).getCounterClockWise(), offset);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(LiftTrackBlock.FACING, context.getHorizontalDirection());
            for (int x = 1; x < width(state); x++) {
                BlockPos pos = context.getClickedPos().relative(context.getHorizontalDirection().getClockWise(), x);
                if (!context.getLevel().getWorldBorder().isWithinBounds(pos)
                        || !context.getLevel().getBlockState(pos).canBeReplaced(context)
                        || context.getPlayer() != null && !context.getPlayer().mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())) {
                    if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                            Component.translatable("port.mtr.placement_blocked"), true);
                    return null;
                }
            }
            return state;
        }

        @Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                    LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
            Direction across = state.getValue(LiftTrackBlock.FACING).getClockWise();
            Direction partner = state.getValue(EscalatorBlocks.SIDE) == EscalatorBlocks.Side.LEFT ? across : across.getOpposite();
            boolean center = state.hasProperty(ODD) && state.getValue(ODD);
            return (direction == partner || center && direction == partner.getOpposite()) && !neighbor.is(this)
                    ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
            if (!level.isClientSide && player.isCreative()) {
                BlockPos root = root(pos, state);
                if (!root.equals(pos)) level.setBlock(root, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            return super.playerWillDestroy(level, pos, state, player);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return BlockShapes.horizontalBox(0, 0, 0, 16, 16, flat ? 1 : 4, state.getValue(LiftTrackBlock.FACING));
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                                            BlockPos pos, Player player, InteractionHand hand,
                                                            BlockHitResult hit) {
            return linker(stack) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
    }

    public static final class PanelEven1 extends Panel {
        public PanelEven1(Supplier<BlockEntityType<LiftBlockData>> type) { super(type, false); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LiftTrackBlock.FACING, EscalatorBlocks.SIDE, LEFT, TEMP);
        }
    }

    public static final class PanelOdd1 extends Panel {
        public PanelOdd1(Supplier<BlockEntityType<LiftBlockData>> type) { super(type, false); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LiftTrackBlock.FACING, EscalatorBlocks.SIDE, ODD);
        }
    }

    public static final class PanelEven2 extends Panel {
        public PanelEven2(Supplier<BlockEntityType<LiftBlockData>> type) { super(type, true); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LiftTrackBlock.FACING, EscalatorBlocks.SIDE);
        }
    }

    public static final class PanelOdd2 extends Panel {
        public PanelOdd2(Supplier<BlockEntityType<LiftBlockData>> type) { super(type, true); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LiftTrackBlock.FACING, EscalatorBlocks.SIDE, ODD);
        }
    }
}
