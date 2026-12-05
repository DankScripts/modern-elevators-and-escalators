package mtr.port;

import net.minecraft.world.level.block.entity.BlockEntityType;
import java.util.function.Supplier;

public final class PortTestBootstrap {
    static final Supplier<EscalatorBlocks.Step> STEP = LiftRegistries.STEP;
    static final Supplier<EscalatorBlocks.SideBlock> SIDE = LiftRegistries.SIDE;
    static final Supplier<LiftTrackBlock> TRACK = LiftRegistries.TRACK;
    static final Supplier<LiftTrackBlock.Floor> FLOOR = LiftRegistries.FLOOR;
    static final Supplier<BlockEntityType<LiftFloorData>> FLOOR_DATA =
            LiftRegistries.FLOOR_DATA;

}
