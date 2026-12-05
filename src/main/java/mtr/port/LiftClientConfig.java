package mtr.port;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

public final class LiftClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Settings settings;
    public static final Supplier<Integer> RENDER_DISTANCE = () -> settings.renderDistanceChunks;
    public static final Supplier<Integer> RENDER_DISTANCE_RATIO = () -> settings.trainRenderDistanceRatio;
    public static final Supplier<Integer> TEXTURE_RESOLUTION = () -> settings.dynamicTextureResolution;
    public static final Supplier<Boolean> USE_MTR_FONT = () -> settings.useMtrFont;

    private static final class Settings {
        int renderDistanceChunks = 0;
        int trainRenderDistanceRatio = 7;
        int dynamicTextureResolution = 2;
        boolean useMtrFont = false;
    }

    private LiftClientConfig() {}

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("mtr-client.json");
        try {
            if (Files.exists(path)) {
                try (var reader = Files.newBufferedReader(path)) {
                    settings = GSON.fromJson(reader, Settings.class);
                }
                if (settings == null || settings.renderDistanceChunks < 0 || settings.renderDistanceChunks > 64
                        || settings.trainRenderDistanceRatio < 0 || settings.trainRenderDistanceRatio > 15
                        || settings.dynamicTextureResolution < 0 || settings.dynamicTextureResolution > 7) {
                    throw new IllegalArgumentException("Invalid lift client configuration in " + path);
                }
            } else {
                settings = new Settings();
                Files.createDirectories(path.getParent());
                try (var writer = Files.newBufferedWriter(path)) {
                    GSON.toJson(settings, writer);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot load lift client configuration from " + path, exception);
        }
    }
}
