package mtr.port;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Direction-aware dispatch from MTR 3.1.6 LiftInstructions.
 * Copyright (c) 2022 Jonathan Ho. Distributed under the MIT license.
 */
public final class LiftQueue {
    public record Stop(int floor, boolean movingUp) {}

    private final List<Stop> stops = new ArrayList<>();

    public List<Stop> stops() {
        return List.copyOf(stops);
    }

    public OptionalInt target() {
        return stops.isEmpty() ? OptionalInt.empty() : OptionalInt.of(stops.get(0).floor());
    }

    public void arrived() {
        if (!stops.isEmpty()) {
            stops.remove(0);
        }
    }

    public void clear() {
        stops.clear();
    }

    public void restore(List<Stop> saved) {
        List<Stop> restored = List.copyOf(saved);
        stops.clear();
        stops.addAll(restored);
    }

    public boolean contains(int floor, boolean movingUp) {
        return stops.contains(new Stop(floor, movingUp));
    }

    public boolean contains(int floor) {
        return contains(floor, true) || contains(floor, false);
    }

    public int requestInside(int currentFloor, boolean currentMovingUp, int floor) {
        return insert(currentFloor, currentMovingUp, floor, false, true, true);
    }

    public int estimateCall(int currentFloor, boolean currentMovingUp, int floor, boolean movingUp) {
        return insert(currentFloor, currentMovingUp, floor, movingUp, false, false);
    }

    public int requestCall(int currentFloor, boolean currentMovingUp, int floor, boolean movingUp) {
        return insert(currentFloor, currentMovingUp, floor, movingUp, false, true);
    }

    private int insert(int currentFloor, boolean currentMovingUp, int newFloor,
                       boolean newMovingUp, boolean noDirection, boolean shouldAdd) {
        if (currentFloor == newFloor) {
            return 0;
        }
        List<Stop> route = new ArrayList<>(stops);
        route.add(0, new Stop(currentFloor, currentMovingUp));
        int distance = 0;
        for (int i = 0; i < route.size() - 1; i++) {
            Stop previous = route.get(i);
            Stop next = route.get(i + 1);
            boolean direction = noDirection ? next.movingUp() : newMovingUp;
            if (contains(newFloor, direction)) {
                return -1;
            }
            boolean between = newFloor >= Math.min(previous.floor(), next.floor())
                    && newFloor <= Math.max(previous.floor(), next.floor());
            if ((between && direction == next.movingUp())
                    || (previous.movingUp() != next.movingUp()
                    && previous.movingUp() == (newFloor > previous.floor()))) {
                if (shouldAdd) {
                    stops.add(i, new Stop(newFloor, direction));
                }
                return distance + Math.abs(newFloor - previous.floor());
            }
            distance += Math.abs(next.floor() - previous.floor());
        }
        int lastFloor = stops.isEmpty() ? currentFloor : stops.get(stops.size() - 1).floor();
        if (shouldAdd) {
            stops.add(new Stop(newFloor, noDirection ? newFloor > lastFloor : newMovingUp));
        }
        return distance + Math.abs(newFloor - lastFloor);
    }
}
