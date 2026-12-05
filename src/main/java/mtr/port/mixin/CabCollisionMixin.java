package mtr.port.mixin;

import mtr.port.LiftCabCollision;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.CommonLevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(CommonLevelAccessor.class)
public interface CabCollisionMixin {
    @Inject(method = "getEntityCollisions", at = @At("RETURN"), cancellable = true)
    private void mtr$cabinCollisions(Entity entity, AABB bounds, CallbackInfoReturnable<List<VoxelShape>> result) {
        if (this instanceof Level level) {
            result.setReturnValue(LiftCabCollision.append(level, entity, bounds, result.getReturnValue()));
        }
    }
}
