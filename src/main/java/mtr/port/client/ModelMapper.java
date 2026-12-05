package mtr.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.core.Direction;

import java.util.EnumSet;

final class ModelMapper {
    final String name;
    final CubeListBuilder cubes = CubeListBuilder.create();
    ModelMapper parent;
    ModelPart baked;
    float x, y, z, xRot, yRot, zRot;

    ModelMapper(ModelDataWrapper wrapper) {
        name = wrapper.register(this);
    }

    void setPos(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    ModelMapper texOffs(int u, int v) {
        cubes.texOffs(u, v);
        return this;
    }

    void addBox(float x, float y, float z, int width, int height, int depth, float dilation, boolean mirror) {
        cubes.mirror(mirror).addBox(x, y, z, width, height, depth, new CubeDeformation(dilation));
    }

    void addBoxFaces(float x, float y, float z, int width, int height, int depth, Direction first, Direction... rest) {
        cubes.mirror(false).addBox(x, y, z, width, height, depth, EnumSet.of(first, rest));
    }

    void setRotationAngle(float x, float y, float z) {
        xRot = x;
        yRot = y;
        zRot = z;
    }

    void addChild(ModelMapper child) {
        child.parent = this;
    }

    void setOffset(float x, int y, float z) {
        baked.setPos(x, y, z);
    }

    void render(PoseStack matrices, VertexConsumer vertices, float x, float z, float rotateY, int light, int overlay) {
        render(matrices, vertices, x, 0, z, rotateY, light, overlay);
    }

    void render(PoseStack matrices, VertexConsumer vertices, float x, float y, float z, float rotateY,
                int light, int overlay) {
        baked.setPos(x, y, z);
        baked.yRot = rotateY;
        baked.render(matrices, vertices, light, overlay, 0xFFFFFFFF);
    }
}
