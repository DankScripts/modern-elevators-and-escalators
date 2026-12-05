package mtr.port;

import net.minecraftforge.common.ForgeConfigSpec;

public final class LiftClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue RENDER_DISTANCE;
    public static final ForgeConfigSpec.IntValue TEXTURE_RESOLUTION;
    public static final ForgeConfigSpec.BooleanValue USE_MTR_FONT;
    public static final ForgeConfigSpec.IntValue RENDER_DISTANCE_RATIO;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        RENDER_DISTANCE = builder.comment("0 follows Minecraft's view distance, matching the original mod.")
                .defineInRange("renderDistanceChunks", 0, 0, 64);
        RENDER_DISTANCE_RATIO = builder.defineInRange("trainRenderDistanceRatio", 7, 0, 15);
        TEXTURE_RESOLUTION = builder.defineInRange("dynamicTextureResolution", 2, 0, 7);
        USE_MTR_FONT = builder.define("useMtrFont", false);
        SPEC = builder.build();
    }

    private LiftClientConfig() {}
}
