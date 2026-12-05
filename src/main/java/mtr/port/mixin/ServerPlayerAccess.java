package mtr.port.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerPlayer.class)
public interface ServerPlayerAccess {
    @Accessor("isChangingDimension")
    void mtr$changingDimension(boolean changing);
}
