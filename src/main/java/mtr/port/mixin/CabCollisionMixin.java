package mtr.port.mixin;

import mtr.port.LiftCabCollision;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

@Mixin(Level.class)
public abstract class CabCollisionMixin implements LevelAccessor {
    @Override
    public List<VoxelShape> getEntityCollisions(Entity entity, AABB bounds) {
        return LiftCabCollision.entityCollisions((Level) (Object) this, entity, bounds);
    }
}
