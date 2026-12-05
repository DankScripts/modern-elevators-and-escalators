package mtr.port;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class PortTestBootstrap {
    static final DeferredBlock<EscalatorBlocks.Step> STEP = LiftRegistries.STEP;
    static final DeferredBlock<EscalatorBlocks.SideBlock> SIDE = LiftRegistries.SIDE;
    static final DeferredBlock<LiftTrackBlock> TRACK = LiftRegistries.TRACK;
    static final DeferredBlock<LiftTrackBlock.Floor> FLOOR = LiftRegistries.FLOOR;
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LiftFloorData>> FLOOR_DATA =
            LiftRegistries.FLOOR_DATA;

}
