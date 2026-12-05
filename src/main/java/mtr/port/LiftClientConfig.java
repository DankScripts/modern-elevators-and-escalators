package mtr.port;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class LiftClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue RENDER_DISTANCE;
    public static final ModConfigSpec.IntValue TEXTURE_RESOLUTION;
    public static final ModConfigSpec.BooleanValue USE_MTR_FONT;
    public static final ModConfigSpec.IntValue RENDER_DISTANCE_RATIO;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        RENDER_DISTANCE = builder.comment("0 follows Minecraft's view distance, matching the original mod.")
                .defineInRange("renderDistanceChunks", 0, 0, 64);
        RENDER_DISTANCE_RATIO = builder.defineInRange("trainRenderDistanceRatio", 7, 0, 15);
        TEXTURE_RESOLUTION = builder.defineInRange("dynamicTextureResolution", 2, 0, 7);
        USE_MTR_FONT = builder.define("useMtrFont", false);
        SPEC = builder.build();
    }

    private LiftClientConfig() {}
}
