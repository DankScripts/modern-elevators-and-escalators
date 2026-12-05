package mtr.port;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

public final class LiftLinkItem extends Item {
    private final boolean connector;

    public LiftLinkItem(boolean connector) {
        super(new Properties().stacksTo(1));
        this.connector = connector;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        if (!(level.getBlockEntity(clicked) instanceof LiftFloorData)
                && !(level.getBlockEntity(clicked) instanceof LiftBlockData device && device.kind != LiftBlockData.Kind.DOOR)) {
            return fail(context, "port.mtr.invalid_link");
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (context.getPlayer() == null) return InteractionResult.FAIL;
        CompoundTag data = context.getItemInHand().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!data.contains("pos")) {
            CustomData.update(DataComponents.CUSTOM_DATA, context.getItemInHand(), tag -> {
                tag.putLong("pos", clicked.asLong());
                tag.putString("mtr_dimension", level.dimension().location().toString());
            });
            context.getPlayer().displayClientMessage(Component.translatable(
                    level.getBlockEntity(clicked) instanceof LiftFloorData ? "port.mtr.select_controls" : "port.mtr.select_floor",
                    clicked.toShortString()), true);
            return InteractionResult.CONSUME;
        }
        BlockPos selected = BlockPos.of(data.getLong("pos"));
        CustomData.update(DataComponents.CUSTOM_DATA, context.getItemInHand(), tag -> {
            tag.remove("pos");
            tag.remove("mtr_dimension");
        });
        if (data.contains("mtr_dimension") && !data.getString("mtr_dimension").equals(level.dimension().location().toString())
                || !level.hasChunkAt(selected) || !level.mayInteract(context.getPlayer(), selected)
                || !level.mayInteract(context.getPlayer(), clicked)) {
            return fail(context, "port.mtr.invalid_link");
        }
        BlockPos floor = level.getBlockEntity(clicked) instanceof LiftFloorData ? clicked : selected;
        BlockPos controls = floor.equals(clicked) ? selected : clicked;
        if (!(level.getBlockEntity(floor) instanceof LiftFloorData)
                || !(level.getBlockEntity(controls) instanceof LiftBlockData device) || device.kind == LiftBlockData.Kind.DOOR) {
            return fail(context, "port.mtr.invalid_link");
        }
        if (device.kind == LiftBlockData.Kind.PANEL) {
            var state = level.getBlockState(controls);
            BlockPos root = LiftControlBlocks.Panel.root(controls, state);
            var across = state.getValue(LiftTrackBlock.FACING).getClockWise();
            for (int x = 0; x < LiftControlBlocks.Panel.width(state); x++) {
                if (level.getBlockEntity(root.relative(across, x)) instanceof LiftBlockData panel
                        && panel.kind == LiftBlockData.Kind.PANEL) panel.registerFloor(floor, connector);
            }
        } else device.registerFloor(floor, connector);
        context.getPlayer().displayClientMessage(Component.translatable(connector ? "port.mtr.linked" : "port.mtr.unlinked"), true);
        return InteractionResult.CONSUME;
    }

    private static InteractionResult fail(UseOnContext context, String key) {
        if (context.getPlayer() != null && !context.getLevel().isClientSide) {
            context.getPlayer().displayClientMessage(Component.translatable(key), true);
        }
        return InteractionResult.FAIL;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (tag.contains("pos")) tooltip.add(Component.translatable("tooltip.mtr.selected_block",
                BlockPos.of(tag.getLong("pos")).toShortString()).withStyle(ChatFormatting.GOLD));
    }
}
