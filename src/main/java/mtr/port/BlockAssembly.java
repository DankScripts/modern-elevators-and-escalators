package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.BlockSnapshot;

import java.util.ArrayList;
import java.util.Map;

final class BlockAssembly {
    private BlockAssembly() {}

    static boolean place(Level level, Map<BlockPos, BlockState> plan) {
        var snapshots = new ArrayList<BlockSnapshot>();
        for (var entry : plan.entrySet()) {
            snapshots.add(BlockSnapshot.create(level.dimension(), level, entry.getKey()));
            if (!level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS)) {
                for (int index = snapshots.size() - 2; index >= 0; index--) {
                    if (!snapshots.get(index).restore(true, false)) throw new IllegalStateException("Could not roll back a lift assembly");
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
