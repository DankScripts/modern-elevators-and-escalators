package mtr.port;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

public final class LegacyLiftEntity extends Entity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final int width;
    private final int depth;
    private final boolean doubleSided;
    private int conversionTicks;
    private String conversionError = "No nearby lift track";

    public LegacyLiftEntity(EntityType<?> type, Level level, int width, int depth, boolean doubleSided) {
        super(type, level);
        this.width = width;
        this.depth = depth;
        this.doubleSided = doubleSided;
        blocksBuilding = true;
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                var track = blockPosition().offset(x, 0, z);
                if (!(level.getBlockState(track).getBlock() instanceof LiftTrackBlock)) continue;
                try {
                    var data = LiftWorldData.get(level);
                    var cab = data.refresh(track);
                    var old = cab.configuration;
                    cab.configuration = new LiftConfiguration(old.height(), width, depth,
                            (int) Math.round(getX() * 2) - track.getX() * 2, old.offsetY(),
                            (int) Math.round(getZ() * 2) - track.getZ() * 2, doubleSided, old.style(), old.doorStyle(),
                            Direction.fromYRot(-getYRot()));
                    data.setDirty();
                    LOGGER.info("Converted legacy lift {} at {} to lift {}", getType(), blockPosition(), cab.id);
                    discard();
                    return;
                } catch (IllegalArgumentException exception) {
                    conversionError = exception.getMessage();
                }
            }
        }
        if (conversionTicks++ > 200) {
            LOGGER.warn("Legacy lift {} at {} could not be converted: {}", getType(), blockPosition(), conversionError);
            discard();
        }
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected boolean canAddPassenger(Entity entity) { return !hasPassenger(entity); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
