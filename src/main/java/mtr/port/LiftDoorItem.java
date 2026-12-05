package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.LinkedHashMap;
import java.util.function.Supplier;

public final class LiftDoorItem extends Item {
    private final Supplier<? extends LiftDoorBlock> door;

    public LiftDoorItem(Supplier<? extends LiftDoorBlock> door) {
        super(new Properties());
        this.door = door;
    }

    @Override public InteractionResult useOn(UseOnContext use) {
        BlockPlaceContext context = new BlockPlaceContext(use);
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos origin = context.getClickedPos();
        Direction facing = context.getHorizontalDirection();
        BlockState base = door.get().defaultBlockState().setValue(LiftTrackBlock.FACING, facing);
        int width = LiftControlBlocks.Panel.width(base);
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < 2; y++) {
                BlockPos pos = origin.relative(facing.getClockWise(), x).above(y);
                BlockState state = level.getBlockState(pos);
                if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !state.canBeReplaced(context) || player != null && (!level.mayInteract(player, pos)
                        || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))) {
                    if (player != null) player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                    return InteractionResult.FAIL;
                }
                BlockState part = base.setValue(EscalatorBlocks.SIDE, x == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT)
                        .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, y == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                if (part.hasProperty(LiftControlBlocks.ODD)) part = part.setValue(LiftControlBlocks.ODD, x == 1);
                plan.put(pos, part);
            }
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!BlockAssembly.place(level, plan)) {
            if (player != null) player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
            return InteractionResult.FAIL;
        }
        if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
