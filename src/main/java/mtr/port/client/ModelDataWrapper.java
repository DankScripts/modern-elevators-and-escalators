package mtr.port.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

import java.util.ArrayList;
import java.util.List;

final class ModelDataWrapper {
    private final int textureWidth;
    private final int textureHeight;
    private final List<ModelMapper> parts = new ArrayList<>();

    ModelDataWrapper(int textureWidth, int textureHeight) {
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    String register(ModelMapper part) {
        String name = "part_" + parts.size();
        parts.add(part);
        return name;
    }

    void bake() {
        MeshDefinition mesh = new MeshDefinition();
        for (ModelMapper part : parts) {
            if (part.parent == null) add(mesh.getRoot(), part);
        }
        var root = LayerDefinition.create(mesh, textureWidth, textureHeight).bakeRoot();
        for (ModelMapper part : parts) {
            if (part.parent == null) bind(root.getChild(part.name), part);
        }
    }

    private void add(PartDefinition parent, ModelMapper part) {
        PartDefinition definition = parent.addOrReplaceChild(part.name, part.cubes,
                PartPose.offsetAndRotation(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot));
        for (ModelMapper child : parts) {
            if (child.parent == part) add(definition, child);
        }
    }

    private void bind(net.minecraft.client.model.geom.ModelPart baked, ModelMapper part) {
        part.baked = baked;
        for (ModelMapper child : parts) {
            if (child.parent == part) bind(baked.getChild(child.name), child);
        }
    }
}
