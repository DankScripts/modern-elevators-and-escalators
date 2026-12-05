package mtr.port;

import net.minecraftforge.data.event.GatherDataEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.core.LauncherConfig;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.jupiter.engine.JupiterTestEngine;

import java.io.PrintWriter;

@Mod.EventBusSubscriber(modid = "mtr", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeTestRunner {
    @SubscribeEvent
    public static void test(GatherDataEvent event) {
        var listener = new SummaryGeneratingListener();
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(ForgeTestRunner.class.getClassLoader());
            LauncherFactory.create(LauncherConfig.builder().enableTestEngineAutoRegistration(false)
                    .addTestEngines(new JupiterTestEngine()).build())
                    .execute(LauncherDiscoveryRequestBuilder.request()
                            .selectors(DiscoverySelectors.selectPackage("mtr.port")).build(), listener);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
        var summary = listener.getSummary();
        var output = new PrintWriter(System.out, true);
        summary.printTo(output);
        summary.printFailuresTo(output);
        if (summary.getTestsFoundCount() != 40 || summary.getTestsSucceededCount() != 40
                || summary.getTestsFailedCount() != 0) {
            throw new IllegalStateException("Forge regressions did not complete all 40 tests successfully");
        }
        com.mojang.logging.LogUtils.getLogger().info("All 40 Forge regression tests passed");
    }
}
