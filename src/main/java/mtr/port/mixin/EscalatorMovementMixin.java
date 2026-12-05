package mtr.port.mixin;

import mtr.port.EscalatorMovement;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EscalatorMovementMixin {
    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void mtr$escalatorCollision(Vec3 wanted, CallbackInfoReturnable<Vec3> result) {
        result.setReturnValue(EscalatorMovement.adjustCollision((Entity) (Object) this, wanted, result.getReturnValue()));
    }
}
