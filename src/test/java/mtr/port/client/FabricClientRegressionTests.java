package mtr.port.client;

import net.fabricmc.api.ClientModInitializer;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

public final class FabricClientRegressionTests implements ClientModInitializer {
    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("mtr.clientRegression")) return;
        var request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(LiftGeometryTest.class))
                .build();
        var summary = new SummaryGeneratingListener();
        var launcher = LauncherFactory.create();
        launcher.registerTestExecutionListeners(summary);
        launcher.execute(request);
        var result = summary.getSummary();
        if (result.getTestsSucceededCount() != 15 || result.getTestsFailedCount() != 0) {
            System.err.println("Expected 15 passing client regression tests, got "
                    + result.getTestsSucceededCount() + " passed, " + result.getTestsFailedCount() + " failed");
            result.getFailures().forEach(failure -> failure.getException().printStackTrace());
            System.exit(1);
        }
        System.out.println("PASS: 15 Fabric client regression tests");
        System.exit(0);
    }
}
