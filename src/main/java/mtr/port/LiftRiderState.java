package mtr.port;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public record LiftRiderState(long cabId, boolean noGravity, boolean noPhysics, boolean transporting) {
    public static LiftRiderState capture(long cabId, Player player, boolean transporting) {
        return new LiftRiderState(cabId, player.isNoGravity(), player.noPhysics, transporting);
    }

    public void restore(Player player) {
        apply(player, noGravity, noPhysics);
    }

    public static void reset(Player player) {
        apply(player, false, false);
    }

    private static void apply(Player player, boolean noGravity, boolean noPhysics) {
        player.setNoGravity(noGravity);
        player.noPhysics = player.isSpectator() || noPhysics;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    public CompoundTag write() {
        var tag = new CompoundTag();
        tag.putLong("cab_id", cabId);
        tag.putBoolean("no_gravity", noGravity);
        tag.putBoolean("no_physics", noPhysics);
        tag.putBoolean("transporting", transporting);
        return tag;
    }

    public static LiftRiderState read(CompoundTag tag) {
        if (!tag.contains("cab_id", Tag.TAG_LONG) || !tag.contains("no_gravity", Tag.TAG_BYTE)
                || !tag.contains("no_physics", Tag.TAG_BYTE) || !tag.contains("transporting", Tag.TAG_BYTE)) {
            throw new IllegalArgumentException("Invalid lift rider restoration state");
        }
        return new LiftRiderState(tag.getLong("cab_id"), tag.getBoolean("no_gravity"),
                tag.getBoolean("no_physics"), tag.getBoolean("transporting"));
    }
}
