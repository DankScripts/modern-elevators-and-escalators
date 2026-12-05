package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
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

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        floorNumber = tag.getString("floor_number");
        floorDescription = tag.getString("floor_description");
        shouldDing = tag.getBoolean("should_ding");
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("floor_number", floorNumber);
        tag.putString("floor_description", floorDescription);
        tag.putBoolean("should_ding", shouldDing);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
