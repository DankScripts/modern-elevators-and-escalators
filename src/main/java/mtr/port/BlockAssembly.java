package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Map;

final class BlockAssembly {
    private record Snapshot(BlockPos pos, BlockState state, CompoundTag blockEntity) {}
    private BlockAssembly() {}

    static boolean place(Level level, Map<BlockPos, BlockState> plan) {
        var snapshots = new ArrayList<Snapshot>();
        for (var entry : plan.entrySet()) {
            var oldEntity = level.getBlockEntity(entry.getKey());
            snapshots.add(new Snapshot(entry.getKey().immutable(), level.getBlockState(entry.getKey()),
                    oldEntity == null ? null : oldEntity.saveWithFullMetadata(level.registryAccess())));
            if (!level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS)) {
                for (int index = snapshots.size() - 2; index >= 0; index--) {
                    Snapshot snapshot = snapshots.get(index);
                    if (!level.setBlock(snapshot.pos(), snapshot.state(), Block.UPDATE_ALL)) {
                        throw new IllegalStateException("Could not roll back a lift assembly at " + snapshot.pos());
                    }
                    if (snapshot.blockEntity() != null) {
                        var restored = level.getBlockEntity(snapshot.pos());
                        if (restored == null) throw new IllegalStateException("Could not restore a lift assembly block entity at " + snapshot.pos());
                        restored.loadWithComponents(snapshot.blockEntity(), level.registryAccess());
                        restored.setChanged();
                    }
                }
                return false;
            }
        }
        plan.forEach((pos, state) -> {
            level.updateNeighborsAt(pos, state.getBlock());
            state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
        });
        return true;
    }
}
