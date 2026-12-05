package mtr.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import mtr.port.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

final class LiftDeviceRenderer implements BlockEntityRenderer<LiftBlockData> {
    private static final float SURFACE_OFFSET = 0.05F / 16;
    private static final ModelMapper LEFT = cube(28, 18, 0, 0, 0, 12, 16, 2);
    private static final ModelMapper RIGHT = cube(28, 18, 4, 0, 0, 12, 16, 2);
    private static final ModelMapper LOCKED = cube(6, 6, 5, 6, 1, 6, 6, 0);
    private static final ResourceLocation LOCK = texture("textures/sign/door_not_in_use.png");
    private static final ResourceLocation BUTTON = texture("textures/block/lift_button.png");
    private static final ResourceLocation ARROW = texture("textures/block/lift_arrow.png");
    private static final ResourceLocation CAB_ARROW = texture("textures/sign/lift_arrow.png");
    private static final ResourceLocation BLACK = texture("textures/block/black.png");

    LiftDeviceRenderer(BlockEntityRendererProvider.Context context) {}

    private static ResourceLocation texture(String path) { return new ResourceLocation("mtr", path); }

    private static ModelMapper cube(int tw, int th, int x, int y, int z, int w, int h, int d) {
        ModelDataWrapper wrapper = new ModelDataWrapper(tw, th);
        ModelMapper mapper = new ModelMapper(wrapper);
        mapper.texOffs(0, 0).addBox(x - 8, y - 16, z - 8, w, h, d, 0, false);
        wrapper.bake();
        return mapper;
    }

    @Override public boolean shouldRenderOffScreen(LiftBlockData data) { return true; }

