package mtr.port.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import mtr.port.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LiftClient implements ClientModInitializer {
    public record Floor(String number, String description, Direction facing) {}
    private record Model(LiftConfiguration configuration, ModelLift1 model) {}
    record DoorFrame(float previous, float current) {
        DoorFrame advance(float value) { return new DoorFrame(current, value); }
        float interpolate(float partial) { return Mth.lerp(Mth.clamp(partial, 0, 1), previous, current); }
    }
    public static final Map<Long, LiftCab> CABS = new LinkedHashMap<>();
    public static final Map<BlockPos, Floor> FLOORS = new HashMap<>();
    public static final Map<Long, LiftConfiguration> PREVIEWS = new HashMap<>();
    public static final KeyMapping MENU = new KeyMapping("key.mtr.lift_menu", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Z, "category.mtr.keybinding");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("mtr", "textures/entity/lift_1.png");
    private static final Map<Long, Vec3> PREVIOUS = new HashMap<>();
    private static final Map<Long, Vec3> CURRENT = new HashMap<>();
    private static final Map<Long, DoorFrame> DOOR_FRAMES = new HashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel currentLevel;
    private static final Map<Long, Model> MODELS = new HashMap<>();
    private static Long riding;
    private static LiftCab.Rider localPosition;
    private static LiftRiderState synchronizedRiderState;
    private static net.minecraft.client.player.LocalPlayer synchronizedRiderPlayer;
    private static LiftRiderState ridingState;
    private static net.minecraft.client.player.LocalPlayer ridingPlayer;
    private static Boolean sentVr;
    private static Field vrRunning;
    private static long ticks;

    public LiftClient() {}

    public static void accept(CompoundTag tag) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !tag.getString("dimension").equals(minecraft.level.dimension().location().toString())) return;
        if (currentLevel != minecraft.level) { clear(); currentLevel = minecraft.level; }
        if (!tag.contains("lifts", Tag.TAG_LIST)) throw new IllegalArgumentException("Missing synchronized lift list");
        Map<Long, LiftCab> next = new LinkedHashMap<>();
        FLOORS.clear();
        for (Tag entry : tag.getList("lifts", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) entry;
            LiftCab cab = LiftCab.read(data, true);
            next.put(cab.id, cab);
            for (Tag value : data.getList("floor_data", Tag.TAG_COMPOUND)) {
                CompoundTag floor = (CompoundTag) value;
                FLOORS.put(BlockPos.of(floor.getLong("pos")), new Floor(floor.getString("floor_number"),
                        floor.getString("floor_description"), Direction.from2DDataValue(floor.getInt("facing"))));
            }
        }
        LiftRiderState nextRiderState = null;
        if (tag.contains("rider_state")) {
            if (!tag.contains("rider_state", Tag.TAG_COMPOUND)) {
                throw new IllegalArgumentException("Invalid synchronized lift rider state");
            }
            nextRiderState = LiftRiderState.read(tag.getCompound("rider_state"));
            LiftCab cab = next.get(nextRiderState.cabId());
            if (minecraft.player == null || cab == null || !cab.riders.containsKey(minecraft.player.getUUID())) {
                throw new IllegalArgumentException("Synchronized rider state does not match its cabin");
            }
        }
        synchronizedRiderState = nextRiderState;
        synchronizedRiderPlayer = nextRiderState == null ? null : minecraft.player;
        CABS.clear();
        CABS.putAll(next);
        PREVIOUS.keySet().retainAll(next.keySet());
        CURRENT.keySet().retainAll(next.keySet());
        DOOR_FRAMES.keySet().retainAll(next.keySet());
        MODELS.keySet().retainAll(next.keySet());
    }

    public static Floor floor(BlockPos pos) {
        Floor metadata = FLOORS.get(pos);
        if (metadata != null) return metadata;
        var level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(pos) instanceof LiftFloorData data) {
            return new Floor(data.floorNumber(), data.floorDescription(), data.getBlockState().getValue(LiftTrackBlock.FACING));
        }
        return new Floor("", "", Direction.NORTH);
    }

    public static void send(LiftPackets.Action action, CompoundTag data) {
        ClientPlayNetworking.send(new LiftPackets.Command(action, data));
    }

    public static boolean vr() {
        if (vrRunning == null) return false;
        try {
            return vrRunning.getBoolean(null);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Cannot read Vivecraft VR mode", exception);
        }
    }

    private static void openEditor(CompoundTag data) {
        Minecraft minecraft = Minecraft.getInstance();
        switch (data.getString("editor")) {
            case "cab" -> minecraft.setScreen(new LiftScreens.Customization(LiftCab.read(data, true)));
            case "floor" -> minecraft.setScreen(new LiftScreens.FloorEditor(data));
            case "movement_reset" -> {
                releaseLocalRider();
                synchronizedRiderState = null;
                synchronizedRiderPlayer = null;
                if (minecraft.player != null) LiftRiderState.reset(minecraft.player);
            }
            default -> throw new IllegalArgumentException("Unknown lift editor");
        }
    }

    private static void releaseLocalRider() {
        if (ridingPlayer != null && ridingState != null && ridingState.transporting()) ridingState.restore(ridingPlayer);
        riding = null;
        localPosition = null;
        ridingState = null;
        ridingPlayer = null;
    }

    private static void clear() {
        LiftCabMusic.clear();
        releaseLocalRider();
        synchronizedRiderState = null;
        synchronizedRiderPlayer = null;
        sentVr = null;
        currentLevel = null;
        CABS.clear();
        FLOORS.clear();
        PREVIEWS.clear();
        PREVIOUS.clear();
        CURRENT.clear();
        DOOR_FRAMES.clear();
        MODELS.clear();
    }

    @Override public void onInitializeClient() {
                LiftClientConfig.load();
                ClientPlayNetworking.registerGlobalReceiver(LiftPackets.State.TYPE, (payload, context) -> accept(payload.data()));
                ClientPlayNetworking.registerGlobalReceiver(LiftPackets.Editor.TYPE, (payload, context) -> openEditor(payload.data()));
                LiftCabCollision.clientCabs(level -> currentLevel == level && Minecraft.getInstance().level == level
                        ? CABS.values() : java.util.List.of());
                for (var item : new LiftLinkItem[] {LiftRegistries.CONNECTOR.get(), LiftRegistries.REMOVER.get()}) {
                    net.minecraft.client.renderer.item.ItemProperties.register(item,
                            ResourceLocation.fromNamespaceAndPath("mtr", "selected"),
                            (stack, level, entity, seed) -> stack.getOrDefault(
                                    net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                                    net.minecraft.world.item.component.CustomData.EMPTY).copyTag().contains("pos", Tag.TAG_LONG) ? 1 : 0);
                }
                if (FabricLoader.getInstance().isModLoaded("vivecraft")) {
                    try {
                        vrRunning = Class.forName("org.vivecraft.client_vr.VRState").getField("VR_RUNNING");
                    } catch (ReflectiveOperationException exception) {
                        throw new IllegalStateException("Installed Vivecraft does not expose its supported VR state API", exception);
                    }
                }
        KeyBindingHelper.registerKeyBinding(MENU);
        LiftRegistries.ENTITY_TYPES.forEach(type -> EntityRendererRegistry.register(type, NoopRenderer::new));
        LiftRegistries.DEVICES.values().forEach(type -> BlockEntityRendererRegistry.register(type.get(), LiftDeviceRenderer::new));
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public ResourceLocation getFabricId() { return ResourceLocation.fromNamespaceAndPath("mtr", "client_reload"); }
            @Override public void onResourceManagerReload(ResourceManager manager) {
                MODELS.clear(); LiftDisplayTextures.clear(); LiftCabMusic.clear();
            }
        });
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> {
            var level = Minecraft.getInstance().level;
            return !(level != null && hit instanceof BlockHitResult block
                    && level.getBlockState(block.getBlockPos()).getBlock() instanceof LiftDoorBlock);
        });
        ClientTickEvents.END_CLIENT_TICK.register(Gameplay::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(Gameplay::render);
    }

    public static final class Gameplay {
        public static void tick(Minecraft minecraft) {
            if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) {
                clear();
                return;
            }
            if (!ClientPlayNetworking.canSend(LiftPackets.Command.TYPE)) {
                clear();
                return;
            }
            ticks++;
            if (currentLevel != minecraft.level) { clear(); currentLevel = minecraft.level; }
            for (LiftCab value : CABS.values()) {
                PREVIOUS.put(value.id, CURRENT.getOrDefault(value.id, value.center()));
                CURRENT.put(value.id, value.center());
                float door = value.motion.landingDoorValue();
                DOOR_FRAMES.compute(value.id, (id, frame) -> frame == null
                        ? new DoorFrame(door, door) : frame.advance(door));
                for (var rider : value.riders.entrySet()) {
                    var remote = minecraft.level.getPlayerByUUID(rider.getKey());
                    if (value.motion.isMoving() && remote != null && remote != minecraft.player) {
                        remote.setPos(value.riderPosition(rider.getValue()));
                    }
                }
            }
            boolean vr = vr();
            if (sentVr == null || sentVr != vr) {
                CompoundTag data = new CompoundTag();
                data.putBoolean("enabled", vr);
                send(LiftPackets.Action.VR, data);
                sentVr = vr;
            }
            LiftCab cab = synchronizedRiderState == null || synchronizedRiderPlayer != minecraft.player
                    ? null : CABS.get(synchronizedRiderState.cabId());
            LiftCabMusic.update();
            if (cab == null) {
                releaseLocalRider();
                while (MENU.consumeClick()) {}
            } else {
                if (riding == null || riding != cab.id || ridingPlayer != minecraft.player) {
                    releaseLocalRider();
                    ridingState = synchronizedRiderState;
                    ridingPlayer = minecraft.player;
                    riding = cab.id;
                    localPosition = cab.riders.get(minecraft.player.getUUID());
                }
                if (ridingState.transporting() && !synchronizedRiderState.transporting()) {
                    ridingState.restore(minecraft.player);
                }
                if (!ridingState.transporting() && synchronizedRiderState.transporting()) {
                    localPosition = cab.riders.get(minecraft.player.getUUID());
                }
                ridingState = synchronizedRiderState;
                if (ridingState.transporting()) {
                    Vec3 movement = new Vec3(Math.abs(minecraft.player.xxa) > 0.5F ? Math.copySign(0.25, minecraft.player.xxa) : 0,
                            0, Math.abs(minecraft.player.zza) > 0.5F ? Math.copySign(0.25, minecraft.player.zza) : 0)
                            .yRot((float) -Math.toRadians(minecraft.player.getYRot()) - cab.yaw());
                    boolean open = cab.motion.doorValue() > 0;
                    localPosition = new LiftCab.Rider(Mth.clamp(localPosition.x() + (float) movement.x / (cab.configuration.depth() - 1),
                            open && cab.frontCanOpen ? -3 : 0, open && cab.backCanOpen ? 4 : 1),
                            Mth.clamp(localPosition.z() + (float) movement.z / (cab.configuration.width() - 1), 0.06F, 0.94F));
                    Vec3 target = cab.riderPosition(localPosition);
                    minecraft.player.setNoGravity(true);
                    minecraft.player.noPhysics = true;
                    minecraft.player.setDeltaMovement(Vec3.ZERO);
                    minecraft.player.fallDistance = 0;
                    if (vr && minecraft.player.getVehicle() instanceof LiftSeatEntity seat) {
                        seat.setPos(target);
                        seat.positionRider(minecraft.player);
                    } else {
                        minecraft.player.setPos(target);
                    }
                    if (ticks % 20 == 0) {
                        CompoundTag data = new CompoundTag();
                        data.putLong("id", cab.id);
                        data.putFloat("x", localPosition.x());
                        data.putFloat("z", localPosition.z());
                        send(LiftPackets.Action.WALK, data);
                    }
                }
                while (MENU.consumeClick()) {
                    if (minecraft.screen == null) minecraft.setScreen(new LiftScreens.Selection(cab.id));
                }
                minecraft.player.displayClientMessage(Component.translatable("gui.mtr.press_to_select_floor",
                        MENU.getTranslatedKeyMessage()), true);
            }
            if (ticks % 20 == 0) LiftDisplayTextures.expire(ticks);
        }

        public static void render(WorldRenderContext event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.level != currentLevel) return;
            var matrices = event.matrixStack();
            var buffers = event.consumers();
            float partial = event.tickCounter().getGameTimeDeltaPartialTick(false);
            Vec3 camera = event.camera().getPosition();
            double distance = LiftClientConfig.RENDER_DISTANCE.get() == 0
                    ? minecraft.options.renderDistance().get() * 16.0 * (LiftClientConfig.RENDER_DISTANCE_RATIO.get() + 1) / 8
                    : LiftClientConfig.RENDER_DISTANCE.get() * 16.0;
            for (LiftCab cab : CABS.values()) {
                LiftConfiguration configuration = PREVIEWS.getOrDefault(cab.id, cab.configuration);
                Vec3 center = PREVIOUS.getOrDefault(cab.id, cab.center()).lerp(CURRENT.getOrDefault(cab.id, cab.center()), partial);
                if (center.distanceToSqr(camera) > distance * distance
                        && (minecraft.player == null || !cab.riders.containsKey(minecraft.player.getUUID()))) continue;
                if (!event.frustum().isVisible(new AABB(center.x - configuration.width(), center.y - 1, center.z - configuration.depth(),
                        center.x + configuration.width(), center.y + configuration.height() / 2.0, center.z + configuration.depth()))) continue;
                Model model = MODELS.get(cab.id);
                if (model == null || model.configuration.height() != configuration.height()
                        || model.configuration.width() != configuration.width() || model.configuration.depth() != configuration.depth()
                        || model.configuration.doubleSided() != configuration.doubleSided()) {
                    model = new Model(configuration, new ModelLift1(configuration.height(), configuration.width(),
                            configuration.depth(), configuration.doubleSided()));
                    MODELS.put(cab.id, model);
                }
                matrices.pushPose();
                matrices.translate(center.x - camera.x, center.y - camera.y, center.z - camera.z);
                matrices.mulPose(Axis.XP.rotationDegrees(180));
                matrices.mulPose(Axis.YP.rotationDegrees(180 + configuration.facing().toYRot()));
                float door = DOOR_FRAMES.getOrDefault(cab.id,
                        new DoorFrame(cab.motion.landingDoorValue(), cab.motion.landingDoorValue())).interpolate(partial);
                model.model.renderCab(matrices, buffers, TEXTURE, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(center)),
                        cab.frontCanOpen ? door : 0,
                        cab.backCanOpen ? door : 0, cab.color == 0 ? -1 : cab.color | 0xFF000000,
                        configuration.style() == LiftConfiguration.Style.OPAQUE,
                        configuration.doorStyle() == LiftConfiguration.Style.OPAQUE, cab.motion.isOutOfService());
                for (int side = 0; side < (configuration.doubleSided() ? 2 : 1); side++) {
                    matrices.mulPose(Axis.YP.rotationDegrees(180));
                    matrices.pushPose();
                    matrices.translate(0.875, -1.5, configuration.depth() / 2.0 - 0.251);
                    LiftDeviceRenderer.indicator(matrices, buffers, cab, 0.1875F, 0.3125F);
                    matrices.popPose();
                }
                matrices.popPose();
            }
        }
    }

    public static long ticks() { return ticks; }
}
