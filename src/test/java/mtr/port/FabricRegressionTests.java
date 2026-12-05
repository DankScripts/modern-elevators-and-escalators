package mtr.port;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

public final class FabricRegressionTests implements FabricGameTest {
    @GameTest(template = "fabric-gametest-api-v1:empty", timeoutTicks = 2000)
    public void regressions(GameTestHelper helper) {
        LiftClientConfig.load();
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectPackage("mtr.port"))
                .build();
        var summary = new SummaryGeneratingListener();
        var launcher = LauncherFactory.create();
        launcher.registerTestExecutionListeners(summary);
        launcher.execute(request);
        var result = summary.getSummary();
        if (result.getTestsSucceededCount() != 25 || result.getTestsFailedCount() != 0) {
            StringBuilder errors = new StringBuilder("Expected 25 passing server regression tests, got ")
                    .append(result.getTestsSucceededCount()).append(" passed, ")
                    .append(result.getTestsFailedCount()).append(" failed");
            result.getFailures().forEach(failure -> errors.append("\n")
                    .append(failure.getTestIdentifier().getDisplayName()).append(": ")
                    .append(failure.getException()));
            throw new IllegalStateException(errors.toString());
        }
        helper.succeed();
    }
}
