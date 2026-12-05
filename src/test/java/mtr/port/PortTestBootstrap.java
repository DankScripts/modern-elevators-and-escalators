package mtr.port;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.RegistryObject;

public final class PortTestBootstrap {
    static final RegistryObject<EscalatorBlocks.Step> STEP = LiftRegistries.STEP;
    static final RegistryObject<EscalatorBlocks.SideBlock> SIDE = LiftRegistries.SIDE;
    static final RegistryObject<LiftTrackBlock> TRACK = LiftRegistries.TRACK;
    static final RegistryObject<LiftTrackBlock.Floor> FLOOR = LiftRegistries.FLOOR;
    static final RegistryObject<BlockEntityType<LiftFloorData>> FLOOR_DATA =
            LiftRegistries.FLOOR_DATA;

}
