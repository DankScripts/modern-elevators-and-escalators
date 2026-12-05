package mtr.port;

import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * Lift movement and door timing from MTR 3.1.6 Lift.
 * Copyright (c) 2022 Jonathan Ho. Distributed under the MIT license.
 */
public final class LiftMotion {
    public static final float DOOR_TRAVEL = 24;
    public static final int MIN_DOOR_DWELL_SECONDS = 3;
    public static final int MAX_DOOR_DWELL_SECONDS = 20;
    private static final float DOOR_CYCLE = DOOR_TRAVEL * 2;
    private static final double ACCELERATION = 0.01F;

    public enum Travel {
        NONE(0), UP(1), DOWN(-1);

        private final int sign;

        Travel(int sign) {
            this.sign = sign;
        }
    }

    public record Snapshot(double position, double speed, Travel travel, boolean opening,
                           float doorValue, List<LiftQueue.Stop> stops, int dwellTicks) {
        public Snapshot(double position, double speed, Travel travel, boolean opening,
                        float doorValue, List<LiftQueue.Stop> stops) {
            this(position, speed, travel, opening, doorValue, stops, 0);
        }

        public Snapshot {
            requirePosition(position);
            if (!Double.isFinite(speed) || speed < 0 || speed > 1) {
                throw new IllegalArgumentException("Invalid lift speed: " + speed);
            }
            if (!Float.isFinite(doorValue) || doorValue < 0 || doorValue > DOOR_CYCLE) {
                throw new IllegalArgumentException("Invalid lift door animation: " + doorValue);
            }
            if (dwellTicks < 0 || dwellTicks > MAX_DOOR_DWELL_SECONDS * 20) {
                throw new IllegalArgumentException("Invalid lift door dwell: " + dwellTicks);
            }
            Objects.requireNonNull(travel, "travel");
            stops = List.copyOf(stops);
            if (speed > 0 && (opening || doorValue > 0 || travel == Travel.NONE || stops.isEmpty())) {
                throw new IllegalArgumentException("A moving lift must have a target and closed doors");
            }
        }
    }

    private final LiftQueue queue = new LiftQueue();
    private double position;
    private double speed;
    private Travel travel = Travel.NONE;
    private boolean opening = true;
    private float doorValue;
    private boolean outOfService;
    private int dwellTicks;
    private int doorDwellSeconds = 5;

    public int doorDwellSeconds() {
        return doorDwellSeconds;
    }

    public void setDoorDwellSeconds(int seconds) {
        if (seconds < MIN_DOOR_DWELL_SECONDS || seconds > MAX_DOOR_DWELL_SECONDS) {
            throw new IllegalArgumentException("Door dwell must be from 3 to 20 seconds");
        }
        doorDwellSeconds = seconds;
        dwellTicks = Math.min(dwellTicks, seconds * 20);
    }

    public LiftMotion(double position) {
        requirePosition(position);
        this.position = position;
    }

    public double position() {
        return position;
    }

    public boolean isMoving() {
        return speed > 0;
    }

    public Travel travel() {
        return travel;
    }

    public boolean isOutOfService() {
        return outOfService;
    }

    public void setOutOfService(boolean outOfService) {
        this.outOfService = outOfService;
        if (outOfService) {
            speed = 0;
            travel = Travel.NONE;
            opening = false;
            doorValue = 0;
            dwellTicks = 0;
        }
    }

    public float doorValue() {
        return doorValue;
    }

    public float landingDoorValue() {
        return Math.min(doorValue, DOOR_TRAVEL);
    }

    public List<LiftQueue.Stop> stops() {
        return queue.stops();
    }

    public boolean hasRequest(int floor) {
        return queue.contains(floor);
    }

    public boolean hasRequest(int floor, boolean movingUp) {
        return queue.contains(floor, movingUp);
    }

    public int requestInside(int floor) {
        requireService();
        if (reopenAtFloor(floor)) return 0;
        return queue.requestInside(requestPosition(), travel == Travel.UP, floor);
    }

    public int estimateCall(int floor, boolean movingUp) {
        if (outOfService) return -1;
        return queue.estimateCall((int) Math.round(position), travel == Travel.UP, floor, movingUp);
    }

    public int requestCall(int floor, boolean movingUp) {
        requireService();
        if (reopenAtFloor(floor)) return 0;
        return queue.requestCall((int) Math.round(position), travel == Travel.UP, floor, movingUp);
    }

    public void controlDoors(int floor, boolean open) {
        requireService();
        if (speed != 0 || position != floor) {
            throw new IllegalArgumentException("Door controls require a lift stopped at a landing");
        }
        opening = open;
        dwellTicks = 0;
        travel = Travel.NONE;
    }

    public OptionalInt tick() {
        if (outOfService) return OptionalInt.empty();
        if (opening) {
            travel = Travel.NONE;
            if (doorValue < DOOR_TRAVEL) {
                doorValue = Math.min(doorValue + 1, DOOR_TRAVEL);
            } else if (dwellTicks < doorDwellSeconds * 20) {
                dwellTicks++;
            } else {
                opening = false;
                doorValue = Math.max(doorValue - 1, 0);
            }
            return OptionalInt.empty();
        }
        if (doorValue > 0) {
            doorValue = Math.max(doorValue - 1, 0);
            return OptionalInt.empty();
        }

        if (!opening && doorValue == 0) {
            OptionalInt target = queue.target();
            if (target.isPresent()) {
                int floor = target.getAsInt();
                double distance = Math.abs(floor - position);
                travel = distance < ACCELERATION ? Travel.NONE : floor > position ? Travel.UP : Travel.DOWN;
                if (travel == Travel.NONE) {
                    speed = 0;
                    opening = true;
                    dwellTicks = 0;
                    position = floor;
                    queue.arrived();
                    return target;
                }
                if (distance < 0.5 * speed * speed / ACCELERATION) {
                    speed = Math.max(speed - 0.5 * speed * speed / distance, ACCELERATION);
                } else {
                    speed = Math.min(speed + ACCELERATION, 1);
                }
                position += speed * travel.sign;
            }
        }
        return OptionalInt.empty();
    }

    public Snapshot snapshot() {
        return new Snapshot(position, speed, travel, opening, doorValue, queue.stops(), dwellTicks);
    }

    public void restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        position = snapshot.position();
        speed = snapshot.speed();
        travel = snapshot.travel();
        opening = snapshot.opening();
        doorValue = Math.min(snapshot.doorValue(), DOOR_TRAVEL);
        dwellTicks = snapshot.dwellTicks();
        queue.restore(snapshot.stops());
        if (outOfService) setOutOfService(true);
    }

    private boolean reopenAtFloor(int floor) {
        if (speed != 0 || position != floor) return false;
        controlDoors(floor, true);
        return true;
    }

    private void requireService() {
        if (outOfService) throw new IllegalArgumentException("Lift is out of service");
    }

    private int requestPosition() {
        return (int) (travel == Travel.UP ? Math.floor(position) : Math.ceil(position));
    }

    private static void requirePosition(double position) {
        if (!Double.isFinite(position) || position < Integer.MIN_VALUE || position > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid lift position: " + position);
        }
    }
}
