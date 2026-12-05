package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class LiftCab {
    public record Rider(float x, float z) {
        public Rider {
            if (!Float.isFinite(x) || !Float.isFinite(z) || x < -3 || x > 4 || z < 0 || z > 1) {
                throw new IllegalArgumentException("Invalid lift rider position");
            }
        }
    }

    public final long id;
    public final LiftMotion motion;
    public final Map<UUID, Rider> riders = new LinkedHashMap<>();
    public LiftConfiguration configuration;
    public String name = "";
    public int color;
    public boolean musicEnabled;
    public boolean frontCanOpen;
    public boolean backCanOpen;
    private List<BlockPos> floors;
    private boolean serviceControlled;
    private int musicVolume = 35;

    public LiftCab(long id, List<BlockPos> floors, LiftConfiguration configuration, double position) {
        this.id = id;
        this.configuration = configuration;
        setFloors(floors);
        motion = new LiftMotion(position);
    }

    public List<BlockPos> floors() {
        return floors;
    }

    public void setFloors(List<BlockPos> floors) {
        if (floors.isEmpty()) throw new IllegalArgumentException("A lift needs at least one landing");
        List<BlockPos> sorted = floors.stream().map(BlockPos::immutable).distinct()
                .sorted(Comparator.comparingInt(BlockPos::getY)).toList();
        BlockPos first = sorted.getFirst();
        if (sorted.stream().anyMatch(pos -> pos.getX() != first.getX() || pos.getZ() != first.getZ())) {
            throw new IllegalArgumentException("Lift landing tracks must share a vertical column");
        }
        this.floors = sorted;
    }

    public BlockPos closestFloor() {
        return floors.stream().min(Comparator.comparingDouble(pos -> Math.abs(motion.position() - pos.getY())))
                .orElseThrow();
    }

    public Vec3 center() {
        BlockPos anchor = floors.getFirst();
        return new Vec3(anchor.getX() + configuration.offsetX() / 2.0,
                motion.position() + configuration.offsetY(), anchor.getZ() + configuration.offsetZ() / 2.0);
    }

    public float yaw() {
        return (float) Math.toRadians(-configuration.facing().getClockWise().toYRot());
    }

    public Vec3 riderPosition(Rider rider) {
        return new Vec3((rider.x() - 0.5) * (configuration.depth() - 1), 0,
                (rider.z() - 0.5) * (configuration.width() - 1)).yRot(yaw()).add(center());
    }

    public boolean hasFloor(int y) {
        return floors.stream().anyMatch(floor -> floor.getY() == y);
    }

    public boolean canControlDoors() {
        return !motion.isOutOfService() && motion.snapshot().speed() == 0
                && floors.stream().anyMatch(floor -> floor.getY() == motion.position());
    }

    public void controlDoors(boolean open) {
        if (!canControlDoors()) {
            throw new IllegalArgumentException("Door controls require an in-service lift stopped at a served landing");
        }
        motion.controlDoors((int) motion.position(), open);
    }

    public boolean hasServiceOverride() {
        return serviceControlled;
    }

    public int musicVolume() {
        return musicVolume;
    }

    public void setMusicVolume(int musicVolume) {
        if (musicVolume < 0 || musicVolume > 100) {
            throw new IllegalArgumentException("Music volume must be from 0 to 100 percent");
        }
        this.musicVolume = musicVolume;
    }

    public void setOutOfService(boolean outOfService) {
        boolean wasStopped = motion.isOutOfService();
        serviceControlled = true;
        motion.setOutOfService(outOfService);
        if (outOfService) {
            frontCanOpen = false;
            backCanOpen = false;
        } else if (wasStopped && motion.stops().isEmpty()
                && floors.stream().anyMatch(floor -> floor.getY() == motion.position())) {
            motion.restore(new LiftMotion.Snapshot(motion.position(), 0, LiftMotion.Travel.NONE, true, 0, List.of()));
        }
    }

    public CompoundTag write(boolean live) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("id", id);
        tag.putString("name", name);
        tag.putInt("color", color);
        tag.putBoolean("music_enabled", musicEnabled);
        tag.putInt("music_volume", musicVolume);
        tag.putInt("door_dwell_seconds", motion.doorDwellSeconds());
        if (serviceControlled) tag.putBoolean("out_of_service", motion.isOutOfService());
        configuration.write(tag);
        tag.putLongArray("floors", floors.stream().mapToLong(BlockPos::asLong).toArray());
        BlockPos closest = closestFloor();
        tag.putDouble("current_position_x", closest.getX());
        tag.putDouble("current_position_y", live || motion.isOutOfService() ? motion.position() : closest.getY());
        tag.putDouble("current_position_z", closest.getZ());
        ListTag riding = new ListTag();
        riders.keySet().forEach(uuid -> riding.add(StringTag.valueOf(uuid.toString())));
        tag.put("riding_entities", riding);
        if (live || motion.isOutOfService()) {
            LiftMotion.Snapshot snapshot = motion.snapshot();
            tag.putDouble("speed", snapshot.speed());
            tag.putString("travel", snapshot.travel().name());
            tag.putBoolean("opening", snapshot.opening());
            tag.putFloat("door_value", snapshot.doorValue());
            tag.putInt("door_dwell_ticks", snapshot.dwellTicks());
            tag.putBoolean("front_can_open", frontCanOpen);
            tag.putBoolean("back_can_open", backCanOpen);
            ListTag stops = new ListTag();
            snapshot.stops().forEach(stop -> {
                CompoundTag entry = new CompoundTag();
                entry.putInt("floor", stop.floor());
                entry.putBoolean("up", stop.movingUp());
                stops.add(entry);
            });
            tag.put("stops", stops);
            ListTag positions = new ListTag();
            riders.forEach((uuid, rider) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("uuid", uuid);
                entry.putFloat("x", rider.x());
                entry.putFloat("z", rider.z());
                positions.add(entry);
            });
            tag.put("rider_positions", positions);
        }
        return tag;
    }

    public static LiftCab read(CompoundTag tag, boolean live) {
        List<BlockPos> floors = new ArrayList<>();
        for (long position : tag.getLongArray("floors")) floors.add(BlockPos.of(position));
        LiftCab cab = new LiftCab(tag.getLong("id"), floors, LiftConfiguration.read(tag),
                tag.getDouble("current_position_y"));
        cab.name = tag.getString("name");
        cab.color = tag.getInt("color");
        cab.musicEnabled = tag.getBoolean("music_enabled");
        cab.setMusicVolume(tag.contains("music_volume", Tag.TAG_INT) ? tag.getInt("music_volume") : 35);
        cab.motion.setDoorDwellSeconds(tag.contains("door_dwell_seconds", Tag.TAG_INT)
                ? tag.getInt("door_dwell_seconds") : 5);
        for (Tag rider : tag.getList("riding_entities", Tag.TAG_STRING)) {
            cab.riders.put(UUID.fromString(rider.getAsString()), new Rider(0.5F, 0.5F));
        }
        if (live || tag.getBoolean("out_of_service")) {
            List<LiftQueue.Stop> stops = new ArrayList<>();
            for (Tag value : tag.getList("stops", Tag.TAG_COMPOUND)) {
                CompoundTag stop = (CompoundTag) value;
                stops.add(new LiftQueue.Stop(stop.getInt("floor"), stop.getBoolean("up")));
            }
            cab.motion.restore(new LiftMotion.Snapshot(cab.motion.position(), tag.getDouble("speed"),
                    LiftMotion.Travel.valueOf(tag.getString("travel")), tag.getBoolean("opening"),
                    tag.getFloat("door_value"), stops, tag.getInt("door_dwell_ticks")));
            cab.frontCanOpen = tag.getBoolean("front_can_open");
            cab.backCanOpen = tag.getBoolean("back_can_open");
            for (Tag value : tag.getList("rider_positions", Tag.TAG_COMPOUND)) {
                CompoundTag rider = (CompoundTag) value;
                cab.riders.put(rider.getUUID("uuid"), new Rider(rider.getFloat("x"), rider.getFloat("z")));
            }
        }
        if (tag.contains("out_of_service", Tag.TAG_BYTE)) cab.setOutOfService(tag.getBoolean("out_of_service"));
        return cab;
    }
}
