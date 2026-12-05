package mtr.port;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.Commands;
import net.minecraftforge.event.RegisterCommandsEvent;

@Mod("mtr")
public final class ModernElevators {
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "mtr");

    public ModernElevators() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, LiftClientConfig.SPEC);
        LiftRegistries.register(bus);
        TABS.register("escalators_lifts", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.mtr.escalators_lifts"))
                .icon(() -> new ItemStack(LiftRegistries.ESCALATOR.get()))
                .displayItems((parameters, output) -> LiftRegistries.ITEMS.getEntries()
                        .forEach(item -> output.accept(item.get()))).build());
        TABS.register(bus);
        LiftPackets.register();
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::tick);
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::logout);
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::changedDimension);
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::respawn);
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::stopped);
        MinecraftForge.EVENT_BUS.addListener(ModernElevators::commands);
    }

    private static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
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
