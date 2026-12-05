package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

public final class LiftCabCollision {
    private static Function<Level, Collection<LiftCab>> clientCabs = level -> List.of();

    private LiftCabCollision() {}

    public static void clientCabs(Function<Level, Collection<LiftCab>> provider) {
        clientCabs = provider;
    }

    public static List<VoxelShape> entityCollisions(Level level, Entity entity, AABB bounds) {
        return append(level, entity, bounds, new WorldEntities(level).getEntityCollisions(entity, bounds));
    }

    // Keep the native interface-default call outside Mixin's superclass rebinding.
    private record WorldEntities(Level level) implements EntityGetter {
        @Override public List<Entity> getEntities(Entity entity, AABB bounds, Predicate<? super Entity> predicate) {
            return level.getEntities(entity, bounds, predicate);
        }

        @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB bounds,
                                                               Predicate<? super T> predicate) {
            return level.getEntities(type, bounds, predicate);
        }

        @Override public List<? extends Player> players() { return level.players(); }
    }

    public static List<VoxelShape> append(Level level, Entity entity, AABB bounds, List<VoxelShape> original) {
        if (!(entity instanceof Player player) || player.isSpectator()) return original;
        var cabs = level instanceof ServerLevel server ? LiftWorldData.get(server).lifts() : clientCabs.apply(level);
        List<VoxelShape> result = new ArrayList<>(original);
        for (var cab : cabs) {
            if (cab.motion.isMoving()) continue;
            append(cab, bounds, result);
        }
        return result;
    }

    public static AABB bounds(LiftCab cab) {
        double depth = cab.configuration.depth() / 2.0 - 0.125;
        double width = cab.configuration.width() / 2.0 - 0.125;
        double x = cab.configuration.facing().getAxis() == Direction.Axis.X ? depth : width;
        double z = cab.configuration.facing().getAxis() == Direction.Axis.Z ? depth : width;
        Vec3 center = cab.center();
        return new AABB(center.x - x, center.y, center.z - z,
                center.x + x, center.y + cab.configuration.height() / 2.0, center.z + z);
    }

    public static boolean occludes(LiftCab cab, Vec3 from, Vec3 to) {
        var shapes = new ArrayList<VoxelShape>();
        append(cab, new AABB(from, to).inflate(1E-7), shapes);
        return shapes.stream().anyMatch(shape -> shape.clip(from, to, BlockPos.ZERO) != null);
    }

    private static void append(LiftCab cab, AABB bounds, List<VoxelShape> result) {
        double x = cab.configuration.depth() / 2.0 - 0.125;
        double z = cab.configuration.width() / 2.0 - 0.125;
        double height = cab.configuration.height() / 2.0;
        Vec3 center = cab.center();
        if (!bounds.intersects(new AABB(center.x - x - z, center.y - 0.0625, center.z - x - z,
                center.x + x + z, center.y + height + 0.0625, center.z + x + z))) return;
        add(result, bounds, cab, -x, -0.0625, -z, x, 0, z);
        add(result, bounds, cab, -x, height, -z, x, height + 0.0625, z);
        add(result, bounds, cab, -x, 0, -z, x, height, -z + 0.0625);
        add(result, bounds, cab, -x, 0, z - 0.0625, x, height, z);
        end(result, bounds, cab, -x, -x + 0.0625, z, height,
                cab.frontCanOpen && cab.motion.doorValue() > 0);
        end(result, bounds, cab, x - 0.0625, x, z, height,
                cab.configuration.doubleSided() && cab.backCanOpen && cab.motion.doorValue() > 0);
    }

    private static void end(List<VoxelShape> result, AABB bounds, LiftCab cab,
                             double minX, double maxX, double z, double height, boolean open) {
        if (!open) {
            add(result, bounds, cab, minX, 0, -z, maxX, height, z);
        } else {
            add(result, bounds, cab, minX, 0, -z, maxX, height, -0.75);
            add(result, bounds, cab, minX, 0, 0.75, maxX, height, z);
            if (height > 2) add(result, bounds, cab, minX, 2, -0.75, maxX, height, 0.75);
        }
    }

    private static void add(List<VoxelShape> result, AABB bounds, LiftCab cab,
                            double x1, double y1, double z1, double x2, double y2, double z2) {
        var direction = cab.configuration.facing().getClockWise();
        int cos = direction.getStepZ();
        int sin = direction.getStepX();
        Vec3 first = new Vec3(x1 * cos + z1 * sin, 0, z1 * cos - x1 * sin).add(cab.center());
        Vec3 second = new Vec3(x2 * cos + z2 * sin, 0, z2 * cos - x2 * sin).add(cab.center());
        var box = new AABB(Math.min(first.x, second.x), cab.center().y + y1, Math.min(first.z, second.z),
                Math.max(first.x, second.x), cab.center().y + y2, Math.max(first.z, second.z));
        if (box.intersects(bounds)) result.add(Shapes.create(box));
    }
}
