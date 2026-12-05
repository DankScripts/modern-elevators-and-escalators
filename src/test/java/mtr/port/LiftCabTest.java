package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class LiftCabTest {
    @Test void wallAndDoorStylesPersistIndependentlyAndOldCabsKeepTheirAppearance() {
        for (var walls : LiftConfiguration.Style.values()) {
            for (var doors : LiftConfiguration.Style.values()) {
                var config = new LiftConfiguration(9, 4, 3, 1, 2, -1, true, walls, doors, Direction.WEST);
                var cab = new LiftCab(7, List.of(BlockPos.ZERO), config, 0);
                for (boolean live : new boolean[] {false, true}) {
                    var tag = cab.write(live);
                    assertEquals(config, LiftCab.read(tag, live).configuration);
                    tag.remove("lift_door_style");
                    var old = LiftCab.read(tag, live).configuration;
                    assertEquals(walls, old.style());
                    assertEquals(walls, old.doorStyle(), "Older cabin changed door appearance on upgrade");
                    tag.putString("lift_door_style", "INVALID");
                    assertThrows(IllegalArgumentException.class, () -> LiftCab.read(tag, live));
                    tag.putInt("lift_door_style", 1);
                    assertThrows(IllegalArgumentException.class, () -> LiftCab.read(tag, live));
                }
            }
        }
    }

    @Test void doorControlsRequireAnInServiceCabStoppedAtAServedLanding() {
        var cab = new LiftCab(3, List.of(BlockPos.ZERO, BlockPos.ZERO.above(10)),
                LiftConfiguration.defaults(Direction.NORTH), 0);
        assertTrue(cab.canControlDoors());
        for (var invalid : List.of(
                new LiftMotion.Snapshot(5, 0, LiftMotion.Travel.NONE, false, 0, List.of()),
                new LiftMotion.Snapshot(1.5, 0, LiftMotion.Travel.NONE, false, 0, List.of()),
                new LiftMotion.Snapshot(0, 0.5, LiftMotion.Travel.UP, false, 0,
                        List.of(new LiftQueue.Stop(10, true))))) {
            cab.motion.restore(invalid);
            assertFalse(cab.canControlDoors());
            for (boolean open : new boolean[] {false, true}) {
                assertThrows(IllegalArgumentException.class, () -> cab.controlDoors(open));
                assertEquals(invalid, cab.motion.snapshot(), "Rejected controls altered a moving or unaligned cab");
            }
        }
        cab.motion.restore(new LiftMotion.Snapshot(10, 0, LiftMotion.Travel.NONE, false, 0, List.of()));
        assertTrue(cab.canControlDoors());
        cab.setOutOfService(true);
        var stopped = cab.motion.snapshot();
        assertFalse(cab.canControlDoors());
        assertThrows(IllegalArgumentException.class, () -> cab.controlDoors(true));
        assertThrows(IllegalArgumentException.class, () -> cab.controlDoors(false));
        assertEquals(stopped, cab.motion.snapshot(), "Door controls bypassed emergency stop at a served landing");
    }

    @Test void musicVolumeRoundTripsAndRejectsOutOfRangeValues() {
        var cab = new LiftCab(3, List.of(BlockPos.ZERO), LiftConfiguration.defaults(Direction.NORTH), 0);
        for (int percent : new int[] {0, 73, 100}) {
            cab.setMusicVolume(percent);
            for (boolean live : new boolean[] {false, true}) {
                assertEquals(percent, LiftCab.read(cab.write(live), live).musicVolume());
            }
        }
        for (int invalid : new int[] {-1, 101}) {
            assertThrows(IllegalArgumentException.class, () -> cab.setMusicVolume(invalid));
            assertEquals(100, cab.musicVolume());
            var tag = cab.write(false);
            tag.putInt("music_volume", invalid);
            assertThrows(IllegalArgumentException.class, () -> LiftCab.read(tag, false));
        }
    }

    @Test void restoringIdleServiceReopensDoorsOnlyAtAServedLanding() {
        for (double position : new double[] {0, 2.5}) {
            var cab = new LiftCab(3, List.of(BlockPos.ZERO, BlockPos.ZERO.above(10)),
                    LiftConfiguration.defaults(Direction.NORTH), position);
            cab.setOutOfService(true);
            cab.setOutOfService(false);
            for (int tick = 0; tick < 60; tick++) cab.motion.tick();
            assertEquals(position, cab.motion.position());
            assertEquals(position == 0 ? LiftMotion.DOOR_TRAVEL : 0, cab.motion.landingDoorValue(),
                    "Restoring service must not leave an idle landing sealed or open doors between floors");
        }
    }

    @Test void stoppedCabRetainsItsExactPositionRouteRidersAndSettingsOnDiskAndOverTheNetwork() {
        var config = new LiftConfiguration(9, 4, 3, 1, 2, -1, true, LiftConfiguration.Style.OPAQUE, Direction.WEST);
        var cab = new LiftCab(7, List.of(new BlockPos(10, -20, 30), new BlockPos(10, 80, 30)), config, -20);
        cab.musicEnabled = true;
        cab.setMusicVolume(70);
        cab.motion.setDoorDwellSeconds(8);
        cab.motion.requestInside(80);
        for (int tick = 0; tick < 180; tick++) cab.motion.tick();
        var rider = java.util.UUID.randomUUID();
        cab.riders.put(rider, new LiftCab.Rider(0.25F, 0.75F));
        cab.setOutOfService(true);
        for (boolean live : new boolean[] {false, true}) {
            var restored = LiftCab.read(cab.write(live), live);
            assertTrue(restored.motion.isOutOfService());
            assertTrue(restored.musicEnabled);
            assertEquals(70, restored.musicVolume());
            assertEquals(8, restored.motion.doorDwellSeconds());
            assertEquals(config, restored.configuration);
            assertEquals(cab.motion.snapshot(), restored.motion.snapshot(), "Reload changed the suspended journey");
            assertEquals(cab.riders, restored.riders);
            restored.motion.tick();
            assertEquals(cab.motion.position(), restored.motion.position());
            restored.setOutOfService(false);
            restored.musicEnabled = false;
            var active = LiftCab.read(restored.write(live), live);
            assertFalse(active.motion.isOutOfService());
            assertTrue(active.hasServiceOverride(), "Restored service lost its whole-cab door override");
            assertFalse(active.musicEnabled);
        }
        var legacy = cab.write(false);
        legacy.remove("out_of_service");
        legacy.remove("music_enabled");
        legacy.remove("music_volume");
        legacy.remove("door_dwell_seconds");
        var imported = LiftCab.read(legacy, false);
        assertFalse(imported.motion.isOutOfService());
        assertFalse(imported.hasServiceOverride());
        assertFalse(imported.musicEnabled);
        assertEquals(35, imported.musicVolume());
        assertEquals(5, imported.motion.doorDwellSeconds());
    }

    @Test void nonSquareCabUsesDepthForLocalXAndWidthForLocalZInEveryFacing() {
        for (Direction facing : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            var config = new LiftConfiguration(8, 4, 3, 1, 2, -1, false, LiftConfiguration.Style.TRANSPARENT, facing);
            var cab = new LiftCab(1, List.of(new BlockPos(10, 20, 30)), config, 20);
            var local = cab.riderPosition(new LiftCab.Rider(1, 1)).subtract(cab.center()).yRot(-cab.yaw());
            assertEquals(1, local.x, 1E-6);
            assertEquals(1.5, local.z, 1E-6);
            assertEquals(22, cab.riderPosition(new LiftCab.Rider(0.5F, 0.5F)).y);
        }
    }
}
