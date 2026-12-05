package mtr.port;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.util.Objects;

public record LiftConfiguration(int height, int width, int depth, int offsetX, int offsetY, int offsetZ,
                                boolean doubleSided, Style style, Style doorStyle, Direction facing) {
    public enum Style { TRANSPARENT, OPAQUE }

    public LiftConfiguration {
        requireRange("height", height, 4, 32);
        requireRange("width", width, 2, 16);
        requireRange("depth", depth, 2, 16);
        requireRange("offsetX", offsetX, -32, 32);
        requireRange("offsetY", offsetY, -16, 16);
        requireRange("offsetZ", offsetZ, -32, 32);
        Objects.requireNonNull(style, "style");
        Objects.requireNonNull(doorStyle, "doorStyle");
        Objects.requireNonNull(facing, "facing");
        if (facing.getAxis() == Direction.Axis.Y) {
            throw new IllegalArgumentException("Lift facing must be horizontal");
        }
    }

    public LiftConfiguration(int height, int width, int depth, int offsetX, int offsetY, int offsetZ,
                             boolean doubleSided, Style style, Direction facing) {
        this(height, width, depth, offsetX, offsetY, offsetZ, doubleSided, style, style, facing);
    }

    public static LiftConfiguration defaults(Direction facing) {
        return new LiftConfiguration(4, 2, 2, 0, 0, 0, false, Style.TRANSPARENT, facing);
    }

    public void write(CompoundTag tag) {
        tag.putInt("lift_height", height);
        tag.putInt("lift_width", width);
        tag.putInt("lift_depth", depth);
        tag.putInt("lift_offset_x", offsetX);
        tag.putInt("lift_offset_y", offsetY);
        tag.putInt("lift_offset_z", offsetZ);
        tag.putBoolean("is_double_sided", doubleSided);
        tag.putString("lift_style", style.name());
        tag.putString("lift_door_style", doorStyle.name());
        tag.putInt("facing", Math.round(facing.toYRot()));
    }

    public static LiftConfiguration read(CompoundTag tag) {
        Style style = Style.valueOf(tag.getString("lift_style"));
        return new LiftConfiguration(tag.getInt("lift_height"), tag.getInt("lift_width"),
                tag.getInt("lift_depth"), tag.getInt("lift_offset_x"), tag.getInt("lift_offset_y"),
                tag.getInt("lift_offset_z"), tag.getBoolean("is_double_sided"),
                style, tag.contains("lift_door_style") ? Style.valueOf(tag.getString("lift_door_style")) : style,
                Direction.fromYRot(tag.getInt("facing")));
    }

    private static void requireRange(String name, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("Lift " + name + " must be between " + min + " and " + max);
        }
    }
}
