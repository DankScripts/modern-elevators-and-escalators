package mtr.port;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.Commands;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod("mtr")
public final class ModernElevators {
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "mtr");

    public ModernElevators(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, LiftClientConfig.SPEC);
        LiftRegistries.register(bus);
        TABS.register("escalators_lifts", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.mtr.escalators_lifts"))
                .icon(() -> new ItemStack(LiftRegistries.ESCALATOR.get()))
                .displayItems((parameters, output) -> LiftRegistries.ITEMS.getEntries()
                        .forEach(item -> output.accept(item.get()))).build());
        TABS.register(bus);
        bus.addListener(LiftPackets::register);
        NeoForge.EVENT_BUS.addListener(ModernElevators::tick);
        NeoForge.EVENT_BUS.addListener(ModernElevators::logout);
        NeoForge.EVENT_BUS.addListener(ModernElevators::changedDimension);
        NeoForge.EVENT_BUS.addListener(ModernElevators::respawn);
        NeoForge.EVENT_BUS.addListener(ModernElevators::stopped);
        NeoForge.EVENT_BUS.addListener(ModernElevators::commands);
    }

    private static void tick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LiftWorldData data = LiftWorldData.get(level);
            data.tick();
            LiftRiding.tick(level, data);
            LiftPackets.synchronize(level, data);
        }
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LiftRiding.release(player, false);
        LiftPackets.closeEditor(event.getEntity().getUUID());
    }

    private static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LiftRiding.release(player, true);
        LiftPackets.closeEditor(event.getEntity().getUUID());
    }

    private static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LiftRiding.release(player, true);
        LiftPackets.closeEditor(event.getEntity().getUUID());
    }

    private static void stopped(ServerStoppedEvent event) {
        LiftRiding.clear();
        LiftPackets.clear();
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mtr")
                .then(Commands.literal("resetmovement").executes(context -> {
                    LiftPackets.resetMovement(context.getSource().getPlayerOrException());
                    context.getSource().sendSuccess(() -> Component.translatable("port.mtr.movement_reset"), false);
                    return 1;
                })));
    }
}
