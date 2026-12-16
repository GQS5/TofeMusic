package com.tofemusic.messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single text path for the plugin: legacy Bukkit {@code &} codes and
 * MiniMessage share one representation. Configured text is normalized once at
 * load ({@link #legacyToMini(String)}), and every render goes through
 * {@link #parse(String)} so a malformed tag can never break a menu.
 */
public final class Text {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern REPEATED_HEX =
            Pattern.compile("&x((?:&[0-9a-fA-F]){6})");
    private static final Pattern LEGACY = Pattern.compile("&(.)", Pattern.DOTALL);
    private static final Pattern TAGS = Pattern.compile("<[^<>]*>");

    private static final Map<Character, String> COLORS = Map.ofEntries(
            Map.entry('0', "black"), Map.entry('1', "dark_blue"), Map.entry('2', "dark_green"),
            Map.entry('3', "dark_aqua"), Map.entry('4', "dark_red"), Map.entry('5', "dark_purple"),
            Map.entry('6', "gold"), Map.entry('7', "gray"), Map.entry('8', "dark_gray"),
            Map.entry('9', "blue"), Map.entry('a', "green"), Map.entry('b', "aqua"),
            Map.entry('c', "red"), Map.entry('d', "light_purple"), Map.entry('e', "yellow"),
            Map.entry('f', "white"));

    private static final Map<Character, String> FORMATS = Map.ofEntries(
            Map.entry('k', "obfuscated"), Map.entry('l', "bold"), Map.entry('m', "strikethrough"),
            Map.entry('n', "underlined"), Map.entry('o', "italic"));

    /** Bare-word (or arg-form) tags MiniMessage understands; anything else is stripped. */
    private static final java.util.Set<String> KNOWN_TAGS = java.util.Set.of(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white",
            "bold", "b", "italic", "em", "i", "underlined", "underline", "u",
            "strikethrough", "strike", "s", "obfuscated", "obf",
            "reset", "newline", "br", "rainbow", "pride", "shadow", "gradient", "transition",
            "color", "font", "hover", "click", "key", "insert", "lang", "score", "selector",
            "nbt", "translatable");

    private static final Pattern TAG = Pattern.compile("(?<!\\\\)<(/?)([#a-zA-Z_][^<>]*)>");

    private Text() {
    }

    /**
     * Compiles legacy {@code &} codes to MiniMessage tags. {@code &&} is a
     * literal ampersand; {@code &#RRGGBB} and {@code &x&R&R&G&G&B&B} become hex
     * color tags.
     */
    public static String legacyToMini(String text) {
        if (text == null || text.indexOf('&') < 0) {
            return text;
        }
        String protectedText = text.replace("&&", "\u0000");
        protectedText = REPEATED_HEX.matcher(protectedText).replaceAll(match -> {
            String codes = match.group(1);
            StringBuilder hex = new StringBuilder("<#");
            for (int i = 0; i < codes.length(); i += 2) {
                hex.append(codes.charAt(i + 1));
            }
            return hex.append('>').toString();
        });
        protectedText = HEX.matcher(protectedText).replaceAll("<#$1>");
        Matcher matcher = LEGACY.matcher(protectedText);
        StringBuilder out = new StringBuilder(protectedText.length() + 16);
        while (matcher.find()) {
            char code = Character.toLowerCase(matcher.group(1).charAt(0));
            String replacement;
            if (code == 'r') {
                replacement = "<reset>";
            } else if (COLORS.containsKey(code)) {
                replacement = "<" + COLORS.get(code) + ">";
            } else if (FORMATS.containsKey(code)) {
                replacement = "<" + FORMATS.get(code) + ">";
            } else {
                replacement = matcher.group(0);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString().replace("\u0000", "&");
    }

    /**
     * Parses MiniMessage into a component. Legacy codes are compiled first; a
     * malformed tag falls back to the plain text with the tags removed so the
     * menu still renders something readable.
     */
    public static Component parse(String miniMessage) {
        if (miniMessage == null) {
            return Component.empty();
        }
        String mini = sanitize(legacyToMini(miniMessage));
        try {
            return MINI.deserialize(mini);
        } catch (RuntimeException malformed) {
            return Component.text(stripTags(mini).replace("\\<", "<"));
        }
    }

    /**
     * Drops tags MiniMessage does not know, keeping the readable text instead
     * of leaking a raw {@code <typo>} into a menu.
     */
    private static String sanitize(String mini) {
        Matcher matcher = TAG.matcher(mini);
        StringBuilder out = new StringBuilder(mini.length());
        while (matcher.find()) {
            String body = matcher.group(2);
            String bare = body.split(":", 2)[0].toLowerCase(java.util.Locale.ROOT);
            boolean known = bare.startsWith("#") || KNOWN_TAGS.contains(bare);
            matcher.appendReplacement(out, known ? Matcher.quoteReplacement(matcher.group(0)) : "");
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** Removes MiniMessage tags, leaving the plain text behind. */
    public static String stripTags(String text) {
        if (text == null) {
            return "";
        }
        return TAGS.matcher(text).replaceAll("");
    }

    /** Escapes a substituted value so user data can never inject MiniMessage tags. */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("<", "\\<");
    }
}
