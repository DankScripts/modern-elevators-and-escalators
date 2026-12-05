package mtr.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.google.gson.JsonParser;
import mtr.port.EscalatorBlocks;
import mtr.port.LiftBlockData;
import mtr.port.LiftControlBlocks;
import mtr.port.LiftRegistries;
import mtr.port.LiftCab;
import mtr.port.LiftConfiguration;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.lang.reflect.Modifier;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

public final class LiftGeometryTest {
    @Test
    public void enclosedTextureFillsWindowsAndAddsOnlyDoorMeetingEdges() throws Exception {
        try (var originalStream = getClass().getResourceAsStream("/assets/mtr/textures/entity/lift_1.png");
             var enclosedStream = getClass().getResourceAsStream("/assets/mtr/textures/entity/lift_1_enclosed.png")) {
            assertNotNull(originalStream);
            assertNotNull(enclosedStream, "Enclosed cabin texture was not generated");
            var original = ImageIO.read(originalStream);
            var enclosed = ImageIO.read(enclosedStream);
            assertEquals(original.getWidth(), enclosed.getWidth());
            assertEquals(original.getHeight(), enclosed.getHeight());
            int filled = 0;
            int outlined = 0;
            int contrasting = 0;
            for (int y = 0; y < original.getHeight(); y++) {
                for (int x = 0; x < original.getWidth(); x++) {
                    int before = original.getRGB(x, y);
                    int after = enclosed.getRGB(x, y);
                    assertEquals(255, after >>> 24, "Enclosed texture retained a transparent hole");
                    boolean seam = (x == enclosed.getWidth() * 64 / 128 - 1
                            || x == enclosed.getWidth() * 28 / 128)
                            && y >= enclosed.getHeight() * 68 / 128 && y < enclosed.getHeight() * 100 / 128
                            || x == enclosed.getWidth() * 16 / 128
                            && y >= enclosed.getHeight() * 52 / 128 && y < enclosed.getHeight() * 84 / 128
                            || x == enclosed.getWidth() * 76 / 128 - 1
                            && y >= enclosed.getHeight() * 36 / 128 && y < enclosed.getHeight() * 68 / 128;
                    if (seam) {
                        outlined++;
                        assertEquals(0xFF303030, after, "Door meeting edge is not visibly outlined");
                        int adjacent = enclosed.getRGB(x + (x == enclosed.getWidth() * 28 / 128
                                || x == enclosed.getWidth() * 16 / 128 ? 1 : -1), y);
                        if (Math.abs((adjacent & 255) - 0x30) >= 32) contrasting++;
                    } else if (before >>> 24 == 255) assertEquals(before, after, "Unrelated opaque artwork was recolored");
                    else filled++;
                }
            }
            assertTrue(filled > 0, "Test did not exercise the transparent window regions");
            assertTrue(contrasting >= outlined * 0.8, "Door meeting edges lack contrast along most of their height");
        }
    }

    @Test
    public void cabinDoorLeavesJambsAndHeaderHaveNoCompetingCoplanarFaces() throws Exception {
        var model = new ModelLift1(6, 3, 3, true);
        for (int opening = 0; opening <= 12; opening++) {
            var geometry = new Vertices();
            for (String part : List.of("door", "door_exterior", "door_left", "door_right",
                    "door_left_exterior", "door_right_exterior", "door_wall", "door_wall_exterior",
                    "door_ceiling", "door_ceiling_exterior")) {
                var field = ModelLift1.class.getDeclaredField(part);
                field.setAccessible(true);
                int before = geometry.positions.size();
                var mapper = (ModelMapper) field.get(model);
                if (part.contains("ceiling")) mapper.render(new PoseStack(), geometry, 0, -16, 0, 0, 0, 0);
                else {
                    float x = part.startsWith("door_left") ? -opening : part.startsWith("door_right") ? opening : 0;
                    mapper.render(new PoseStack(), geometry, x, 0, 0, 0, 0);
                    if (part.startsWith("door_wall")) mapper.render(new PoseStack(), geometry, 0, -8, 0, 0, 0, 0);
                }
                assertTrue(geometry.positions.size() > before, "Door component disappeared: " + part);
            }
            assertNoCompetingFaces(geometry, geometry, "Cabin opening=" + opening);
        }
    }

