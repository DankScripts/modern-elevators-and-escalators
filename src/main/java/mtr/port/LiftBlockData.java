package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.LinkedHashSet;
import java.util.Set;

public final class LiftBlockData extends BlockEntity {
    public enum Kind { BUTTONS, PANEL, DOOR }

    public final Kind kind;
    private final Set<BlockPos> tracks = new LinkedHashSet<>();
    private int open;
    private float openClient;
    private float previousOpenClient;
    private boolean converted;
    private long lastDoorUpdate;

    public LiftBlockData(BlockEntityType<LiftBlockData> type, BlockPos pos, BlockState state, Kind kind) {
        super(type, pos, state);
        this.kind = kind;
    }

    public Set<BlockPos> tracks() {
        return Set.copyOf(tracks);
    }

    public void registerFloor(BlockPos floor, boolean add) {
        if (kind == Kind.DOOR) throw new IllegalStateException("Doors cannot be linked to a landing");
        if (kind == Kind.PANEL) tracks.clear();
        if (add) tracks.add(floor.immutable());
        else tracks.remove(floor);
        sync();
    }

    public void setOpen(int open) {
        if (open < 0 || open > LiftMotion.DOOR_TRAVEL) throw new IllegalArgumentException("Invalid door position");
        if (level != null) lastDoorUpdate = level.getGameTime();
        if (this.open != open) {
            this.open = open;
            sync();
        }
    }

    public boolean isOpen() {
        return open > 0;
    }

    public float animatedOpen(float partialTick) {
        return Mth.lerp(Mth.clamp(partialTick, 0, 1), previousOpenClient, openClient) / 32F;
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, LiftBlockData data) {
        data.previousOpenClient = data.openClient;
        data.openClient = Mth.approach(data.openClient, data.open, 1);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LiftBlockData data) {
        if (data.kind == Kind.DOOR && data.open > 0 && level.getGameTime() - data.lastDoorUpdate > 4) {
            data.setOpen(0);
        }
        if (data.kind == Kind.PANEL && !data.converted) {
            if (state.hasProperty(LiftControlBlocks.TEMP) && state.getValue(LiftControlBlocks.TEMP)) {
                var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
                var side = state.getValue(LiftControlBlocks.LEFT)
                        ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT;
                level.setBlock(pos, state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(EscalatorBlocks.SIDE, side).setValue(LiftControlBlocks.TEMP, false), Block.UPDATE_ALL);
            }
            data.converted = true;
            data.sync();
        }
        if (level.getGameTime() % 60 == Math.floorMod(pos.asLong(), 60)) {
            boolean changed = data.tracks.removeIf(track -> level.hasChunkAt(track)
                    && !(level.getBlockEntity(track) instanceof LiftFloorData));
            if (changed) data.sync();
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tracks.clear();
        if (kind == Kind.BUTTONS) {
            for (long pos : tag.getLongArray("track_floor_pos")) tracks.add(BlockPos.of(pos));
        } else if (kind == Kind.PANEL && (tag.getBoolean("has_track_floor_pos")
                || tag.getLong("track_floor_pos") != 0)) {
            tracks.add(BlockPos.of(tag.getLong("track_floor_pos")));
        }
        open = Mth.clamp(tag.getInt("open"), 0, (int) LiftMotion.DOOR_TRAVEL);
        converted = tag.getBoolean("converted");
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (kind == Kind.BUTTONS) tag.putLongArray("track_floor_pos", tracks.stream().mapToLong(BlockPos::asLong).toArray());
        else if (kind == Kind.PANEL) {
            tag.putLong("track_floor_pos", tracks.isEmpty() ? 0 : tracks.iterator().next().asLong());
            tag.putBoolean("has_track_floor_pos", !tracks.isEmpty());
        }
        tag.putInt("open", open);
        tag.putBoolean("temp", false);
        tag.putBoolean("converted", converted);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
