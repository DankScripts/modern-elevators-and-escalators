package mtr.port;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class LiftPackets {
    public enum Action { CONFIGURE, FLOOR, REQUEST, WALK, VR, CLOSE, DOORS }
    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("mtr", "lift_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buffer, value) -> buffer.writeNbt(value.data), buffer -> new State(readTag(buffer)));
        @Override public Type<State> type() { return TYPE; }
    }
    public record Editor(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Editor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("mtr", "lift_editor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Editor> CODEC = StreamCodec.of(
                (buffer, value) -> buffer.writeNbt(value.data), buffer -> new Editor(readTag(buffer)));
        @Override public Type<Editor> type() { return TYPE; }
    }
    public record Command(Action action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Command> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("mtr", "lift_command"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Command> CODEC = StreamCodec.of(
                (buffer, value) -> { buffer.writeEnum(value.action); buffer.writeNbt(value.data); },
                buffer -> new Command(buffer.readEnum(Action.class), readTag(buffer)));
        @Override public Type<Command> type() { return TYPE; }
    }
    private record Grant(ServerLevel level, BlockPos pos, Long cabId) {}
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, Grant> EDITORS = new HashMap<>();
    private static Consumer<CompoundTag> stateHandler;
    private static Consumer<CompoundTag> editorHandler;

    private LiftPackets() {}

    private static CompoundTag readTag(RegistryFriendlyByteBuf buffer) {
        CompoundTag tag = buffer.readNbt();
        if (tag == null) throw new IllegalArgumentException("Missing lift packet data");
        return tag;
    }

    public static void clientHandlers(Consumer<CompoundTag> state, Consumer<CompoundTag> editor) {
        stateHandler = state;
        editorHandler = editor;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("8");
        registrar.playToClient(State.TYPE, State.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (stateHandler == null) throw new IllegalStateException("Lift client state handler is not initialized");
            stateHandler.accept(payload.data);
        }));
        registrar.playToClient(Editor.TYPE, Editor.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (editorHandler == null) throw new IllegalStateException("Lift client editor handler is not initialized");
            editorHandler.accept(payload.data);
        }));
        registrar.playToServer(Command.TYPE, Command.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) throw new IllegalStateException("Lift command has no server player");
            handle(player, payload);
        }));
    }

    public static void openCabEditor(ServerPlayer player, LiftCab cab, BlockPos track) {
        EDITORS.put(player.getUUID(), new Grant(player.serverLevel(), track.immutable(), cab.id));
        CompoundTag tag = cab.write(true);
        tag.putString("editor", "cab");
        PacketDistributor.sendToPlayer(player, new Editor(tag));
    }

    public static void openFloorEditor(ServerPlayer player, LiftFloorData floor) {
        EDITORS.put(player.getUUID(), new Grant(player.serverLevel(), floor.getBlockPos(), null));
        CompoundTag tag = floor.getUpdateTag(player.registryAccess());
        tag.putString("editor", "floor");
        tag.putLong("pos", floor.getBlockPos().asLong());
        PacketDistributor.sendToPlayer(player, new Editor(tag));
    }

    public static void closeEditor(UUID player) { EDITORS.remove(player); }
    public static void clear() { EDITORS.clear(); }

    public static void resetMovement(ServerPlayer player) {
        LiftRiding.resetMovement(player);
        var tag = new CompoundTag();
        tag.putString("editor", "movement_reset");
        PacketDistributor.sendToPlayer(player, new Editor(tag));
    }

    public static void synchronize(ServerLevel level, LiftWorldData data) {
        for (ServerPlayer player : level.players()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", level.dimension().location().toString());
            LiftRiderState riderState = LiftRiding.clientState(player);
            if (riderState != null) tag.put("rider_state", riderState.write());
            ListTag entries = new ListTag();
            for (LiftCab cab : data.lifts()) {
                if (!cab.riders.containsKey(player.getUUID())
                        && cab.floors().stream().noneMatch(floor -> floor.distManhattan(player.blockPosition()) < 64)) continue;
                CompoundTag entry = cab.write(true);
                ListTag floors = new ListTag();
                for (BlockPos pos : cab.floors()) {
                    if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof LiftFloorData floor) {
                        CompoundTag metadata = floor.getUpdateTag(level.registryAccess());
                        metadata.putLong("pos", pos.asLong());
                        metadata.putInt("facing", level.getBlockState(pos).getValue(LiftTrackBlock.FACING).get2DDataValue());
                        floors.add(metadata);
                    }
                }
                entry.put("floor_data", floors);
                entries.add(entry);
            }
            tag.put("lifts", entries);
            PacketDistributor.sendToPlayer(player, new State(tag));
        }
    }

    public static void handle(ServerPlayer player, Command command) {
        try {
            CompoundTag tag = command.data;
            if (command.action == Action.CLOSE) { closeEditor(player.getUUID()); return; }
            if (command.action == Action.VR) {
                require(tag, "enabled", Tag.TAG_BYTE);
                LiftRiding.setVr(player, tag.getBoolean("enabled"));
                return;
            }
            LiftWorldData data = LiftWorldData.get(player.serverLevel());
            if (command.action == Action.FLOOR) {
                Grant grant = requireGrant(player, false);
                require(tag, "pos", Tag.TAG_LONG);
                require(tag, "floor_number", Tag.TAG_STRING);
                require(tag, "floor_description", Tag.TAG_STRING);
                require(tag, "should_ding", Tag.TAG_BYTE);
                if (grant.pos.asLong() != tag.getLong("pos") || !(player.serverLevel().getBlockEntity(grant.pos) instanceof LiftFloorData floor)) {
                    throw new IllegalArgumentException("Landing editor no longer matches its block");
                }
                if (tag.getString("floor_number").length() > 256 || tag.getString("floor_description").length() > 4096) {
                    throw new IllegalArgumentException("Landing text exceeds its limit");
                }
                floor.setData(tag.getString("floor_number"), tag.getString("floor_description"), tag.getBoolean("should_ding"));
                return;
            }
            require(tag, "id", Tag.TAG_LONG);
            LiftCab cab = data.find(tag.getLong("id")).orElseThrow(() -> new IllegalArgumentException("Lift no longer exists"));
            switch (command.action) {
                case CONFIGURE -> {
                    Grant grant = requireGrant(player, true);
                    if (grant.cabId == null || grant.cabId != cab.id) throw new IllegalArgumentException("Wrong lift editor");
                    for (String key : new String[] {"lift_height", "lift_width", "lift_depth", "lift_offset_x", "lift_offset_y",
                            "lift_offset_z", "facing", "color"}) require(tag, key, Tag.TAG_INT);
                    require(tag, "is_double_sided", Tag.TAG_BYTE);
                    require(tag, "lift_style", Tag.TAG_STRING);
                    require(tag, "lift_door_style", Tag.TAG_STRING);
                    require(tag, "name", Tag.TAG_STRING);
                    require(tag, "music_enabled", Tag.TAG_BYTE);
                    require(tag, "music_volume", Tag.TAG_INT);
                    int musicVolume = tag.getInt("music_volume");
                    if (musicVolume < 0 || musicVolume > 100) {
                        throw new IllegalArgumentException("Music volume must be from 0 to 100 percent");
                    }
                    require(tag, "door_dwell_seconds", Tag.TAG_INT);
                    int doorDwellSeconds = tag.getInt("door_dwell_seconds");
                    if (doorDwellSeconds < LiftMotion.MIN_DOOR_DWELL_SECONDS
                            || doorDwellSeconds > LiftMotion.MAX_DOOR_DWELL_SECONDS) {
                        throw new IllegalArgumentException("Door dwell must be from 3 to 20 seconds");
                    }
                    if (tag.getString("name").length() > 256) throw new IllegalArgumentException("Lift name exceeds its limit");
                    cab.configuration = LiftConfiguration.read(tag);
                    cab.name = tag.getString("name");
                    cab.color = tag.getInt("color");
                    cab.musicEnabled = tag.getBoolean("music_enabled");
                    cab.setMusicVolume(musicVolume);
                    cab.motion.setDoorDwellSeconds(doorDwellSeconds);
                }
                case REQUEST -> {
                    requireRider(player, cab);
                    require(tag, "floor", Tag.TAG_INT);
                    int floor = tag.getInt("floor");
                    if (!cab.hasFloor(floor)) throw new IllegalArgumentException("Requested landing is not part of this lift");
                    cab.motion.requestInside(floor);
                }
                case DOORS -> {
                    requireRider(player, cab);
                    require(tag, "open", Tag.TAG_BYTE);
                    cab.controlDoors(tag.getBoolean("open"));
                }
                case WALK -> {
                    requireRider(player, cab);
                    require(tag, "x", Tag.TAG_FLOAT);
                    require(tag, "z", Tag.TAG_FLOAT);
                    LiftCab.Rider rider = new LiftCab.Rider(tag.getFloat("x"), tag.getFloat("z"));
                    if (!cab.motion.isMoving()) {
                        throw new IllegalArgumentException("Parked lifts use normal player movement");
                    }
                    boolean open = cab.motion.doorValue() > 0;
                    if (rider.x() < 0 && !(open && cab.frontCanOpen) || rider.x() > 1 && !(open && cab.backCanOpen)
                            || rider.z() < 0.06F || rider.z() > 0.94F) {
                        throw new IllegalArgumentException("Rider position crosses a closed cabin wall");
                    }
                    cab.riders.put(player.getUUID(), rider);
                }
                default -> throw new IllegalArgumentException("Unsupported lift command");
            }
            data.setDirty();
        } catch (IllegalArgumentException exception) {
            LOGGER.warn("Rejected lift command {} from {}: {}", command.action, player.getUUID(), exception.getMessage());
            player.displayClientMessage(Component.translatable("port.mtr.command_rejected", exception.getMessage()), true);
        }
    }

    private static Grant requireGrant(ServerPlayer player, boolean cab) {
        Grant grant = EDITORS.get(player.getUUID());
        ItemStack mainHand = player.getMainHandItem();
        ItemStack tool = (cab ? mainHand.is(LiftRegistries.REFRESHER.get()) : LiftControlBlocks.brush(mainHand))
                ? mainHand : player.getOffhandItem();
        if (grant == null || grant.level != player.serverLevel() || (grant.cabId != null) != cab
                || !(cab ? tool.is(LiftRegistries.REFRESHER.get()) : LiftControlBlocks.brush(tool))
                || !player.serverLevel().hasChunkAt(grant.pos) || !player.serverLevel().mayInteract(player, grant.pos)
                || !player.mayUseItemAt(grant.pos, net.minecraft.core.Direction.UP, tool)
                || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(grant.pos)) > 64) {
            throw new IllegalArgumentException("The editor is out of reach or its tool is no longer held");
        }
        return grant;
    }

    private static void requireRider(ServerPlayer player, LiftCab cab) {
        if (!cab.riders.containsKey(player.getUUID()) || player.isSpectator()) {
            throw new IllegalArgumentException("Player is not riding this lift");
        }
    }

    private static void require(CompoundTag tag, String key, int type) {
        if (!tag.contains(key, type)) throw new IllegalArgumentException("Invalid lift packet field: " + key);
    }
}
