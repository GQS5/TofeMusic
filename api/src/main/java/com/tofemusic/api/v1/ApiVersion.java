package com.tofemusic.api.v1;

import java.util.Objects;

/**
 * The version of the public TofeMusic API contract, independent of the plugin
 * version.
 *
 * <ul>
 *   <li><b>major</b> changes only for a breaking contract change. A new major
 *       version gets a new package ({@code com.tofemusic.api.v2}), so code
 *       compiled against {@code v1} never links against changed contracts.</li>
 *   <li><b>minor</b> grows for compatible additions: new methods with default
 *       implementations, new listener callbacks, new failure reasons.</li>
 *   <li><b>patch</b> grows for documentation and behaviour fixes that keep the
 *       contract.</li>
 * </ul>
 *
 * <p>Compare with {@link #isAtLeast(int, int)} before calling a method that
 * the documentation marks {@code @since 1.x}. See {@code docs/API_VERSIONING.md}.</p>
 *
 * @param major breaking-change counter
 * @param minor compatible-addition counter
 * @param patch fix counter
 * @since 1.0
 */
public record ApiVersion(int major, int minor, int patch) implements Comparable<ApiVersion> {

    /** The API version these classes implement. */
    public static final ApiVersion CURRENT = new ApiVersion(1, 0, 0);

    public ApiVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Version parts must not be negative: "
                    + major + "." + minor + "." + patch);
        }
    }

    /**
     * True when a consumer written for {@code requiredMajor.requiredMinor} can use
     * this version: the major versions match and this minor is the same or newer.
     */
    public boolean isAtLeast(int requiredMajor, int requiredMinor) {
        return major == requiredMajor && minor >= requiredMinor;
    }

    /** True when both versions share the same major version. */
    public boolean isCompatibleWith(ApiVersion other) {
        return other != null && other.major == major;
    }

    /** Parses {@code "1.2.3"} or {@code "1.2"}. */
    public static ApiVersion parse(String text) {
        Objects.requireNonNull(text, "text");
        String[] parts = text.trim().split("\\.");
        if (parts.length < 2 || parts.length > 3) {
            throw new IllegalArgumentException("Expected major.minor[.patch]: " + text);
        }
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            int patch = parts.length == 3 ? Integer.parseInt(parts[2]) : 0;
            return new ApiVersion(major, minor, patch);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected major.minor[.patch]: " + text, e);
        }
    }

    @Override
    public int compareTo(ApiVersion other) {
        int byMajor = Integer.compare(major, other.major);
        if (byMajor != 0) {
            return byMajor;
        }
        int byMinor = Integer.compare(minor, other.minor);
        return byMinor != 0 ? byMinor : Integer.compare(patch, other.patch);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
