package mtr.port.mixin;

import mtr.port.LiftCabCollision;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CabSupportMixin {
    @Inject(method = "noBlocksAround", at = @At("RETURN"), cancellable = true)
    private void mtr$cabinSupport(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValue() && !LiftCabCollision.append(entity.level(), entity,
                entity.getBoundingBox().inflate(0.0625).expandTowards(0, -0.55, 0), List.of()).isEmpty()) {
            result.setReturnValue(false);
        }
    }
}
