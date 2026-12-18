package com.tofemusic.messages;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Bukkit's YAML loader expands a dotted key into a path, so a file that has
 * both {@code back} and {@code back.lore} loses the scalar {@code back}. This
 * test compares the raw YAML keys with what Bukkit actually keeps, forbidding
 * that collision in the shipped messages file.
 */
class MessagesYamlIntegrityTest {

    @Test
    @SuppressWarnings("unchecked")
    void everyShippedKeySurvivesBukkitsYamlLoader() throws IOException {
        Map<Object, Object> raw;
        try (InputStream in = Messages.class.getResourceAsStream("/messages.yml")) {
            raw = (Map<Object, Object>) new Yaml().load(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        Set<String> rawKeys = new TreeSet<>();
        flattenRaw("", raw, rawKeys);
        Set<String> bukkitKeys = new TreeSet<>();
        try (InputStream in = Messages.class.getResourceAsStream("/messages.yml")) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String key : config.getKeys(true)) {
                if (!config.isConfigurationSection(key)) {
                    bukkitKeys.add(key);
                }
            }
        }

        Set<String> lost = new TreeSet<>(rawKeys);
        lost.removeAll(bukkitKeys);
        assertEquals(Set.of(), lost,
                "these keys collapse into a section and lose their value: " + lost);
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyKeyIsReadAsTextNotAsABooleanOrNumber() throws IOException {
        // YAML 1.1 reads unquoted on/off/yes/no as booleans: the key
        // "playlist.value.on" would become "playlist.value.true" (S7-04).
        Map<Object, Object> raw;
        try (InputStream in = Messages.class.getResourceAsStream("/messages.yml")) {
            raw = (Map<Object, Object>) new Yaml().load(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        Set<String> nonText = new TreeSet<>();
        collectNonTextKeys("", raw, nonText);
        assertEquals(Set.of(), nonText, "quote these keys: " + nonText);
    }

    @SuppressWarnings("unchecked")
    private static void collectNonTextKeys(String prefix, Map<Object, Object> section, Set<String> out) {
        for (Map.Entry<Object, Object> entry : section.entrySet()) {
            String full = prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();
            if (!(entry.getKey() instanceof String)) {
                out.add(full + " (" + entry.getKey().getClass().getSimpleName() + ")");
            }
            if (entry.getValue() instanceof Map<?, ?> child) {
                collectNonTextKeys(full, (Map<Object, Object>) child, out);
            }
        }
    }

    private static void flattenRaw(String prefix, Map<Object, Object> section, Set<String> out) {
        for (Map.Entry<Object, Object> entry : section.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String full = prefix.isEmpty() ? key : prefix + "." + key;
            if (entry.getValue() instanceof Map<?, ?> child) {
                flattenRaw(full, (Map<Object, Object>) child, out);
            } else {
                out.add(full);
            }
        }
    }
}
