package mtr.port;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

public final class LiftSeatEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> PLAYER =
            SynchedEntityData.defineId(LiftSeatEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private int refreshTicks;

    public LiftSeatEntity(EntityType<?> type, Level level) {
        super(type, level);
        noCulling = true;
        setNoGravity(true);
    }

    public void refresh(Player player) {
        entityData.set(PLAYER, Optional.of(player.getUUID()));
        refreshTicks = 10;
    }

    @Override public void tick() {
        super.tick();
        Player player = entityData.get(PLAYER).map(level()::getPlayerByUUID).orElse(null);
        if (level() instanceof ServerLevel) {
            if (player == null || --refreshTicks < 0) {
                discard();
                return;
            }
        }
        if (player != null && !hasPassenger(player)) setPos(player.position());
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PLAYER, Optional.empty());
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (hasPassenger(passenger)) move.accept(passenger, getX(), getY(), getZ());
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
