package mtr.port.client;

import com.mojang.blaze3d.platform.NativeImage;
import mtr.port.LiftClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.text.AttributedString;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class LiftDisplayTextures {
    private record Key(String text, int color, int resolution, boolean mtrFont) {}
    private static final class Entry {
        final ResourceLocation location;
        long used;
        Entry(ResourceLocation location) { this.location = location; used = LiftClient.ticks(); }
    }
    private static final Map<Key, Entry> CACHE = new LinkedHashMap<>(16, 0.75F, true);
    private static Font latin;
    private static Font cjk;

    private LiftDisplayTextures() {}

    static ResourceLocation get(String text, int color) {
        Key key = new Key(text, color, LiftClientConfig.TEXTURE_RESOLUTION.get(), LiftClientConfig.USE_MTR_FONT.get());
        Entry entry = CACHE.get(key);
        if (entry != null) { entry.used = LiftClient.ticks(); return entry.location; }
        if (CACHE.size() >= 256) {
            var iterator = CACHE.entrySet().iterator();
            var oldest = iterator.next();
            Minecraft.getInstance().getTextureManager().release(oldest.getValue().location);
            iterator.remove();
        }
        int scale = 1 << (key.resolution + 5);
        int width = scale * 3 / 2;
        int rowHeight = scale / 4;
        String[] lines = text.toUpperCase(Locale.ROOT).split("\\|", -1);
        if (lines.length > 2) throw new IllegalArgumentException("Lift display texture must contain at most two scrolling rows");
        BufferedImage image = new BufferedImage(width, rowHeight * lines.length, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(new java.awt.Color(color | 0xFF000000, true));
            if (key.mtrFont) loadFonts();
            for (int row = 0; row < lines.length; row++) {
                String line = lines[row];
                if (line.isEmpty()) continue;
                AttributedString attributed = new AttributedString(line);
                Font defaultFont = key.mtrFont ? latin : new Font(Font.SANS_SERIF, Font.PLAIN, rowHeight);
                attributed.addAttribute(TextAttribute.FONT, defaultFont.deriveFont((float) rowHeight));
                if (key.mtrFont) {
                    for (int index = 0; index < line.length();) {
                        int character = line.codePointAt(index);
                        int next = index + Character.charCount(character);
                        if (!latin.canDisplay(character)) attributed.addAttribute(TextAttribute.FONT,
                                cjk.deriveFont((float) rowHeight), index, next);
                        index = next;
                    }
                }
                TextLayout layout = new TextLayout(attributed.getIterator(), graphics.getFontRenderContext());
                double factor = Math.min(1, width / Math.max(1.0, layout.getAdvance()));
                graphics.scale(factor, 1);
                layout.draw(graphics, (float) (width / factor - layout.getAdvance()) / 2,
                        row * rowHeight + (rowHeight - layout.getAscent() - layout.getDescent()) / 2 + layout.getAscent());
                graphics.scale(1 / factor, 1);
            }
        } finally {
            graphics.dispose();
        }
        NativeImage nativeImage = new NativeImage(width, image.getHeight(), false);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < width; x++) {
                int argb = image.getRGB(x, y);
                nativeImage.setPixelRGBA(x, y, argb & 0xFF00FF00 | (argb & 0xFF) << 16 | (argb >> 16 & 0xFF));
            }
        }
        ResourceLocation location = Minecraft.getInstance().getTextureManager().register("mtr_lift_display", new DynamicTexture(nativeImage));
        CACHE.put(key, new Entry(location));
        return location;
    }

    private static void loadFonts() {
        if (latin != null && cjk != null) return;
        var resources = Minecraft.getInstance().getResourceManager();
        try (var first = resources.open(ResourceLocation.fromNamespaceAndPath("mtr", "font/noto-sans-semibold.ttf"));
             var second = resources.open(ResourceLocation.fromNamespaceAndPath("mtr", "font/noto-serif-cjk-tc-semibold.ttf"))) {
            latin = Font.createFont(Font.TRUETYPE_FONT, first);
            cjk = Font.createFont(Font.TRUETYPE_FONT, second);
        } catch (IOException | FontFormatException exception) {
            throw new IllegalStateException("Could not load the original lift display fonts", exception);
        }
    }

    static void expire(long ticks) {
        var iterator = CACHE.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (ticks - entry.getValue().used > 240) {
                Minecraft.getInstance().getTextureManager().release(entry.getValue().location);
                iterator.remove();
            }
        }
    }

    static void clear() {
        CACHE.values().forEach(entry -> Minecraft.getInstance().getTextureManager().release(entry.location));
        CACHE.clear();
        latin = null;
        cjk = null;
    }
}
