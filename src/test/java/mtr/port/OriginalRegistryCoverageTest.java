package mtr.port;

import com.google.gson.JsonParser;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class OriginalRegistryCoverageTest {
    @Test
    public void blocksMatchOriginalIds() {
        assertRegistryMatches("block", BuiltInRegistries.BLOCK);
    }

    @Test
    public void itemsMatchOriginalIds() {
        assertRegistryMatches("item", BuiltInRegistries.ITEM);
    }

    @Test
    public void blockEntityTypesMatchOriginalIds() {
        assertRegistryMatches("block_entity_type", BuiltInRegistries.BLOCK_ENTITY_TYPE);
    }

    @Test
    public void entityTypesMatchOriginalIds() {
        assertRegistryMatches("entity_type", BuiltInRegistries.ENTITY_TYPE);
    }

    private static void assertRegistryMatches(String name, Registry<?> registry) {
        var stream = OriginalRegistryCoverageTest.class.getResourceAsStream("/mtr-test/features.json");
        assertNotNull(stream, "Original registry inventory is missing from test resources");
        var expected = new TreeSet<String>();
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var entries = JsonParser.parseReader(reader).getAsJsonObject()
                    .getAsJsonObject("registries").getAsJsonArray(name);
            entries.forEach(entry -> assertTrue(expected.add(entry.getAsString()),
                    "Duplicate original " + name + " ID: " + entry));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read original registry inventory", exception);
        }
        Set<String> actual = registry.keySet().stream()
                .filter(id -> id.getNamespace().equals("mtr"))
                .map(ResourceLocation::toString)
                .collect(Collectors.toCollection(TreeSet::new));
        assertEquals(expected, actual, "Original and active mtr " + name + " IDs differ");
    }
}
