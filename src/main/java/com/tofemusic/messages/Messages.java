package com.tofemusic.messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads user-facing text from {@code messages.yml} and formats it with
 * {@code {placeholder}} substitution.
 *
 * <p>Text is normalized to MiniMessage once at load: legacy {@code &} codes are
 * compiled to tags, so a template may freely mix MiniMessage (gradients, hex
 * colors, decorations) with the old code style. Rendering parses the template
 * and serializes it back to the section-sign form Bukkit string APIs expect.
 * Every message has a fallback from the embedded {@code messages.yml}, so a
 * missing or partial file can never produce a blank line or an exception.
 */
public final class Messages {

    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder()
            .character('\u00a7').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    /** Last-resort values used when even the embedded messages.yml is unavailable. */
    private static final Map<String, String> CORE_FALLBACKS = Map.of(
            "prefix", "<gray>[</gray><gold>TofeMusic</gold><gray>]</gray> ",
            "errors.internal", "<red>An internal error occurred. Check the server console.</red>");

    private static volatile Map<String, String> embedded;

    private final Map<String, String> templates;

    private Messages(Map<String, String> templates) {
        Map<String, String> normalized = new HashMap<>(templates.size());
        for (Map.Entry<String, String> entry : templates.entrySet()) {
            normalized.put(entry.getKey(), Text.legacyToMini(entry.getValue()));
        }
        this.templates = Collections.unmodifiableMap(normalized);
    }

    /** Messages that only contain the embedded defaults (no messages.yml overlay). */
    public static Messages defaults() {
        return new Messages(embedded());
    }

    /**
     * Builds the message table from a {@code messages.yml} {@link FileConfiguration},
     * overlaying the embedded defaults so missing keys still resolve.
     */
    public static Messages load(FileConfiguration config) {
        Map<String, String> merged = new HashMap<>(embedded());
        flatten("", config, merged);
        return new Messages(merged);
    }

    private static Map<String, String> embedded() {
        Map<String, String> cached = embedded;
        if (cached != null) {
            return cached;
        }
        Map<String, String> loaded = new HashMap<>(CORE_FALLBACKS);
        try (InputStream stream = Messages.class.getResourceAsStream("/messages.yml")) {
            if (stream != null) {
                try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    flatten("", YamlConfiguration.loadConfiguration(reader), loaded);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Keep the core fallbacks; a broken resource must not disable the plugin.
        }
        embedded = Map.copyOf(loaded);
        return embedded;
    }

    private static void flatten(String prefix, ConfigurationSection section, Map<String, String> out) {
        for (String key : section.getKeys(false)) {
            String full = prefix.isEmpty() ? key : prefix + "." + key;
            if (section.isConfigurationSection(key)) {
                flatten(full, section.getConfigurationSection(key), out);
            } else if (section.isString(key)) {
                out.put(full, section.getString(key));
            }
        }
    }

    public String get(String key) {
        return templates.getOrDefault(key, key);
    }

    public String format(String key, Map<String, String> placeholders) {
        return SECTION.serialize(Text.parse(raw(key, placeholders, true)));
    }

    public String format(String key, String... pairs) {
        return format(key, toMap(pairs));
    }

    /**
     * Substitutes {@code {placeholder}} pairs without translating color codes.
     * Used by the now-playing overlay, which applies its animated gradient to
     * the plain result itself.
     */
    public String plainFormat(String key, Map<String, String> placeholders) {
        return raw(key, placeholders, false);
    }

    public String plainFormat(String key, String... pairs) {
        return plainFormat(key, toMap(pairs));
    }

    /** Formats with the global prefix prepended (for single-line feedback). */
    public String prefixed(String key, Map<String, String> placeholders) {
        return SECTION.serialize(Text.parse(get("prefix") + raw(key, placeholders, true)));
    }

    public String prefixed(String key, String... pairs) {
        return prefixed(key, toMap(pairs));
    }

    private String raw(String key, Map<String, String> placeholders, boolean escapeValues) {
        String message = get(key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String placeholder = "{" + entry.getKey() + "}";
            String value = entry.getValue() == null ? "" : entry.getValue();
            message = message.replace(placeholder, escapeValues ? Text.escape(value) : value);
        }
        return message;
    }

    /**
     * Translates MiniMessage (or legacy codes) into the section-sign form
     * Bukkit's string APIs still expect. Already-translated text is returned
     * unchanged so the call is idempotent.
     */
    public static String colorize(String text) {
        if (text == null) {
            return "";
        }
        if (text.indexOf('\u00a7') >= 0 && text.indexOf('<') < 0) {
            return text;
        }
        return SECTION.serialize(toComponent(text));
    }

    /**
     * Parses MiniMessage or legacy text into an Adventure component. Text that
     * already carries section-sign codes is deserialized as legacy so a
     * formatted string round-trips without double parsing.
     */
    public static Component toComponent(String text) {
        if (text == null) {
            return Component.empty();
        }
        if (text.indexOf('\u00a7') >= 0 && text.indexOf('<') < 0) {
            return SECTION.deserialize(text);
        }
        return Text.parse(text);
    }

    private static Map<String, String> toMap(String... pairs) {
        Map<String, String> placeholders = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            placeholders.put(pairs[i], pairs[i + 1]);
        }
        return placeholders;
    }
}
