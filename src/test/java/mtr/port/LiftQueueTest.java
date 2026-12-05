package mtr.port;

import java.util.List;
import org.junit.jupiter.api.Test;

public final class LiftQueueTest {
    @Test
    public void preservesOriginalDispatchOrder() {
        main(new String[0]);
    }

    public static void main(String[] args) {
        LiftQueue queue = new LiftQueue();
        queue.requestInside(0, true, 30);
        queue.requestInside(5, true, 15);
        check(queue.stops().equals(List.of(new LiftQueue.Stop(15, true), new LiftQueue.Stop(30, true))),
                "A same-direction request must be served on the way");
        check(queue.requestInside(5, true, 15) == -1, "Duplicate request must not be queued");
        int count = queue.stops().size();
        check(queue.estimateCall(5, true, 20, true) == 15, "Dispatch estimate must include the planned route");
        check(queue.stops().size() == count, "Estimating a hall call must not change its queue");
        queue.requestCall(5, true, 20, false);
        check(queue.stops().get(queue.stops().size() - 1).equals(new LiftQueue.Stop(20, false)),
                "Opposite-direction call must wait for the return trip");
        LiftQueue restored = new LiftQueue();
        restored.restore(queue.stops());
        while (queue.target().isPresent()) {
            check(queue.target().equals(restored.target()), "Restored queue changed service order");
            queue.arrived();
            restored.arrived();
        }
        check(restored.target().isEmpty(), "Queue did not drain");
        check(queue.requestInside(-40, false, -40) == 0 && queue.target().isEmpty(),
                "Requesting the current basement landing must not start a trip");
        queue.requestInside(-40, false, -100);
        queue.requestInside(-45, false, -60);
        check(queue.target().orElseThrow() == -60, "Basement requests lost descending service order");
        System.out.println("PASS: lift dispatch ordering, directional calls, deduplication and restoration");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
