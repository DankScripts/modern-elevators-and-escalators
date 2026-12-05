package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class EscalatorMovement {
    private EscalatorMovement() {}

    public static Vec3 adjustCollision(Entity entity, Vec3 wanted, Vec3 actual) {
        if (wanted.horizontalDistanceSqr() < 1E-12 || !(entity instanceof LivingEntity) || !entity.onGround() || wanted.y > 0
                || entity.isPassenger() || entity.isSpectator() || entity.isNoGravity()
                || entity instanceof Player player && player.getAbilities().flying) return actual;

        AABB box = entity.getBoundingBox();
        AABB path = box.expandTowards(wanted.x, 0, wanted.z);
        for (BlockPos pos : BlockPos.betweenClosed(
                Mth.floor(path.minX + 1E-5), Mth.floor(box.minY - 0.125), Mth.floor(path.minZ + 1E-5),
                Mth.floor(path.maxX - 1E-5), Mth.floor(box.minY + 0.125), Mth.floor(path.maxZ - 1E-5))) {
            BlockState state = entity.level().getBlockState(pos);
            if (!(state.getBlock() instanceof EscalatorBlocks.Step)) continue;
            var orientation = state.getValue(EscalatorBlocks.ORIENTATION);
            if (orientation != EscalatorBlocks.Orientation.SLOPE
                    && orientation != EscalatorBlocks.Orientation.TRANSITION_TOP) continue;
            Direction facing = state.getValue(EscalatorBlocks.FACING);
            double along = wanted.x * facing.getStepX() + wanted.z * facing.getStepZ();
            if (along > 0) {
                return stepUp(entity, wanted, actual, box, facing);
            }
            if (along < 0) {
                return followDown(entity, stepUp(entity, wanted, actual, box, facing), box, facing, -along);
            }
        }
        return actual;
    }

    private static Vec3 stepUp(Entity entity, Vec3 wanted, Vec3 actual, AABB box, Direction facing) {
        if (actual.horizontalDistanceSqr() + 1E-8 >= wanted.horizontalDistanceSqr()) return actual;
        double height = entity.maxUpStep();
        if (height <= 0) return actual;
        Vec3 lifted = collide(entity, new Vec3(wanted.x, height, wanted.z), box);
        if (lifted.horizontalDistanceSqr() <= actual.horizontalDistanceSqr() + 1E-8) return actual;
        AABB raised = box.move(lifted);
        Vec3 down = collide(entity, new Vec3(0, -lifted.y + wanted.y, 0), raised);
        Vec3 result = lifted.add(down);
        return supportedByEscalator(entity, box.move(result), facing) ? result : actual;
    }

    private static Vec3 followDown(Entity entity, Vec3 actual, AABB box, Direction facing, double along) {
        double distance = Math.min(0.5, along + 0.125);
        AABB moved = box.move(actual);
        Vec3 down = collide(entity, new Vec3(0, -distance, 0), moved);
        if (down.y <= -distance + 1E-6) return actual;
        Vec3 result = actual.add(down);
        return supportedByEscalator(entity, box.move(result), facing) ? result : actual;
    }

    private static Vec3 collide(Entity entity, Vec3 movement, AABB box) {
        return Entity.collideBoundingBox(entity, movement, box, entity.level(),
                entity.level().getEntityCollisions(entity, box.expandTowards(movement)));
    }

    private static boolean supportedByEscalator(Entity entity, AABB box, Direction facing) {
        int y = Mth.floor(box.minY - 1E-5);
        for (BlockPos pos : BlockPos.betweenClosed(
                Mth.floor(box.minX + 1E-5), y, Mth.floor(box.minZ + 1E-5),
                Mth.floor(box.maxX - 1E-5), y, Mth.floor(box.maxZ - 1E-5))) {
            BlockState state = entity.level().getBlockState(pos);
            if (!(state.getBlock() instanceof EscalatorBlocks.Step)
                    || state.getValue(EscalatorBlocks.FACING) != facing) continue;
            for (AABB shape : state.getCollisionShape(entity.level(), pos, CollisionContext.of(entity)).toAabbs()) {
                AABB support = shape.move(pos);
                if (Math.abs(support.maxY - box.minY) < 1E-5 && support.maxX > box.minX + 1E-7
                        && support.minX < box.maxX - 1E-7 && support.maxZ > box.minZ + 1E-7
                        && support.minZ < box.maxZ - 1E-7) return true;
            }
        }
        return false;
    }
}