    @Test
    public void cabinAndLandingAssembliesHaveSeparateFacesThroughoutDoorTravel() throws Exception {
        var renderer = new LiftDeviceRenderer(null);
        var texture = new ResourceLocation("mtr", "textures/entity/lift_1.png");
        for (boolean odd : new boolean[] {false, true}) {
            var model = new ModelLift1(6, odd ? 3 : 2, 3, true);
            var leftFrame = landingFrame("lift_door_edge_left" + (odd ? "_odd" : ""));
            var rightFrame = landingFrame("lift_door_edge_right" + (odd ? "_odd" : ""));
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                double centerX = facing.getAxis() == Direction.Axis.X || odd ? 0.5 : 0;
                double centerZ = facing.getAxis() == Direction.Axis.Z || odd ? 0.5 : 0;
                for (int opening = 0; opening <= 12; opening++) {
                    var cabPose = new PoseStack();
                    cabPose.translate(centerX, 0, centerZ);
                    cabPose.mulPose(Axis.XP.rotationDegrees(180));
                    cabPose.mulPose(Axis.YP.rotationDegrees(180 + facing.toYRot()));
                    var body = new Vertices();
                    var leaves = new Vertices();
                    int[] stage = {0};
                    model.renderCab(cabPose, layer -> switch (stage[0]++) {
                        case 1, 2 -> body;
                        case 3, 4 -> leaves;
                        default -> new Vertices();
                    }, texture, 0, opening * 2, opening * 2);
                    var landingFrames = new Vertices();
                    var landingLeaves = new Vertices();
                    for (Direction doorFacing : List.of(facing, facing.getOpposite())) {
                        var across = doorFacing.getClockWise();
                        for (var side : EscalatorBlocks.Side.values()) {
                            double column = (side == EscalatorBlocks.Side.LEFT ? -1 : 1) * (odd ? 1 : 0.5);
                            for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
                                var pos = BlockPos.containing(centerX - doorFacing.getStepX() * 2 + across.getStepX() * column,
                                        half == DoubleBlockHalf.UPPER ? 1 : 0,
                                        centerZ - doorFacing.getStepZ() * 2 + across.getStepZ() * column);
                                var state = (odd ? LiftRegistries.DOOR_ODD.get() : LiftRegistries.DOOR_EVEN.get())
                                        .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, doorFacing)
                                        .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half)
                                        .setValue(EscalatorBlocks.SIDE, side)
                                        .setValue(LiftControlBlocks.TEMP, false).setValue(LiftControlBlocks.UNLOCKED, true);
                                if (odd) state = state.setValue(LiftControlBlocks.ODD, false);
                                var door = new LiftBlockData(LiftRegistries.DEVICES.get(odd ? "lift_door_odd_1" : "lift_door_1").get(),
                                        pos, state, LiftBlockData.Kind.DOOR);
                                door.setOpen(opening * 2);
                                for (int tick = 0; tick < 24; tick++) LiftBlockData.clientTick(null, pos, state, door);
                                var pose = new PoseStack();
                                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                                renderer.render(door, 1, pose, layer -> landingLeaves, 0, 0);
                                pose.translate(0.5, 0, 0.5);
                                pose.mulPose(Axis.YN.rotationDegrees(doorFacing.toYRot() - 180));
                                pose.translate(-0.5, 0, -0.5);
                                (side == EscalatorBlocks.Side.LEFT ? leftFrame : rightFrame)
                                        .render(pose, landingFrames, 0, 0, 0, 0, 0);
                            }
                        }
                    }
                    var assemblies = List.of(body, leaves, landingFrames, landingLeaves);
                    for (int first = 0; first < assemblies.size(); first++) {
                        for (int second = first + 1; second < assemblies.size(); second++) {
                            assertNoCompetingFaces(assemblies.get(first), assemblies.get(second),
                                    "odd=" + odd + ", facing=" + facing + ", opening=" + opening
                                            + ", groups=" + first + "/" + second);
                        }
                    }
                }
            }
        }
    }

    private static ModelMapper landingFrame(String name) throws Exception {
        var wrapper = new ModelDataWrapper(16, 16);
        var mapper = new ModelMapper(wrapper);
        try (var stream = LiftGeometryTest.class.getResourceAsStream("/assets/mtr/models/block/" + name + ".json")) {
            assertNotNull(stream);
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                for (var element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements")) {
                    var cube = element.getAsJsonObject();
                    var from = cube.getAsJsonArray("from");
                    var to = cube.getAsJsonArray("to");
                    var faces = cube.getAsJsonObject("faces").keySet().stream()
                            .map(value -> Direction.valueOf(value.toUpperCase(java.util.Locale.ROOT))).toArray(Direction[]::new);
                    mapper.texOffs(0, 0).addBoxFaces(from.get(0).getAsFloat(), from.get(1).getAsFloat(), from.get(2).getAsFloat(),
                            to.get(0).getAsInt() - from.get(0).getAsInt(), to.get(1).getAsInt() - from.get(1).getAsInt(),
                            to.get(2).getAsInt() - from.get(2).getAsInt(), faces[0], java.util.Arrays.copyOfRange(faces, 1, faces.length));
                }
            }
        }
        wrapper.bake();
        return mapper;
    }

    private static void assertNoCompetingFaces(Vertices firstGeometry, Vertices secondGeometry, String context) {
        for (int first = 0; first < firstGeometry.positions.size(); first += 4) {
            for (int second = firstGeometry == secondGeometry ? first + 4 : 0;
                 second < secondGeometry.positions.size(); second += 4) {
                var normal = firstGeometry.normals.get(first);
                var otherNormal = secondGeometry.normals.get(second);
                if (normal[0] * otherNormal[0] + normal[1] * otherNormal[1] + normal[2] * otherNormal[2] < 0.99999F) continue;
                boolean overlap = true;
                for (int axis = 0; axis < 3; axis++) {
                    float minFirst = Float.POSITIVE_INFINITY, maxFirst = Float.NEGATIVE_INFINITY;
                    float minSecond = Float.POSITIVE_INFINITY, maxSecond = Float.NEGATIVE_INFINITY;
                    for (int corner = 0; corner < 4; corner++) {
                        minFirst = Math.min(minFirst, firstGeometry.positions.get(first + corner)[axis]);
                        maxFirst = Math.max(maxFirst, firstGeometry.positions.get(first + corner)[axis]);
                        minSecond = Math.min(minSecond, secondGeometry.positions.get(second + corner)[axis]);
                        maxSecond = Math.max(maxSecond, secondGeometry.positions.get(second + corner)[axis]);
                    }
                    overlap &= Math.abs(normal[axis]) > 0.5 ? Math.abs(minFirst - minSecond) < 1E-5
                            : Math.min(maxFirst, maxSecond) - Math.max(minFirst, minSecond) > 1E-5;
                }
                if (overlap) {
                    fail(context + ": competing faces " + first + " and " + second
                            + " at " + java.util.Arrays.toString(firstGeometry.positions.get(first))
                            + " / " + java.util.Arrays.toString(secondGeometry.positions.get(second)));
                }
            }
        }
    }

    @Test
    public void cabinAndLandingDoorsInterpolateTogetherAtDifferentFrameRatesWithoutExtraTravelLag() {
        var state = LiftRegistries.DOOR_EVEN.get().defaultBlockState();
        for (int fps : new int[] {30, 60, 144, 240}) {
            var landing = new LiftBlockData(LiftRegistries.DEVICES.get("lift_door_1").get(),
                    BlockPos.ZERO, state, LiftBlockData.Kind.DOOR);
            var frame = new LiftClient.DoorFrame(0, 0);
            int tick = 0;
            float previous = 0;
            for (int index = 0; index <= Math.ceil(fps * 1.3); index++) {
                double time = index * 20.0 / fps;
                while (tick < (int) time) {
                    tick++;
                    float target = Math.min(24, tick);
                    frame = frame.advance(target);
                    landing.setOpen((int) target);
                    LiftBlockData.clientTick(null, BlockPos.ZERO, state, landing);
                }
                float partial = (float) (time - Math.floor(time));
                float value = frame.interpolate(partial);
                assertEquals(Math.min(24, Math.max(0, time - 1)), value, 1E-5,
                        "Cabin doors stepped at tick boundaries instead of interpolating at " + fps + " FPS");
                assertEquals(value, frame.interpolate(partial), "Rendering advanced the animation");
                assertEquals(value, landing.animatedOpen(partial) * 32, 1E-5,
                        "Landing and cabin doors drifted apart at " + fps + " FPS");
                assertTrue(value >= previous, "Opening animation reversed between frames");
                previous = value;
            }
            for (int target = 23; target >= 0; target--) {
                frame = frame.advance(target);
                landing.setOpen(target);
                LiftBlockData.clientTick(null, BlockPos.ZERO, state, landing);
                assertEquals(target + 0.5F, frame.interpolate(0.5F), 1E-5);
                assertEquals(frame.interpolate(0.5F), landing.animatedOpen(0.5F) * 32, 1E-5);
                assertEquals(target, landing.animatedOpen(1) * 32, 1E-5,
                        "Landing animation accumulated delay during closing");
            }
            frame = frame.advance(1);
            assertEquals(0, frame.interpolate(0), "Reversing closed doors jumped the animation");
            assertEquals(0.5F, frame.interpolate(0.5F));
        }
    }

    @Test
    public void emergencyLightingDimsAndReddensTheInteriorWithoutChangingTheExterior() {
        var model = new ModelLift1(4, 3, 3, false);
        var texture = new ResourceLocation("mtr", "textures/entity/lift_1.png");
        List<Vertices> normal = new ArrayList<>();
        List<Vertices> emergency = new ArrayList<>();
        model.renderCab(new PoseStack(), layer -> {
            var vertices = new Vertices();
            normal.add(vertices);
            return vertices;
        }, texture, LightTexture.FULL_BRIGHT, 0, 0, 0xFF2244FF, false, false);
        model.renderCab(new PoseStack(), layer -> {
            var vertices = new Vertices();
            emergency.add(vertices);
            return vertices;
        }, texture, LightTexture.FULL_BRIGHT, 0, 0, 0xFF2244FF, false, true);
        for (int stage : new int[] {0, 1, 3}) {
            assertFalse(emergency.get(stage).colors.isEmpty());
            assertTrue(emergency.get(stage).colors.stream().allMatch(rgb ->
                    rgb[0] < 255 && rgb[0] > 4 * rgb[1] && rgb[0] > 4 * rgb[2]));
            assertFalse(emergency.get(stage).lights.isEmpty());
            assertTrue(emergency.get(stage).lights.stream().allMatch(light -> light[0] == 4 * 16 && light[1] == 0),
                    "Emergency lighting retained daylight or full brightness");
        }
        for (int stage : new int[] {2, 4}) {
            assertArrayEquals(normal.get(stage).colors.get(0), emergency.get(stage).colors.get(0));
            assertArrayEquals(normal.get(stage).lights.get(0), emergency.get(stage).lights.get(0));
        }
        assertTrue(normal.get(0).lights.stream().anyMatch(light -> light[1] > 0));
    }

    @Test
    public void musicFadesWithinFourBlocksOfTheCabinAndCannotPassItsClosedShell() {
        var world = net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int[] size : new int[][] {{2, 2}, {3, 7}, {16, 16}}) {
                var cab = new LiftCab(1, List.of(BlockPos.ZERO), new LiftConfiguration(8, size[0], size[1],
                        2, 0, -4, true, LiftConfiguration.Style.TRANSPARENT, facing), 0);
                cab.musicEnabled = true;
                cab.frontCanOpen = true;
                cab.backCanOpen = true;
                Vec3 inside = cab.center().add(0, 1, 0);
                assertEquals(1, LiftCabMusic.gain(cab, inside, world), 1E-6, "Closed cabin muted its own interior");
                double depth = size[1] / 2.0 - 0.125;
                Vec3 front = inside.add(-facing.getStepX() * (depth + 1), 0, -facing.getStepZ() * (depth + 1));
                assertEquals(0, LiftCabMusic.gain(cab, front, world), "Music escaped a closed cabin door");
                cab.motion.restore(new mtr.port.LiftMotion.Snapshot(0, 0, mtr.port.LiftMotion.Travel.NONE, true, 24, List.of()));
                for (double distance : new double[] {0.01, 1, 2, 3.999, 4, 4.001}) {
                    for (int sign : new int[] {-1, 1}) {
                        Vec3 outside = inside.add(sign * facing.getStepX() * (depth + distance), 0,
                                sign * facing.getStepZ() * (depth + distance));
                        assertEquals(Math.max(0, 1 - distance / 4), LiftCabMusic.gain(cab, outside, world), 1E-5,
                                "Incorrect front/rear edge fade: " + facing + ", distance=" + distance);
                    }
                }
                var across = facing.getClockWise();
                double width = size[0] / 2.0 - 0.125;
                Vec3 side = inside.add(across.getStepX() * (width + 0.1), 0, across.getStepZ() * (width + 0.1));
                assertEquals(0, LiftCabMusic.gain(cab, side, world), "Music passed through a cabin side wall");
                assertFalse(LiftCabMusic.shouldTrack(cab,
                        inside.add(across.getStepX() * (width + 4), 0, across.getStepZ() * (width + 4))));
                assertEquals(0, LiftCabMusic.gain(cab, cab.center().add(0, 4.1, 0), world), "Music passed through the roof");
                assertEquals(0, LiftCabMusic.gain(cab, cab.center().add(0, -0.1, 0), world), "Music passed through the floor");
                Vec3 corner = inside.add(facing.getStepX() * (depth + 3) + across.getStepX() * (width + 3), 0,
                        facing.getStepZ() * (depth + 3) + across.getStepZ() * (width + 3));
                assertFalse(LiftCabMusic.shouldTrack(cab, corner), "Range used a square instead of actual distance");
                cab.frontCanOpen = false;
                assertEquals(0, LiftCabMusic.gain(cab, front, world), "Unavailable doorway leaked music");
                cab.motion.restore(new mtr.port.LiftMotion.Snapshot(0, 0.1, mtr.port.LiftMotion.Travel.UP,
                        false, 0, List.of(new mtr.port.LiftQueue.Stop(12, true))));
                assertEquals(0, LiftCabMusic.gain(cab, front, world), "Moving cabin lost acoustic wall/door occlusion");
                assertEquals(1, LiftCabMusic.gain(cab, inside, world), 1E-6);
            }
        }
    }

    @Test
    public void musicRespectsWorldWallsAndLandingDoorsWithoutRestartingItsNearbyStream() throws Exception {
        var world = new SoundTestBlocks();
        var cab = new LiftCab(1, List.of(BlockPos.ZERO), new LiftConfiguration(8, 3, 3, 1, 0, 1,
                false, LiftConfiguration.Style.OPAQUE, Direction.NORTH), 0);
        var inside = cab.center().add(0, 1, 0);
        var outside = new net.minecraft.world.phys.Vec3(0.5, 1.5, 3.875);
        assertFalse(LiftCabMusic.shouldTrack(cab, inside));
        cab.musicEnabled = true;
        cab.frontCanOpen = true;
        cab.motion.restore(new mtr.port.LiftMotion.Snapshot(0, 0, mtr.port.LiftMotion.Travel.NONE, true, 24, List.of()));
        assertEquals(0.5F, LiftCabMusic.gain(cab, outside, world), 1E-6, "Open doorway did not pass music without rider membership");
        var sound = new LiftCabMusic(cab, inside, world);
        assertFalse(sound.isRelative(), "Music remained attached to the listener instead of the cabin");
        assertEquals(net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, sound.getAttenuation(),
                "Native center-based attenuation would override the cabin-boundary fade");
        assertEquals(inside.x, sound.getX(), 1E-6);
        assertEquals(inside.y, sound.getY(), 1E-6);
        assertEquals(inside.z, sound.getZ(), 1E-6);
        try (var stream = getClass().getResourceAsStream("/assets/mtr/sounds.json")) {
            assertNotNull(stream);
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var definition = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("elevator_music")
                        .getAsJsonArray("sounds").get(0).getAsJsonObject();
                var resolved = new net.minecraft.client.resources.sounds.Sound(
                        definition.get("name").getAsString(),
                        net.minecraft.util.valueproviders.ConstantFloat.of(1), net.minecraft.util.valueproviders.ConstantFloat.of(1),
                        1, net.minecraft.client.resources.sounds.Sound.Type.FILE, definition.get("stream").getAsBoolean(),
                        false, 16);
                // Supply the resolved asset without starting an audio device in this test.
                var asset = net.minecraft.client.resources.sounds.AbstractSoundInstance.class.getDeclaredField("sound");
                asset.setAccessible(true);
                asset.set(sound, resolved);
            }
        }
        var obstacle = new BlockPos(0, 1, 2);
        for (var block : List.of(net.minecraft.world.level.block.Blocks.STONE, net.minecraft.world.level.block.Blocks.GLASS)) {
            world.blocks.put(obstacle, block.defaultBlockState());
            assertEquals(0, LiftCabMusic.gain(cab, outside, world), "World wall did not block music: " + block);
            sound.refresh(cab, outside, world);
            assertEquals(0, sound.getVolume(), "Occluded stream remained audible");
            assertFalse(sound.isStopped(), "A temporary obstruction restarted the track");
            world.blocks.clear();
            sound.refresh(cab, outside, world);
            assertEquals(0.175F, sound.getVolume(), 1E-6, "Clearing the obstruction did not restore the existing stream");
        }
        var closed = net.minecraft.world.level.block.Blocks.IRON_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        world.blocks.put(obstacle, closed);
        assertEquals(0, LiftCabMusic.gain(cab, outside, world), "Closed world door leaked music");
        world.blocks.put(obstacle, closed.setValue(BlockStateProperties.OPEN, true));
        assertEquals(0.5F, LiftCabMusic.gain(cab, outside, world), 1E-6, "Open world door still muted music");
        var landingState = LiftRegistries.DOOR_ODD.get().defaultBlockState();
        var landing = new LiftBlockData(LiftRegistries.DEVICES.get("lift_door_odd_1").get(), obstacle,
                landingState, LiftBlockData.Kind.DOOR);
        world.blocks.put(obstacle, landingState);
        world.entities.put(obstacle, landing);
        assertEquals(0, LiftCabMusic.gain(cab, outside, world), "Closed elevator landing door leaked music");
        landing.setOpen(24);
        assertEquals(0.5F, LiftCabMusic.gain(cab, outside, world), 1E-6, "Open elevator landing door still muted music");
        world.blocks.clear();
        world.entities.clear();
        cab.setMusicVolume(70);
        cab.motion.restore(new mtr.port.LiftMotion.Snapshot(8, 0, mtr.port.LiftMotion.Travel.NONE, false, 0, List.of()));
        inside = cab.center().add(0, 1, 0);
        sound.refresh(cab, inside, world);
        assertEquals(0.7F, sound.getVolume(), 1E-6, "Changing the slider did not update the existing stream");
        assertEquals(9, sound.getY(), 1E-6, "Music did not follow the moving cabin");
        assertTrue(sound.isLooping());
        cab.setMusicVolume(0);
        assertFalse(LiftCabMusic.shouldTrack(cab, inside), "Muted cabin music still played");
        cab.setMusicVolume(100);
        assertTrue(LiftCabMusic.shouldTrack(cab, inside), "Raising volume did not restore enabled music");
        assertTrue(cab.musicEnabled, "Muting changed the saved on/off preference");
        cab.setOutOfService(true);
        assertFalse(LiftCabMusic.shouldTrack(cab, inside));
        cab.setOutOfService(false);
        assertTrue(LiftCabMusic.shouldTrack(cab, inside));
        cab.musicEnabled = false;
        assertFalse(LiftCabMusic.shouldTrack(cab, inside));
        assertFalse(LiftCabMusic.shouldTrack(null, inside));
    }

    @Test
    public void rendersDoorSignsAndSillsWithoutOverlappingReverseFaces() {
        var renderer = new LiftDeviceRenderer(null);
        for (String id : List.of("lift_door_1", "lift_door_odd_1")) {
            for (var side : EscalatorBlocks.Side.values()) {
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
                        var state = (id.equals("lift_door_1") ? LiftRegistries.DOOR_EVEN.get()
                                : LiftRegistries.DOOR_ODD.get()).defaultBlockState()
                                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half)
                                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                                .setValue(LiftControlBlocks.UNLOCKED, false)
                                .setValue(LiftControlBlocks.TEMP, false)
                                .setValue(EscalatorBlocks.SIDE, side);
                        if (state.hasProperty(LiftControlBlocks.ODD)) state = state.setValue(LiftControlBlocks.ODD, false);
                        var door = new LiftBlockData(LiftRegistries.DEVICES.get(id).get(), BlockPos.ZERO,
                                state, LiftBlockData.Kind.DOOR);
                        List<RenderType> layers = new ArrayList<>();
                        renderer.render(door, 0, new PoseStack(), layer -> {
                            layers.add(layer);
                            return new Vertices();
                        }, 0, 0);
                        List<RenderType> expected = new ArrayList<>();
                        expected.add(RenderType.entityCutout(new ResourceLocation("mtr",
                                "textures/block/lift_door_" + (half == DoubleBlockHalf.UPPER ? "top" : "bottom")
                                        + "_" + side.name().toLowerCase(java.util.Locale.ROOT) + "_1.png")));
                        if (half == DoubleBlockHalf.UPPER) {
                            expected.add(RenderType.entityCutout(new ResourceLocation("mtr",
                                    "textures/sign/door_not_in_use.png")));
                        }
                        assertEquals(expected, layers,
                                "Door sills and zero-depth signs must cull their overlapping reverse faces");
                    }
                }
            }
        }
    }

    @Test
    public void loadsStaticDeviceTexturesAndEveryDoorLeaf() throws Exception {
        List<ResourceLocation> textures = new ArrayList<>();
        for (var field : LiftDeviceRenderer.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == ResourceLocation.class) {
                field.setAccessible(true);
                textures.add((ResourceLocation) field.get(null));
            }
        }
        textures.add(new ResourceLocation("mtr", "textures/entity/lift_1.png"));
        for (String half : List.of("top", "bottom")) {
            for (String side : List.of("left", "right")) {
                textures.add(new ResourceLocation("mtr",
                        "textures/block/lift_door_" + half + "_" + side + "_1.png"));
            }
        }
        for (ResourceLocation texture : textures) {
            try (var stream = getClass().getResourceAsStream("/assets/" + texture.getNamespace() + "/" + texture.getPath())) {
                assertNotNull(stream, "Missing renderer texture " + texture);
                assertNotNull(ImageIO.read(stream), "Unreadable renderer texture " + texture);
            }
        }
    }

    @Test
    public void wallAndDoorStylesChooseIndependentCulledLayersWithoutAddingGeometry() {
        var texture = new ResourceLocation("mtr", "textures/entity/lift_1.png");
        var model = new ModelLift1(4, 3, 3, true);
        List<Vertices> baseline = new ArrayList<>();
        for (int combination = 0; combination < 4; combination++) {
            boolean opaque = (combination & 1) != 0;
            boolean opaqueDoors = (combination & 2) != 0;
            List<RenderType> layers = new ArrayList<>();
            List<Vertices> geometry = new ArrayList<>();
            model.renderCab(new PoseStack(), layer -> {
                layers.add(layer);
                var vertices = new Vertices();
                geometry.add(vertices);
                return vertices;
            }, texture, 0, 0, 0, -1, opaque, opaqueDoors, false);
            var surface = opaque ? LiftModelBase.ENCLOSED_TEXTURE : texture;
            var doors = opaqueDoors ? LiftModelBase.ENCLOSED_TEXTURE : texture;
            assertEquals(List.of(RenderType.entityCutout(texture), RenderType.entityCutout(surface),
                    opaque ? RenderType.entitySolid(surface) : RenderType.entityTranslucentCull(surface),
                    RenderType.entityCutout(doors),
                    opaqueDoors ? RenderType.entitySolid(doors) : RenderType.entityTranslucentCull(doors)), layers,
                    "Unculled coplanar faces expose the reverse-side UVs and fight with the cabin floor");
            assertTrue(geometry.stream().allMatch(vertices -> !vertices.positions.isEmpty()));
            if (combination == 0) baseline.addAll(geometry);
            else {
                for (int stage = 0; stage < geometry.size(); stage++) {
                    assertEquals(baseline.get(stage).positions.size(), geometry.get(stage).positions.size(),
                            "Enclosure added floor/ceiling or door geometry");
                    for (int vertex = 0; vertex < geometry.get(stage).positions.size(); vertex++) {
                        assertArrayEquals(baseline.get(stage).positions.get(vertex), geometry.get(stage).positions.get(vertex));
                    }
                }
            }
        }
    }

    @Test
    public void floorAndCeilingHaveContinuousSingleLayerCoverageAtEveryCabWidthAndDepth() {
        for (int width = 2; width <= 16; width++) {
            for (int depth = 2; depth <= 16; depth++) {
                for (boolean doubleSided : new boolean[] {false, true}) {
                    int height = (width + depth) % 2 == 0 ? 4 : 9;
                    var model = new ModelLift1(height, width, depth, doubleSided);
                    var vertices = new Vertices();
                    for (var stage : List.of(LiftModelBase.RenderStage.INTERIOR, LiftModelBase.RenderStage.EXTERIOR)) {
                        model.render(new PoseStack(), vertices, stage, 0, 0, 0, 0, 0, 0, 1, false, false);
                    }
                    String context = width + "x" + depth + ", height=" + height + ", double-sided=" + doubleSided;
                    assertHorizontalCoverage(vertices, 0, -1, width / 2F - 0.125F, depth / 2F - 0.125F,
                            "Floor " + context);
                    assertHorizontalCoverage(vertices, -height / 2F, 1, width / 2F - 0.125F, depth / 2F - 0.125F,
                            "Ceiling " + context);
                }
            }
        }
    }

    private static void assertHorizontalCoverage(Vertices vertices, float y, float normalY,
                                                  float halfWidth, float halfDepth, String context) {
        List<float[]> faces = new ArrayList<>();
        var cuts = new java.util.TreeSet<Float>();
        cuts.add(-halfDepth);
        cuts.add(halfDepth);
        for (int first = 0; first < vertices.positions.size(); first += 4) {
            if (Math.abs(vertices.normals.get(first)[1] - normalY) > 1E-5) continue;
            float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
            float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            boolean onPlane = true;
            for (int corner = 0; corner < 4; corner++) {
                var pos = vertices.positions.get(first + corner);
                onPlane &= Math.abs(pos[1] - y) < 1E-5;
                minX = Math.min(minX, pos[0]);
                maxX = Math.max(maxX, pos[0]);
                minZ = Math.min(minZ, pos[2]);
                maxZ = Math.max(maxZ, pos[2]);
            }
            if (!onPlane || maxX - minX < 1E-5 || maxZ - minZ < 1E-5) continue;
            faces.add(new float[] {minX, maxX, minZ, maxZ});
            cuts.add(net.minecraft.util.Mth.clamp(minZ, -halfDepth, halfDepth));
            cuts.add(net.minecraft.util.Mth.clamp(maxZ, -halfDepth, halfDepth));
        }
        var rows = new ArrayList<>(cuts);
        for (int row = 1; row < rows.size(); row++) {
            if (rows.get(row) - rows.get(row - 1) < 1E-5) continue;
            float z = (rows.get(row) + rows.get(row - 1)) / 2;
            var spans = faces.stream().filter(face -> z > face[2] && z < face[3])
                    .map(face -> new float[] {Math.max(-halfWidth, face[0]), Math.min(halfWidth, face[1])})
                    .filter(span -> span[1] - span[0] > 1E-5)
                    .sorted(java.util.Comparator.comparingDouble(span -> span[0])).toList();
            float covered = -halfWidth;
            for (var span : spans) {
                assertEquals(covered, span[0], 1E-5, context + ": hole or duplicate at x=" + covered + ", z=" + z);
                covered = span[1];
            }
            assertEquals(halfWidth, covered, 1E-5, context + ": uncovered edge at z=" + z);
        }
    }

    @Test
    public void retainsCabFloorAndCeilingAcrossOriginalCustomizationLimits() {
        for (int[] size : new int[][] {{4, 2, 2}, {9, 3, 4}, {32, 16, 16}}) {
            for (boolean doubleSided : new boolean[] {false, true}) {
                var vertices = new Vertices();
                var model = new ModelLift1(size[0], size[1], size[2], doubleSided);
                model.render(new PoseStack(), vertices, LiftModelBase.RenderStage.INTERIOR,
                        0, 0, 0, 0, 0, 0, 1, false, false);
                assertFalse(vertices.positions.isEmpty());
                double minY = vertices.positions.stream().mapToDouble(vertex -> vertex[1]).min().orElseThrow();
                double maxY = vertices.positions.stream().mapToDouble(vertex -> vertex[1]).max().orElseThrow();
                assertEquals(-size[0] / 2.0, minY, 0.001, "Cab ceiling or half-block height conversion changed");
                assertEquals(0, maxY, 0.001, "Cab floor no longer aligns with its simulated rider position");
                double minX = vertices.positions.stream().mapToDouble(vertex -> vertex[0]).min().orElseThrow();
                double maxX = vertices.positions.stream().mapToDouble(vertex -> vertex[0]).max().orElseThrow();
                double halfWidth = size[1] == 2 ? 1 : size[1] / 2.0 - 2 / 16.0;
                assertEquals(-halfWidth, minX, 0.001, "Original two-pixel edge-tile inset changed");
                assertEquals(halfWidth, maxX, 0.001, "Original two-pixel edge-tile inset changed");
            }
        }
    }

    @Test
    public void animatesOriginalDoorLeavesWithoutChangingCabGeometryCount() {
        var model = new ModelLift1(4, 3, 3, true);
        for (boolean front : new boolean[] {false, true}) {
            var closed = new Vertices();
            var open = new Vertices();
            for (var stage : List.of(LiftModelBase.RenderStage.INTERIOR, LiftModelBase.RenderStage.EXTERIOR,
                    LiftModelBase.RenderStage.INTERIOR_DOORS, LiftModelBase.RenderStage.EXTERIOR_DOORS)) {
                model.render(new PoseStack(), closed, stage, 0, 0, 0, 0, 0, 0, 1, false, false);
                model.render(new PoseStack(), open, stage, 0, 0, 0, front ? 12 : 0, front ? 0 : 12, 0, 1, false, false);
            }
            assertEquals(closed.positions.size(), open.positions.size());
            long moved = 0;
            for (int index = 0; index < closed.positions.size(); index++) {
                var before = closed.positions.get(index);
                var after = open.positions.get(index);
                if (!java.util.Arrays.equals(before, after)) {
                    moved++;
                    assertEquals(0.75F, Math.abs(after[0] - before[0]), 1E-5, "Door leaf travel changed");
                    assertEquals(before[1], after[1], 1E-5);
                    assertEquals(before[2], after[2], 1E-5);
                    assertEquals(front, before[2] < 0, "Opening one doorway moved the other doorway");
                }
            }
            assertTrue(moved > 0, "Cab doors did not move");
            assertTrue(moved < closed.positions.size(), "Opening the doors moved the whole cab");
        }
    }

    @Test
    public void rendersButtonsAndPanelDisplaysInFrontOfTheirOriginalModelFaces() throws Exception {
        for (String model : new String[] {"lift_buttons_1", "lift_panel_even_1_left", "lift_panel_odd_1_middle",
                "lift_panel_even_2_left", "lift_panel_odd_2_middle"}) {
            double front = 0;
            int depthPixels;
            try (var stream = getClass().getResourceAsStream("/assets/mtr/models/block/" + model + ".json")) {
                assertNotNull(stream, "Missing original model " + model);
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    var elements = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements");
                    depthPixels = elements.get(0).getAsJsonObject().getAsJsonArray("to").get(2).getAsInt();
                    for (var element : elements) {
                        front = Math.max(front, element.getAsJsonObject().getAsJsonArray("to").get(2).getAsDouble() / 16);
                    }
                }
            }
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                var pose = new PoseStack();
                pose.translate(0.5, 0, 0.5);
                LiftDeviceRenderer.positionDeviceFace(pose, facing, depthPixels, !model.equals("lift_buttons_1"));
                var center = pose.last().pose().transformPosition(new Vector3f());
                double outward = -(center.x - 0.5) * facing.getStepX() - (center.z - 0.5) * facing.getStepZ();
                assertTrue(outward - (front - 0.5) >= 0.001,
                        model + " display is behind its metal/decorative face for " + facing);
                var normal = pose.last().pose().transformDirection(new Vector3f(0, 0, -1));
                assertEquals(1, -normal.x * facing.getStepX() - normal.z * facing.getStepZ(), 1E-6,
                        "Display must face away from its supporting wall");
            }
        }
    }

    @Test
    public void stacksMultilingualFloorLabelsWithinTheirDisplayAndAheadOfTheBackground() {
        var labels = new ArrayList<String>();
        var corners = new ArrayList<Vector3f>();
        Font font = new Font(resource -> { throw new AssertionError("Glyph textures are not needed for layout"); }, false) {
            @Override public int width(FormattedText text) { return text.getString().length() * 6; }
            @Override public int drawInBatch(Component text, float x, float y, int color, boolean shadow,
                    Matrix4f matrix, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
                labels.add(text.getString());
                corners.add(matrix.transformPosition(new Vector3f(x, y, 0)));
                corners.add(matrix.transformPosition(new Vector3f(x + width(text), y + lineHeight, 0)));
                return width(text);
            }
        };
        var pose = new PoseStack();
        LiftDeviceRenderer.drawText(font, false, pose, type -> {
            throw new AssertionError("Font layout must use the supplied text renderer");
        }, "G||GROUND|", 0, 0, 0.1875F, 0.1875F, -1);
        assertEquals(List.of("G", "GROUND"), labels);
        assertTrue(corners.stream().allMatch(pos -> Math.abs(pos.x) <= 0.1875F / 2 + 1E-6
                && Math.abs(pos.y) <= 0.1875F / 2 + 1E-6), "Text exceeds its floor-number display");
        assertTrue(corners.get(1).y <= corners.get(2).y, "Multilingual lines overlap");
        assertTrue(corners.stream().allMatch(pos -> pos.z < -0.001F), "Text is hidden behind its background");
        assertEquals(new Matrix4f(), pose.last().pose(), "Drawing text leaked its pose into the next display");
    }

    private static final class SoundTestBlocks implements net.minecraft.world.level.BlockGetter {
        final java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> blocks = new java.util.HashMap<>();
        final java.util.Map<BlockPos, net.minecraft.world.level.block.entity.BlockEntity> entities = new java.util.HashMap<>();

        @Override public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }

        @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) {
            return entities.get(pos);
        }

        @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
    }

    private static final class Vertices implements VertexConsumer {
        final List<float[]> positions = new ArrayList<>();
        final List<int[]> colors = new ArrayList<>();
        final List<int[]> lights = new ArrayList<>();
        final List<float[]> normals = new ArrayList<>();
        @Override public VertexConsumer vertex(double x, double y, double z) {
            positions.add(new float[] {(float) x, (float) y, (float) z});
            return this;
        }
        @Override public VertexConsumer color(int red, int green, int blue, int alpha) {
            colors.add(new int[] {red, green, blue, alpha});
            return this;
        }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) {
            lights.add(new int[] {u, v});
            return this;
        }
        @Override public VertexConsumer normal(float x, float y, float z) {
            normals.add(new float[] {x, y, z});
            return this;
        }
        @Override public void endVertex() {}
        @Override public void defaultColor(int red, int green, int blue, int alpha) {}
        @Override public void unsetDefaultColor() {}
    }
}
