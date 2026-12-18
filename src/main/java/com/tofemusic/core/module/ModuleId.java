package com.tofemusic.core.module;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A namespaced module identifier, e.g. {@code tofemusic:individual}. The
 * namespace keeps third-party modules from ever colliding with core ones.
 */
public record ModuleId(String namespace, String name) implements Comparable<ModuleId> {

    private static final Pattern PART = Pattern.compile("[a-z0-9_-]{1,32}");
    public static final String CORE_NAMESPACE = "tofemusic";

    public ModuleId {
        namespace = normalize(namespace, "namespace");
        name = normalize(name, "name");
    }

    private static String normalize(String value, String what) {
        String lower = Objects.requireNonNull(value, what).toLowerCase(Locale.ROOT);
        if (!PART.matcher(lower).matches()) {
            throw new IllegalArgumentException("Invalid module " + what + " '" + value
                    + "': use 1-32 characters of a-z, 0-9, '_' or '-'");
        }
        return lower;
    }

    /** Parses {@code namespace:name}; a bare name is a core module. */
    public static ModuleId parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Module id must not be blank");
        }
        String trimmed = value.trim();
        int colon = trimmed.indexOf(':');
        if (colon < 0) {
            return new ModuleId(CORE_NAMESPACE, trimmed);
        }
        return new ModuleId(trimmed.substring(0, colon), trimmed.substring(colon + 1));
    }

    public static ModuleId core(String name) {
        return new ModuleId(CORE_NAMESPACE, name);
    }

    /** True for modules shipped inside the plugin. */
    public boolean isCore() {
        return CORE_NAMESPACE.equals(namespace);
    }

    public String key() {
        return namespace + ":" + name;
    }

    @Override
    public String toString() {
        return key();
    }

    @Override
    public int compareTo(ModuleId other) {
        return key().compareTo(other.key());
    }
}
