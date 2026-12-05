package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class EscalatorItem extends Item {
    private final Supplier<Block> step;
    private final Supplier<Block> side;

    public EscalatorItem(Supplier<Block> step, Supplier<Block> side) {
        super(new Properties());
        this.step = step;
        this.side = side;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Direction facing = context.getHorizontalDirection();
        BlockPos first = context.getClickedPos().relative(context.getClickedFace());
        BlockPos second = first.relative(facing.getClockWise());
        BlockState ahead = level.getBlockState(first.relative(facing));
        if (ahead.getBlock() instanceof EscalatorBlocks.Base
                && ahead.getValue(EscalatorBlocks.FACING) == facing.getOpposite()) {
            facing = facing.getOpposite();
            BlockPos swap = first;
            first = second;
            second = swap;
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        for (int index = 0; index < 2; index++) {
            BlockPos pos = index == 0 ? first : second;
            EscalatorBlocks.Side half = index == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT;
            plan.put(pos, step.get().defaultBlockState().setValue(EscalatorBlocks.FACING, facing)
                    .setValue(EscalatorBlocks.SIDE, half));
            plan.put(pos.above(), side.get().defaultBlockState().setValue(EscalatorBlocks.FACING, facing)
                    .setValue(EscalatorBlocks.SIDE, half));
        }
        for (BlockPos pos : plan.keySet()) {
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())
                    || !level.getBlockState(pos).canBeReplaced()) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                }
                return InteractionResult.FAIL;
            }
        }
        if (!level.isClientSide) {
            if (!BlockAssembly.place(level, plan)) {
                player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                return InteractionResult.FAIL;
            }
            if (!player.isCreative()) context.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