    @Override public void render(LiftBlockData data, float partial, PoseStack matrices, MultiBufferSource buffers, int light, int overlay) {
        var state = data.getBlockState();
        Direction facing = state.getValue(LiftTrackBlock.FACING);
        matrices.pushPose();
        matrices.translate(0.5, 0, 0.5);
        if (data.kind == LiftBlockData.Kind.DOOR) {
            if (!state.getValue(LiftControlBlocks.TEMP)
                    && !(state.hasProperty(LiftControlBlocks.ODD) && state.getValue(LiftControlBlocks.ODD))) {
                boolean right = state.getValue(EscalatorBlocks.SIDE) == EscalatorBlocks.Side.RIGHT;
                boolean top = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
                matrices.mulPose(Axis.YN.rotationDegrees(facing.toYRot()));
                matrices.mulPose(Axis.XP.rotationDegrees(180));
                matrices.translate(Math.min(0.75F, data.animatedOpen(partial))
                        * (right ? -1 : 1), 0, 0);
                if (state.hasProperty(LiftControlBlocks.ODD)) matrices.translate(right ? 0.5 : -0.5, 0, 0);
                var vertices = buffers.getBuffer(RenderType.entityCutout(texture("textures/block/lift_door_"
                        + (top ? "top" : "bottom") + "_" + (right ? "right" : "left") + "_1.png")));
                (right ? RIGHT : LEFT).render(matrices, vertices, 0, 0, 0, light, overlay);
                if (top && !state.getValue(LiftControlBlocks.UNLOCKED)) {
                    matrices.translate(right ? 0.125 : -0.125, 0, 0);
                    LOCKED.render(matrices, buffers.getBuffer(RenderType.entityCutout(LOCK)), 0, 0, 0, light, overlay);
                }
            }
        } else {
            var player = Minecraft.getInstance().player;
            boolean holding = player != null && Stream.of(player.getMainHandItem(), player.getOffhandItem()).anyMatch(stack ->
                    LiftControlBlocks.linker(stack) || Block.byItem(stack.getItem()) instanceof LiftControlBlocks.Device);
            if (holding) {
                for (var floor : data.tracks()) {
                    Direction trackFacing = LiftClient.floor(floor).facing();
                    var offset = floor.subtract(data.getBlockPos());
                    var target = new net.minecraft.world.phys.Vec3(offset.getX() + trackFacing.getStepX() / 2.0,
                            offset.getY() + 0.5, offset.getZ() + trackFacing.getStepZ() / 2.0);
                    var from = new net.minecraft.world.phys.Vec3(facing.getStepX() / 2.0, 0.25, facing.getStepZ() / 2.0);
                    var normal = target.subtract(from).normalize();
                    var line = buffers.getBuffer(RenderType.lines());
                    line.vertex(matrices.last().pose(), (float) from.x, (float) from.y, (float) from.z)
                            .color(255, 255, 255, 255).normal(matrices.last().normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
                    line.vertex(matrices.last().pose(), (float) target.x, (float) target.y, (float) target.z)
                            .color(255, 255, 255, 255).normal(matrices.last().normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
                }
            }
            if (data.kind == LiftBlockData.Kind.BUTTONS) buttons(data, matrices, buffers, facing);
            else panel(data, matrices, buffers, facing);
        }
        matrices.popPose();
    }

    private static void buttons(LiftBlockData data, PoseStack pose, MultiBufferSource buffers, Direction facing) {
        boolean up = false, down = false, upCalled = false, downCalled = false;
        List<LiftCab> displays = new ArrayList<>();
        for (var floor : data.tracks()) {
            for (LiftCab cab : LiftClient.CABS.values()) {
                if (!cab.floors().contains(floor)) continue;
                up |= cab.floors().stream().anyMatch(pos -> pos.getY() > floor.getY());
                down |= cab.floors().stream().anyMatch(pos -> pos.getY() < floor.getY());
                upCalled |= cab.motion.hasRequest(floor.getY(), true);
                downCalled |= cab.motion.hasRequest(floor.getY(), false);
                if (!displays.contains(cab)) displays.add(cab);
            }
        }
        displays.sort(Comparator.comparingDouble(cab -> facing.getStepX() * (cab.center().z - data.getBlockPos().getZ())
                - facing.getStepZ() * (cab.center().x - data.getBlockPos().getX())));
        boolean hovered = Minecraft.getInstance().hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(data.getBlockPos()) && data.getBlockState().getValue(LiftControlBlocks.UNLOCKED);
        double hitY = hovered ? Minecraft.getInstance().hitResult.getLocation().y - data.getBlockPos().getY() : 0;
        positionDeviceFace(pose, facing, 1, false);
        if (up) quad(pose, buffers, BUTTON, -1.5F / 16, (down ? 4.5F : 2.5F) / 16,
                3F / 16, 3F / 16, 0, 1, 1, 0, upCalled ? 0xFFFF0000 : hovered && (!down || hitY > 0.25 && hitY < 0.5) ? 0xFFFFAAAA : 0xFF808080);
        if (down) quad(pose, buffers, BUTTON, -1.5F / 16, (up ? 0.5F : 2.5F) / 16,
                3F / 16, 3F / 16, 0, 0, 1, 1, downCalled ? 0xFFFF0000 : hovered && (!up || hitY < 0.25) ? 0xFFFFAAAA : 0xFF808080);
        if (displays.isEmpty()) return;
        float width = Math.min(0.25F, 0.375F / displays.size());
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.translate(width * (0.5 - displays.size() / 2F), 0, 0);
        quad(pose, buffers, BLACK, -width / 2, -0.9375F, width * displays.size(), 0.40625F, 0, 0, 1, 1, -1);
        pose.translate(0, -0.875, -SURFACE_OFFSET);
        for (LiftCab cab : displays) {
            indicator(pose, buffers, cab, width, 0.3125F);
            pose.translate(width, 0, 0);
        }
    }

    private static void panel(LiftBlockData data, PoseStack pose, MultiBufferSource buffers, Direction facing) {
        var state = data.getBlockState();
        boolean odd = state.hasProperty(LiftControlBlocks.ODD);
        if (odd ? !state.getValue(LiftControlBlocks.ODD) : state.getValue(EscalatorBlocks.SIDE) == EscalatorBlocks.Side.RIGHT) return;
        var floor = data.tracks().stream().findFirst().orElse(null);
        if (floor == null) return;
        LiftCab cab = LiftClient.CABS.values().stream().filter(value -> value.floors().contains(floor)).findFirst().orElse(null);
        if (cab == null) return;
        boolean flat = state.getBlock() instanceof LiftControlBlocks.Panel panel && panel.flat;
        positionDeviceFace(pose, facing, flat ? 1 : 4, true);
        pose.translate(odd ? 0 : 0.5, 0, 0);
        text(pose, buffers, LiftClient.floor(floor).number(), 0, -0.47F, 0.1875F, 0.1875F, 0xFF000000);
        var current = LiftClient.floor(cab.closestFloor());
        String display = current.number() + (current.number().isEmpty() || current.description().isEmpty() ? "" : "|") + current.description();
        boolean moving = cab.motion.travel() != LiftMotion.Travel.NONE;
        boolean goingUp = cab.motion.travel() == LiftMotion.Travel.UP;
        float y = -0.3125F;
        if (moving) {
            float uv = LiftClient.ticks() * 0.04F % 1;
            quad(pose, buffers, ARROW, -0.75F, y, 0.1875F, 0.1875F, 0, (goingUp ? 0 : 1) + uv,
                    1, (goingUp ? 1 : 0) + uv, goingUp ? 0xFF00FF00 : 0xFFFF0000);
            quad(pose, buffers, ARROW, 0.5625F, y, 0.1875F, 0.1875F, 0, (goingUp ? 0 : 1) + uv,
                    1, (goingUp ? 1 : 0) + uv, goingUp ? 0xFF00FF00 : 0xFFFF0000);
        }
        if (!display.isEmpty()) {
            String[] lines = display.split("\\|", -1);
            int index = (int) (LiftClient.ticks() / 50 % lines.length);
            if (goingUp) index = Math.floorMod(-index, lines.length);
            String next = lines[Math.floorMod(index + (goingUp ? -1 : 1), lines.length)];
            float progress = lines.length == 1 ? 0 : Math.max(0, (LiftClient.ticks() % 50 - 45) / 5F);
            String pair = goingUp ? next + "|" + lines[index] : lines[index] + "|" + next;
            float v = goingUp ? (1 - progress) / 2 : progress / 2;
            quad(pose, buffers, LiftDisplayTextures.get(pair, 0xFFAA00), -0.5625F, y, 1.125F, 0.1875F, 0, v, 1, v + 0.5F, -1);
        }
    }

    static void positionDeviceFace(PoseStack pose, Direction facing, int depthPixels, boolean panel) {
        pose.mulPose(Axis.YN.rotationDegrees(facing.toYRot()));
        if (panel) pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.translate(0, 0, 0.5 - depthPixels / 16.0 - SURFACE_OFFSET * (panel ? 2 : 1));
    }

    static void indicator(PoseStack pose, MultiBufferSource buffers, LiftCab cab, float width, float height) {
        text(pose, buffers, LiftClient.floor(cab.closestFloor()).number(), 0, height - width / 4, width, width / 2, 0xFFFF0000);
        if (cab.motion.travel() != LiftMotion.Travel.NONE) quad(pose, buffers, CAB_ARROW,
                -width / 6, 0, width / 3, width / 3, 0, cab.motion.travel() == LiftMotion.Travel.UP ? 0 : 1,
                1, cab.motion.travel() == LiftMotion.Travel.UP ? 1 : 0, 0xFFFF0000);
    }

    private static void text(PoseStack pose, MultiBufferSource buffers, String value, float x, float y, float width, float height, int color) {
        drawText(Minecraft.getInstance().font, LiftClientConfig.USE_MTR_FONT.get(),
                pose, buffers, value, x, y, width, height, color);
    }

    static void drawText(Font font, boolean mtrFont, PoseStack pose, MultiBufferSource buffers,
            String value, float x, float y, float width, float height, int color) {
        List<Component> lines = Arrays.stream(value.replaceAll("\\|{2,}", "|").split("\\|")).<Component>map(line -> {
            var component = Component.literal(line);
            if (mtrFont) component.withStyle(style -> style.withFont(texture("mtr")));
            return component;
        }).toList();
        if (lines.isEmpty()) return;
        int maxWidth = lines.stream().mapToInt(font::width).max().orElseThrow();
        float scale = Math.min(width / Math.max(1, maxWidth), height / (font.lineHeight * lines.size()));
        pose.pushPose();
        pose.translate(x, y, -SURFACE_OFFSET);
        pose.scale(scale, scale, scale);
        float top = -font.lineHeight * lines.size() / 2F;
        for (int index = 0; index < lines.size(); index++) {
            Component line = lines.get(index);
            font.drawInBatch(line, -font.width(line) / 2F, top + font.lineHeight * index, color, false,
                    pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        pose.popPose();
    }

    private static void quad(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture,
            float x, float y, float w, float h, float u0, float v0, float u1, float v1, int color) {
        var vertices = buffers.getBuffer(RenderType.entityTranslucent(texture));
        var matrix = pose.last();
        vertices.vertex(matrix.pose(), x, y, 0).color(color).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(matrix.normal(), 0, 0, 1).endVertex();
        vertices.vertex(matrix.pose(), x, y + h, 0).color(color).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(matrix.normal(), 0, 0, 1).endVertex();
        vertices.vertex(matrix.pose(), x + w, y + h, 0).color(color).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(matrix.normal(), 0, 0, 1).endVertex();
        vertices.vertex(matrix.pose(), x + w, y, 0).color(color).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(matrix.normal(), 0, 0, 1).endVertex();
    }
}
