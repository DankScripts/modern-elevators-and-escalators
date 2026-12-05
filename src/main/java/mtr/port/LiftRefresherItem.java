package mtr.port;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

public final class LiftRefresherItem extends Item {
    public LiftRefresherItem() {
        super(new Properties().stacksTo(1));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof LiftTrackBlock)) {
            if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                    Component.translatable("gui.mtr.lift_track_required"), true);
            return InteractionResult.FAIL;
        }
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (!context.getLevel().mayInteract(player, context.getClickedPos())
                    || !player.mayUseItemAt(context.getClickedPos(), Direction.UP, context.getItemInHand())) {
                player.displayClientMessage(Component.translatable("port.mtr.placement_blocked"), true);
                return InteractionResult.FAIL;
            }
            try {
                LiftCab cab = LiftWorldData.get(player.serverLevel()).refresh(context.getClickedPos());
                LiftPackets.openCabEditor(player, cab, context.getClickedPos());
            } catch (IllegalArgumentException exception) {
                player.displayClientMessage(Component.translatable(exception.getMessage()), true);
                return InteractionResult.FAIL;
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
