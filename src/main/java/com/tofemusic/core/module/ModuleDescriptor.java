package com.tofemusic.core.module;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Static metadata of a module: what it is called, what it needs and what it
 * cannot run next to. Descriptors are immutable and registered once.
 */
public record ModuleDescriptor(
        ModuleId id,
        String name,
        String version,
        String description,
        List<ModuleId> dependencies,
        Set<ModuleId> excludes) {

    public ModuleDescriptor {
        Objects.requireNonNull(id, "id");
        name = requireText(name, "name");
        version = requireText(version, "version");
        description = description == null ? "" : description.trim();
        dependencies = dependencies == null ? List.of() : List.copyOf(new LinkedHashSet<>(dependencies));
        excludes = excludes == null ? Set.of() : Set.copyOf(excludes);
        if (dependencies.contains(id)) {
            throw new IllegalArgumentException("Module " + id + " cannot depend on itself");
        }
        if (excludes.contains(id)) {
            throw new IllegalArgumentException("Module " + id + " cannot exclude itself");
        }
    }

    public static ModuleDescriptor of(ModuleId id, String name, String version, String description) {
        return new ModuleDescriptor(id, name, version, description, List.of(), Set.of());
    }

    private static String requireText(String value, String what) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Module " + what + " must not be blank");
        }
        return value.trim();
    }
}
