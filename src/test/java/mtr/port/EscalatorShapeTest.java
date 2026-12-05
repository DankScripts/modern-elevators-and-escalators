package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

public final class EscalatorShapeTest {
    @Test
    public void preservesOriginalOrientationsAndCollision() {
        var step = PortTestBootstrap.STEP.get();
        var side = PortTestBootstrap.SIDE.get();
        BlockPos origin = BlockPos.ZERO;
        int cases = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (EscalatorBlocks.Orientation expected : EscalatorBlocks.Orientation.values()) {
                var world = new TestBlocks();
                BlockState state = step.defaultBlockState().setValue(EscalatorBlocks.FACING, facing)
                        .setValue(EscalatorBlocks.ORIENTATION, expected);
                world.blocks.put(origin, state);
                BlockPos ahead = origin.relative(facing);
                BlockPos behind = origin.relative(facing.getOpposite());
                switch (expected) {
                    case FLAT -> {
                        world.blocks.put(ahead, state);
                        world.blocks.put(behind, state);
                    }
                    case SLOPE -> {
                        world.blocks.put(ahead.above(), state);
                        world.blocks.put(behind.below(), state);
                    }
                    case TRANSITION_BOTTOM -> {
                        world.blocks.put(ahead.above(), state);
                        world.blocks.put(behind, state);
                    }
                    case TRANSITION_TOP -> {
                        world.blocks.put(ahead, state);
                        world.blocks.put(behind.below(), state);
                    }
                    case LANDING_TOP -> world.blocks.put(behind, state);
                    case LANDING_BOTTOM -> {}
                }
                check(step.orientation(world, origin, state) == expected, "Incorrect escalator transition");
                var collision = step.getCollisionShape(state, world, origin, CollisionContext.empty());
                check(!collision.isEmpty(), "Escalator lost its supporting collision");
                check(collision.bounds().minY == 0, "Escalator collision does not reach its base");
                if (expected == EscalatorBlocks.Orientation.FLAT
                        || expected == EscalatorBlocks.Orientation.TRANSITION_BOTTOM) {
                    check(collision.bounds().maxY == 15 / 16.0, "Flat step height changed from the original");
                }
                cases++;
            }
            BlockState left = side.defaultBlockState().setValue(EscalatorBlocks.FACING, facing)
                    .setValue(EscalatorBlocks.SIDE, EscalatorBlocks.Side.LEFT);
            BlockState right = left.setValue(EscalatorBlocks.SIDE, EscalatorBlocks.Side.RIGHT);
            check(EscalatorBlocks.sideDirection(left) == facing.getClockWise(), "Left assembly partner is wrong");
            check(EscalatorBlocks.sideDirection(right) == facing.getCounterClockWise(), "Right assembly partner is wrong");
            var world = new TestBlocks();
            var leftShape = side.getShape(left, world, origin, CollisionContext.empty());
            var rightShape = side.getShape(right, world, origin, CollisionContext.empty());
            check(!leftShape.bounds().equals(rightShape.bounds()), "Left and right handrails overlap");
        }
        System.out.println("PASS: " + cases + " escalator orientation/collision cases and four paired handrail directions");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class TestBlocks implements BlockGetter {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        @Override public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override public int getHeight() {
            return 384;
        }

        @Override public int getMinBuildHeight() {
            return -64;
        }
    }
}
