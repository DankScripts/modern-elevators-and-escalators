package mtr.port;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public final class LiftMotionTest {
    @Test
    public void manualDoorControlsReverseClosingRestartDwellAndPreserveQueuedTravel() {
        var lift = new LiftMotion(0);
        lift.setDoorDwellSeconds(8);
        lift.requestInside(12);
        var route = lift.stops();
        for (int tick = 0; tick < 24; tick++) lift.tick();
        lift.controlDoors(0, false);
        for (int tick = 0; tick < 12; tick++) lift.tick();
        assertEquals(12, lift.doorValue(), "Manual close did not retain the normal animation");
        lift.controlDoors(0, true);
        assertEquals(12, lift.doorValue(), "Reversing doors jumped the animation");
        for (int tick = 0; tick < 12; tick++) lift.tick();
        assertEquals(24, lift.doorValue(), "Manual open failed to reverse closing doors");
        for (int tick = 0; tick < 100; tick++) lift.tick();
        lift.controlDoors(0, true);
        var restored = new LiftMotion(0);
        restored.setDoorDwellSeconds(8);
        restored.restore(lift.snapshot());
        for (int tick = 0; tick < 160; tick++) {
            lift.tick();
            restored.tick();
            assertEquals(24, lift.doorValue(), "Manual open did not restart the configured fully-open dwell");
            assertEquals(0, lift.position(), "Door controls moved the cabin with its doors open");
            assertEquals(route, lift.stops(), "Door controls changed the queued route");
            assertEquals(lift.snapshot(), restored.snapshot(), "Manual door state was lost during synchronization");
        }
        lift.tick();
        assertEquals(23, lift.doorValue(), "Manual open disabled automatic closing");
        for (int tick = 0; tick < 23; tick++) lift.tick();
        assertEquals(0, lift.doorValue());
        assertEquals(0, lift.position());
        lift.tick();
        assertTrue(lift.position() > 0, "Door control lost or indefinitely delayed the queued journey");
        var moving = lift.snapshot();
        assertThrows(IllegalArgumentException.class, () -> lift.controlDoors(0, true));
        assertThrows(IllegalArgumentException.class, () -> lift.controlDoors(0, false));
        assertEquals(moving, lift.snapshot(), "Rejected door control changed a moving cabin");
    }

    @Test
    public void emergencyStopHoldsItsExactPositionRejectsCallsAndResumesItsRoute() {
        var lift = new LiftMotion(-20);
        lift.requestInside(80);
        for (int tick = 0; tick < 180; tick++) lift.tick();
        assertTrue(lift.position() > -20 && lift.position() < 80);
        assertTrue(lift.snapshot().speed() > 0);
        double position = lift.position();
        var route = lift.stops();
        lift.setOutOfService(true);
        for (int tick = 0; tick < 300; tick++) assertTrue(lift.tick().isEmpty());
        assertEquals(position, lift.position(), "Emergency stop moved or snapped to a landing");
        assertEquals(0, lift.snapshot().speed());
        assertEquals(LiftMotion.Travel.NONE, lift.travel());
        assertEquals(0, lift.doorValue(), "Emergency stop opened cabin doors between floors");
        assertEquals(-1, lift.estimateCall(0, true));
        assertThrows(IllegalArgumentException.class, () -> lift.requestCall(0, true));
        assertThrows(IllegalArgumentException.class, () -> lift.requestInside(0));
        assertEquals(route, lift.stops(), "Rejected calls changed the suspended route");
        lift.setOutOfService(false);
        for (int tick = 0; tick < 1500 && !lift.stops().isEmpty(); tick++) lift.tick();
        assertEquals(80, lift.position());
        assertTrue(lift.stops().isEmpty());
    }

    @Test
    public void closesDoorsBeforeMovingAndServesEveryRequestedLanding() {
        var lift = new LiftMotion(-20);
        lift.requestInside(160);
        lift.requestInside(0);
        var arrivals = new ArrayList<Integer>();
        double fastest = 0;
        int openingTicks = 0;
        int closingTicks = 0;
        for (int tick = 0; tick < 1200; tick++) {
            var before = lift.snapshot();
            var arrival = lift.tick();
            var after = lift.snapshot();
            fastest = Math.max(fastest, after.speed());
            if (after.position() != before.position() && arrival.isEmpty()) {
                assertEquals(0, before.doorValue(), "Lift moved before its doors closed");
                assertEquals(0, after.doorValue(), "Lift moved with its doors open");
            }
            if (before.position() == -20 && after.position() == -20) {
                if (after.doorValue() > before.doorValue()) openingTicks++;
                if (after.doorValue() < before.doorValue()) closingTicks++;
            }
            arrival.ifPresent(floor -> {
                assertEquals(floor, lift.position(), "Lift overshot its landing");
                assertEquals(LiftMotion.Travel.NONE, lift.travel());
                arrivals.add(floor);
            });
        }
        assertEquals(List.of(0, 160), arrivals);
        assertEquals(24, openingTicks, "Door opening animation changed");
        assertEquals(24, closingTicks, "Door closing animation changed");
        assertEquals(1, fastest, "Lift did not attain the original maximum speed");
        assertEquals(0, lift.landingDoorValue(), "Idle doors did not close automatically");
        assertTrue(lift.stops().isEmpty());
    }

    @Test
    public void dwellsForFiveSecondsClosesIdleAndReopensOnRepeatedSameFloorCalls() {
        var lift = new LiftMotion(0);
        for (int tick = 0; tick < 24; tick++) lift.tick();
        assertEquals(24, lift.doorValue());
        for (int tick = 0; tick < 100; tick++) {
            lift.tick();
            assertEquals(24, lift.doorValue(), "Doors closed before five fully-open seconds");
        }
        lift.tick();
        assertEquals(23, lift.doorValue());
        lift.requestCall(0, true);
        lift.tick();
        assertEquals(24, lift.doorValue(), "Same-floor call failed to reverse closing doors");
        for (int tick = 0; tick < 80; tick++) lift.tick();
        lift.requestCall(0, true);
        var restored = new LiftMotion(0);
        restored.restore(lift.snapshot());
        for (int tick = 0; tick < 100; tick++) {
            lift.tick();
            restored.tick();
            assertEquals(24, lift.doorValue(), "Repeated call did not restart the dwell");
            assertEquals(lift.snapshot(), restored.snapshot(), "Dwell state was lost during synchronization");
        }
        for (int tick = 0; tick < 300; tick++) lift.tick();
        assertEquals(0, lift.doorValue(), "Doors remained open while idle");
        lift.requestInside(0);
        for (int tick = 0; tick < 24; tick++) lift.tick();
        assertEquals(24, lift.doorValue(), "Cabin same-floor request failed to reopen idle doors");
        assertEquals(0, lift.position());
        assertTrue(lift.stops().isEmpty());
    }

    @Test
    public void honorsEachCabsConfiguredDwellAndRejectsInvalidTimers() {
        for (int seconds : new int[] {3, 5, 8, 10, 20}) {
            var lift = new LiftMotion(0);
            lift.setDoorDwellSeconds(seconds);
            for (int tick = 0; tick < 24; tick++) lift.tick();
            for (int tick = 0; tick < seconds * 20; tick++) {
                lift.tick();
                assertEquals(24, lift.doorValue(), seconds + "-second timer closed early");
            }
            lift.tick();
            assertEquals(23, lift.doorValue(), seconds + "-second timer did not start closing on time");
        }
        var lift = new LiftMotion(0);
        assertThrows(IllegalArgumentException.class, () -> lift.setDoorDwellSeconds(2));
        assertThrows(IllegalArgumentException.class, () -> lift.setDoorDwellSeconds(21));
        assertEquals(5, lift.doorDwellSeconds());
    }

    @Test
    public void snapshotResumesAnInFlightJourneyWithoutDriftOrLostCalls() {
        var original = new LiftMotion(64);
        original.requestInside(-40);
        for (int tick = 0; tick < 150; tick++) original.tick();
        assertTrue(original.snapshot().speed() > 0);
        assertEquals(LiftMotion.Travel.DOWN, original.travel());
        var resumed = new LiftMotion(0);
        resumed.restore(original.snapshot());
        int estimate = resumed.estimateCall(12, false);
        assertEquals(Math.abs((int) Math.round(resumed.position()) - 12), estimate,
                "Hall dispatch must use the original nearest-floor rounding");
        assertEquals(original.stops(), resumed.stops(), "Dispatch estimate changed the journey");
        assertEquals(estimate, resumed.requestCall(12, false));
        original.requestCall(12, false);
        var arrivals = new ArrayList<Integer>();
        for (int tick = 0; tick < 1000; tick++) {
            var originalArrival = original.tick();
            var resumedArrival = resumed.tick();
            assertEquals(originalArrival, resumedArrival);
            assertEquals(original.snapshot(), resumed.snapshot(), "Restored journey diverged");
            originalArrival.ifPresent(arrivals::add);
        }
        assertEquals(List.of(12, -40), arrivals);
    }

    @Test
    public void rejectsMalformedSynchronizationWithoutDamagingTheCurrentJourney() {
        var lift = new LiftMotion(0);
        lift.requestInside(8);
        var before = lift.snapshot();
        assertThrows(IllegalArgumentException.class, () -> new LiftMotion.Snapshot(
                Double.NaN, 0, LiftMotion.Travel.NONE, true, 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new LiftMotion.Snapshot(
                0, 0.5, LiftMotion.Travel.UP, false, 1, before.stops()));
        assertThrows(IllegalArgumentException.class, () -> new LiftMotion.Snapshot(
                0, 0, LiftMotion.Travel.NONE, true, Float.NaN, before.stops()));
        assertEquals(before, lift.snapshot());
    }
}
