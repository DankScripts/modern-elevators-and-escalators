package mtr.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

abstract class LiftModelBase {
    static final ResourceLocation ENCLOSED_TEXTURE = new ResourceLocation("mtr", "textures/entity/lift_1_enclosed.png");
    enum RenderStage { LIGHTS, ALWAYS_ON_LIGHTS, INTERIOR, INTERIOR_TRANSLUCENT, EXTERIOR, INTERIOR_DOORS, EXTERIOR_DOORS }

    public final void renderCab(PoseStack matrices, MultiBufferSource buffers, ResourceLocation texture,
                                int light, float frontDoor, float backDoor) {
        renderCab(matrices, buffers, texture, light, frontDoor, backDoor, -1, false);
    }

    public final void renderCab(PoseStack matrices, MultiBufferSource buffers, ResourceLocation texture,
                                int light, float frontDoor, float backDoor, int color, boolean opaque) {
        renderCab(matrices, buffers, texture, light, frontDoor, backDoor, color, opaque, false);
    }

    public final void renderCab(PoseStack matrices, MultiBufferSource buffers, ResourceLocation texture,
                                int light, float frontDoor, float backDoor, int color, boolean opaque, boolean emergency) {
        renderCab(matrices, buffers, texture, light, frontDoor, backDoor, color, opaque, opaque, emergency);
    }

    public final void renderCab(PoseStack matrices, MultiBufferSource buffers, ResourceLocation texture,
                                int light, float frontDoor, float backDoor, int color,
                                boolean opaque, boolean opaqueDoors, boolean emergency) {
        float front = getDoorAnimationZ(frontDoor, false);
        float back = getDoorAnimationZ(backDoor, false);
        int emergencyLight = LightTexture.pack(4, 0);
        int emergencyColor = 0xFFB02020;
        ResourceLocation surfaceTexture = opaque ? ENCLOSED_TEXTURE : texture;
        render(matrices, new TintedVertices(buffers.getBuffer(RenderType.entityCutout(texture)), emergency ? emergencyColor : -1),
                RenderStage.LIGHTS, emergency ? emergencyLight : LightTexture.FULL_BRIGHT, 0, 0, front, back, 0, 1, false, false);
        render(matrices, new TintedVertices(buffers.getBuffer(RenderType.entityCutout(surfaceTexture)), emergency ? emergencyColor : color),
                RenderStage.INTERIOR, emergency ? emergencyLight : LightTexture.pack(12, 15),
                0, 0, front, back, 0, 1, false, false);
        render(matrices, new TintedVertices(buffers.getBuffer(opaque ? RenderType.entitySolid(surfaceTexture) : RenderType.entityTranslucentCull(surfaceTexture)), color), RenderStage.EXTERIOR,
                light, 0, 0, front, back, 0, 1, false, false);
        ResourceLocation doorTexture = opaqueDoors ? ENCLOSED_TEXTURE : texture;
        render(matrices, new TintedVertices(buffers.getBuffer(RenderType.entityCutout(doorTexture)), emergency ? emergencyColor : color),
                RenderStage.INTERIOR_DOORS, emergency ? emergencyLight : LightTexture.pack(12, 15),
                0, 0, front, back, 0, 1, false, false);
        render(matrices, new TintedVertices(buffers.getBuffer(opaqueDoors ? RenderType.entitySolid(doorTexture) : RenderType.entityTranslucentCull(doorTexture)), color),
                RenderStage.EXTERIOR_DOORS, light, 0, 0, front, back, 0, 1, false, false);
    }

    private static final class TintedVertices implements VertexConsumer {
        private final VertexConsumer target;
        private final int color;
        private TintedVertices(VertexConsumer target, int color) { this.target = target; this.color = color; }
        @Override public VertexConsumer vertex(double x, double y, double z) { target.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) {
            target.color(r * (color >> 16 & 255) / 255, g * (color >> 8 & 255) / 255,
                    b * (color & 255) / 255, a);
            return this;
        }
        @Override public VertexConsumer uv(float u, float v) { target.uv(u, v); return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { target.overlayCoords(u, v); return this; }
        @Override public VertexConsumer uv2(int u, int v) { target.uv2(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { target.normal(x, y, z); return this; }
        @Override public void endVertex() { target.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) {
            target.defaultColor(r * (color >> 16 & 255) / 255, g * (color >> 8 & 255) / 255,
                    b * (color & 255) / 255, a);
        }
        @Override public void unsetDefaultColor() { target.unsetDefaultColor(); }
    }

    protected abstract void render(PoseStack matrices, VertexConsumer vertices, RenderStage stage, int light,
                                   float leftX, float rightX, float leftZ, float rightZ, int car, int cars,
                                   boolean front, boolean details);
    protected abstract float getDoorAnimationX(float value, boolean opening);
    protected abstract float getDoorAnimationZ(float value, boolean opening);

    protected static void setRotationAngle(ModelMapper part, float x, float y, float z) {
        part.setRotationAngle(x, y, z);
    }

    protected static void renderOnce(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light, float z) {
        renderOnce(part, matrices, vertices, light, 0, 0, z);
    }

    protected static void renderOnce(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light, float x, float z) {
        renderOnce(part, matrices, vertices, light, x, 0, z);
    }

    protected static void renderOnce(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light,
                                      float x, float y, float z) {
        part.render(matrices, vertices, x, y, z, 0, light, OverlayTexture.NO_OVERLAY);
    }

    protected static void renderOnceFlipped(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light, float z) {
        renderOnceFlipped(part, matrices, vertices, light, 0, 0, z);
    }

    protected static void renderOnceFlipped(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light, float x, float z) {
        renderOnceFlipped(part, matrices, vertices, light, x, 0, z);
    }

    protected static void renderOnceFlipped(ModelMapper part, PoseStack matrices, VertexConsumer vertices, int light,
                                             float x, float y, float z) {
        part.render(matrices, vertices, -x, y, z, (float) Math.PI, light, OverlayTexture.NO_OVERLAY);
    }
}
