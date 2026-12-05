package mtr.port;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class ModernElevators implements ModInitializer {
    @Override
    public void onInitialize() {
        LiftRegistries.register();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                ResourceLocation.fromNamespaceAndPath("mtr", "escalators_lifts"), FabricItemGroup.builder()
                        .title(Component.translatable("itemGroup.mtr.escalators_lifts"))
                        .icon(() -> new ItemStack(LiftRegistries.ESCALATOR.get()))
                        .displayItems((parameters, output) -> LiftRegistries.ITEMS.forEach(output::accept)).build());
        LiftPackets.register();
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            LiftWorldData data = LiftWorldData.get(level);
            data.tick();
            LiftRiding.tick(level, data);
            LiftPackets.synchronize(level, data);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> release(handler.player, false));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!ServerPlayNetworking.canSend(handler.player, LiftPackets.State.TYPE)
                    || !ServerPlayNetworking.canSend(handler.player, LiftPackets.Editor.TYPE)) {
                handler.disconnect(Component.literal("Modern Elevators and Escalators requires a compatible Fabric client mod."));
            }
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> release(player, true));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, player, alive) -> release(player, true));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LiftRiding.clear();
            LiftPackets.clear();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("mtr")
                        .then(Commands.literal("resetmovement").executes(context -> {
                            LiftPackets.resetMovement(context.getSource().getPlayerOrException());
                            context.getSource().sendSuccess(() -> Component.translatable("port.mtr.movement_reset"), false);
                            return 1;
                        }))));
    }

    private static void release(ServerPlayer player, boolean restore) {
        LiftRiding.release(player, restore);
        LiftPackets.closeEditor(player.getUUID());
    }
}
