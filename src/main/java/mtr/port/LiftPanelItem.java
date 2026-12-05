package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;

final class LiftPanelItem extends BlockItem {
    LiftPanelItem(Block block) { super(block, new Properties()); }

    @Override public InteractionResult place(BlockPlaceContext context) {
        var level = context.getLevel();
        var player = context.getPlayer();
        BlockState state = getBlock().getStateForPlacement(context);
        if (state == null || !context.canPlace() || !canPlace(context, state)) return InteractionResult.FAIL;
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < LiftControlBlocks.Panel.width(state); x++) {
            BlockPos pos = context.getClickedPos().relative(context.getHorizontalDirection().getClockWise(), x);
            BlockState part = state.setValue(EscalatorBlocks.SIDE, x == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT);
            if (part.hasProperty(LiftControlBlocks.ODD)) part = part.setValue(LiftControlBlocks.ODD, x == 1);
            if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getBlockState(pos).canBeReplaced(BlockPlaceContext.at(context, pos, context.getClickedFace()))
                    || player != null && (!level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))) {
                if (player != null) player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                return InteractionResult.FAIL;
            }
            plan.put(pos, part);
        }
        if (!level.isClientSide && !BlockAssembly.place(level, plan)) {
            if (player != null) player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            updateCustomBlockEntityTag(context.getClickedPos(), level, player, context.getItemInHand(), state);
            var sound = state.getSoundType(level, context.getClickedPos(), player);
            level.playSound(null, context.getClickedPos(), sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
            level.gameEvent(net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE, context.getClickedPos(),
                    net.minecraft.world.level.gameevent.GameEvent.Context.of(player, state));
            if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
