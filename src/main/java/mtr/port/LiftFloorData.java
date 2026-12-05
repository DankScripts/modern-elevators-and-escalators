package mtr.port;

import net.minecraft.core.BlockPos;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;

public final class LiftFloorData extends BlockEntity {
    private String floorNumber = "1";
    private String floorDescription = "";
    private boolean shouldDing;

    public LiftFloorData(BlockEntityType<LiftFloorData> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public String floorNumber() {
        return floorNumber;
    }

    public String floorDescription() {
        return floorDescription;
    }

    public boolean shouldDing() {
        return shouldDing;
    }

    public void setData(String floorNumber, String floorDescription, boolean shouldDing) {
        Objects.requireNonNull(floorNumber, "floorNumber");
        Objects.requireNonNull(floorDescription, "floorDescription");
        this.floorNumber = floorNumber;
        this.floorDescription = floorDescription;
        this.shouldDing = shouldDing;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        floorNumber = tag.getString("floor_number");
        floorDescription = tag.getString("floor_description");
        shouldDing = tag.getBoolean("should_ding");
    }

    @Override public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("floor_number", floorNumber);
        tag.putString("floor_description", floorDescription);
        tag.putBoolean("should_ding", shouldDing);
    }

    @Override public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
