package mtr.port;

import net.minecraft.core.BlockPos;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

public final class LiftFloorDataTest {
    @Test
    public void retainsOriginalFloorMetadataThroughSavingAndClientSynchronization() {
        var original = new CompoundTag();
        original.putString("floor_number", "B3");
        original.putString("floor_description", "Hangar");
        original.putBoolean("should_ding", true);
        var floor = new LiftFloorData(PortTestBootstrap.FLOOR_DATA.get(), BlockPos.ZERO,
                PortTestBootstrap.FLOOR.get().defaultBlockState());
        floor.load(original);
        assertEquals("B3", floor.floorNumber());
        assertEquals("Hangar", floor.floorDescription());
        assertTrue(floor.shouldDing());
        assertEquals(original, floor.saveWithoutMetadata());
        floor.setData("Roof", "Upper landing", false);
        var client = new LiftFloorData(PortTestBootstrap.FLOOR_DATA.get(), BlockPos.ZERO,
                PortTestBootstrap.FLOOR.get().defaultBlockState());
        client.handleUpdateTag(floor.getUpdateTag());
        assertEquals("Roof", client.floorNumber());
        assertEquals("Upper landing", client.floorDescription());
        assertFalse(client.shouldDing());
    }

    @Test
    public void panelLinksAtOriginSurviveSaveAndLegacyLinksStillLoad() {
        var type = LiftRegistries.DEVICES.get("lift_panel_even_1").get();
        var state = LiftRegistries.PANEL_EVEN_1.get().defaultBlockState();
        var panel = new LiftBlockData(type, BlockPos.ZERO, state, LiftBlockData.Kind.PANEL);
        panel.registerFloor(BlockPos.ZERO, true);
        var restored = new LiftBlockData(type, BlockPos.ZERO, state, LiftBlockData.Kind.PANEL);
        restored.load(panel.saveWithoutMetadata());
        assertEquals(java.util.Set.of(BlockPos.ZERO), restored.tracks());
        panel.registerFloor(BlockPos.ZERO, false);
        restored.load(panel.saveWithoutMetadata());
        assertTrue(restored.tracks().isEmpty());
        var legacy = new CompoundTag();
        var oldFloor = new BlockPos(4, 20, -3);
        legacy.putLong("track_floor_pos", oldFloor.asLong());
        restored.load(legacy);
        assertEquals(java.util.Set.of(oldFloor), restored.tracks());
        legacy.putLong("track_floor_pos", 0);
        restored.load(legacy);
        assertTrue(restored.tracks().isEmpty());
    }

    @Test
    public void doorInterpolationAdvancesOnlyOnClientTicks() {
        var type = LiftRegistries.DEVICES.get("lift_door_1").get();
        var state = LiftRegistries.DOOR_EVEN.get().defaultBlockState();
        var door = new LiftBlockData(type, BlockPos.ZERO, state, LiftBlockData.Kind.DOOR);
        door.setOpen(2);
        LiftBlockData.clientTick(null, BlockPos.ZERO, state, door);
        assertEquals(0, door.animatedOpen(0), 1E-6);
        assertEquals(0.5F / 32, door.animatedOpen(0.5F), 1E-6);
        assertEquals(0.5F / 32, door.animatedOpen(0.5F), 1E-6);
        LiftBlockData.clientTick(null, BlockPos.ZERO, state, door);
        assertEquals(1.5F / 32, door.animatedOpen(0.5F), 1E-6);
        door.setOpen(0);
        LiftBlockData.clientTick(null, BlockPos.ZERO, state, door);
        assertEquals(1.5F / 32, door.animatedOpen(0.5F), 1E-6);
    }
}
