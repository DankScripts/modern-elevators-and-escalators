package mtr.port;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class LiftWorldData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final ServerLevel level;
    private final Map<Long, LiftCab> lifts = new LinkedHashMap<>();
    private boolean legacyImported;

    private LiftWorldData(ServerLevel level) {
        this.level = level;
    }

    private LiftWorldData(ServerLevel level, CompoundTag tag) {
        this(level);
        legacyImported = tag.getBoolean("legacy_imported");
        for (Tag entry : tag.getList("lifts", Tag.TAG_COMPOUND)) {
            LiftCab cab = LiftCab.read((CompoundTag) entry, false);
            if (lifts.putIfAbsent(cab.id, cab) != null) {
                throw new IllegalArgumentException("Duplicate saved lift ID: " + cab.id);
            }
        }
    }

    public static LiftWorldData get(ServerLevel level) {
        LiftWorldData data = level.getDataStorage().computeIfAbsent(new Factory<>(() -> new LiftWorldData(level),
                (tag, registries) -> new LiftWorldData(level, tag), null), "mtr_lift_port");
        data.importLegacy();
        return data;
    }

    private void importLegacy() {
        if (legacyImported) return;
        var root = level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var dimension = level.dimension().location();
        var legacy = DimensionType.getStorageFolder(level.dimension(), root)
                .resolve("data").resolve("mtr_train_data.dat").normalize();
        var split = root.resolve("mtr").resolve(dimension.getNamespace()).resolve(dimension.getPath())
                .resolve("lifts").normalize();
        if (!legacy.startsWith(root) || !split.startsWith(root.resolve("mtr"))) {
            throw new IllegalStateException("Legacy lift paths escape the world directory for " + dimension);
        }
        try {
            Map<Long, LiftCab> imported = LegacyLiftImport.read(legacy, split);
            int added = 0;
            for (LiftCab cab : imported.values()) {
                if (lifts.putIfAbsent(cab.id, cab) == null) {
                    added++;
                } else {
                    LOGGER.warn("Retaining native lift {} instead of reimporting its original world data", cab.id);
                }
            }
            legacyImported = true;
            setDirty();
            if (!imported.isEmpty()) {
                LOGGER.info("Imported {} original lifts into {}. All original world files were left unchanged.", added, dimension);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot import original lifts for " + dimension + "; original files left unchanged", exception);
        }
    }

    public Collection<LiftCab> lifts() {
        return List.copyOf(lifts.values());
    }

    public Optional<LiftCab> find(long id) {
        return Optional.ofNullable(lifts.get(id));
    }

    public LiftCab refresh(BlockPos clicked) {
        if (!(level.getBlockState(clicked).getBlock() instanceof LiftTrackBlock)) {
            throw new IllegalArgumentException("gui.mtr.lift_track_required");
        }
        int bottom = clicked.getY();
        while (bottom > level.getMinBuildHeight()
                && level.getBlockState(new BlockPos(clicked.getX(), bottom - 1, clicked.getZ())).getBlock() instanceof LiftTrackBlock) {
            bottom--;
        }
        List<BlockPos> floors = new ArrayList<>();
        Direction facing = Direction.NORTH;
        for (int y = bottom; y < level.getMaxBuildHeight(); y++) {
            BlockPos pos = new BlockPos(clicked.getX(), y, clicked.getZ());
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof LiftTrackBlock)) break;
            if (level.getBlockEntity(pos) instanceof LiftFloorData) {
                if (floors.isEmpty()) facing = state.getValue(LiftTrackBlock.FACING);
                floors.add(pos);
            }
        }
        if (floors.isEmpty()) throw new IllegalArgumentException("gui.mtr.no_lift_tracks_floor_found");
        List<LiftCab> existing = lifts.values().stream().filter(cab -> cab.floors().stream().anyMatch(floors::contains)).toList();
        LiftCab result;
        if (existing.isEmpty()) {
            long id;
            do { id = UUID.randomUUID().getLeastSignificantBits(); } while (lifts.containsKey(id));
            result = new LiftCab(id, floors, LiftConfiguration.defaults(facing), floors.getFirst().getY());
            lifts.put(id, result);
        } else {
            result = existing.getFirst();
            result.setFloors(floors);
            for (int i = 1; i < existing.size(); i++) {
                result.riders.putAll(existing.get(i).riders);
                lifts.remove(existing.get(i).id);
            }
            var before = result.motion.snapshot();
            var validStops = before.stops().stream().filter(stop -> result.hasFloor(stop.floor())).toList();
            if (validStops.size() != before.stops().size()) {
                result.motion.restore(new LiftMotion.Snapshot(result.motion.isOutOfService()
                        ? result.motion.position() : result.closestFloor().getY(), 0,
                        LiftMotion.Travel.NONE, true, 0, List.of()));
            }
        }
        setDirty();
        return result;
    }

    public boolean call(BlockPos buttons, boolean top) {
        if (!(level.getBlockEntity(buttons) instanceof LiftBlockData data) || data.kind != LiftBlockData.Kind.BUTTONS) {
            throw new IllegalArgumentException("The selected block is not a lift call station");
        }
        LiftCab selected = null;
        int selectedFloor = 0;
        int weight = Integer.MAX_VALUE;
        boolean anyUp = false;
        boolean anyDown = false;
        for (BlockPos track : data.tracks()) {
            for (LiftCab cab : lifts.values()) {
                if (!cab.floors().contains(track) || cab.motion.isOutOfService()) continue;
                boolean up = cab.floors().stream().anyMatch(pos -> pos.getY() > track.getY());
                boolean down = cab.floors().stream().anyMatch(pos -> pos.getY() < track.getY());
                boolean direction = top ? up : !down;
                int candidate = cab.motion.estimateCall(track.getY(), direction);
                if (candidate >= 0 && (top == direction && candidate < weight
                        || direction && !anyUp || !direction && !anyDown)) {
                    selected = cab;
                    selectedFloor = track.getY();
                    weight = candidate;
                }
                anyUp |= up;
                anyDown |= down;
                break;
            }
        }
        if (selected == null) return false;
        selected.motion.requestCall(selectedFloor, top ? anyUp : !anyDown);
        setDirty();
        return true;
    }

    public void tick() {
        boolean removed = lifts.values().removeIf(cab -> cab.floors().stream().anyMatch(pos -> level.hasChunkAt(pos)
                && !(level.getBlockEntity(pos) instanceof LiftFloorData)));
        if (removed) setDirty();
        for (LiftCab cab : lifts.values()) {
            if (cab.hasServiceOverride()) updateServiceDoors(cab);
            var arrival = cab.motion.tick();
            if (arrival.isPresent()) {
                BlockPos pos = cab.closestFloor();
                if (level.getBlockEntity(pos) instanceof LiftFloorData floor && floor.shouldDing()) {
                    level.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 16, 2);
                }
            }
            cab.frontCanOpen = !cab.motion.isOutOfService() && updateDoors(cab, true);
            cab.backCanOpen = !cab.motion.isOutOfService() && cab.configuration.doubleSided() && updateDoors(cab, false);
        }
        if (!lifts.isEmpty()) setDirty();
    }

    public Optional<LiftCab> toggleServiceAtDoor(BlockPos clicked) {
        BlockState state = level.getBlockState(clicked);
        if (!(state.getBlock() instanceof LiftDoorBlock)) {
            throw new IllegalArgumentException("The selected block is not a lift door");
        }
        BlockPos lower = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                ? clicked.below() : clicked;
        List<LiftCab> matches = lifts.values().stream().filter(cab -> cab.floors().stream().anyMatch(floor ->
                doorPositions(cab, true, floor.getY() + cab.configuration.offsetY()).contains(lower)
                || cab.configuration.doubleSided()
                && doorPositions(cab, false, floor.getY() + cab.configuration.offsetY()).contains(lower))).toList();
        if (matches.size() > 1) throw new IllegalArgumentException("Door matches more than one lift");
        if (matches.isEmpty()) return Optional.empty();
        LiftCab cab = matches.getFirst();
        cab.setOutOfService(!cab.motion.isOutOfService());
        updateServiceDoors(cab);
        setDirty();
        LiftPackets.synchronize(level, this);
        return Optional.of(cab);
    }

    private void updateServiceDoors(LiftCab cab) {
        for (BlockPos floor : cab.floors()) {
            for (boolean front : new boolean[] {true, false}) {
                if (!front && !cab.configuration.doubleSided()) continue;
                for (BlockPos lower : doorPositions(cab, front, floor.getY() + cab.configuration.offsetY())) {
                    for (int y = 0; y < 2; y++) {
                        BlockPos pos = lower.above(y);
                        if (!level.hasChunkAt(pos)) continue;
                        if (level.getBlockEntity(pos) instanceof LiftBlockData door && door.kind == LiftBlockData.Kind.DOOR) {
                            BlockState state = level.getBlockState(pos);
                            boolean unlocked = !cab.motion.isOutOfService();
                            if (state.getValue(LiftControlBlocks.UNLOCKED) != unlocked) {
                                level.setBlock(pos, state.setValue(LiftControlBlocks.UNLOCKED, unlocked), Block.UPDATE_ALL);
                            }
                            if (!unlocked) door.setOpen(0);
                        }
                    }
                }
            }
        }
    }

    private List<BlockPos> doorPositions(LiftCab cab, boolean front, double y) {
        Direction facing = cab.configuration.facing();
        Direction across = facing.getClockWise();
        int sign = front ? 1 : -1;
        Vec3 center = cab.center();
        List<BlockPos> positions = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            positions.add(BlockPos.containing(center.x - facing.getStepX() * sign * (cab.configuration.depth() / 2.0 + 0.5)
                            + across.getStepX() * x, y,
                    center.z - facing.getStepZ() * sign * (cab.configuration.depth() / 2.0 + 0.5) + across.getStepZ() * x));
        }
        return positions;
    }

    private boolean updateDoors(LiftCab cab, boolean front) {
        boolean available = false;
        for (BlockPos pos : doorPositions(cab, front, cab.center().y)) {
            if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.above())) continue;
            if (level.getBlockEntity(pos) instanceof LiftBlockData lower && lower.kind == LiftBlockData.Kind.DOOR
                    && level.getBlockEntity(pos.above()) instanceof LiftBlockData upper && upper.kind == LiftBlockData.Kind.DOOR
                    && level.getBlockState(pos).getValue(LiftControlBlocks.UNLOCKED)
                    && level.getBlockState(pos.above()).getValue(LiftControlBlocks.UNLOCKED)) {
                lower.setOpen(Math.round(cab.motion.landingDoorValue()));
                upper.setOpen(Math.round(cab.motion.landingDoorValue()));
                available = true;
            }
        }
        return available;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean("legacy_imported", legacyImported);
        ListTag entries = new ListTag();
        lifts.values().forEach(cab -> entries.add(cab.write(false)));
        tag.put("lifts", entries);
        return tag;
    }
}
