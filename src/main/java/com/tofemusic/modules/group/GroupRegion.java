package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * One persistent Music Disco region: a named cuboid in a world with a playback
 * mode, an optional playlist and a repeat mode. Immutable; the {@code with*}
 * methods return updated copies.
 *
 * @param name      lower-case identifier, unique across the server
 * @param worldId   the world the cuboid lives in
 * @param bounds    inclusive block box
 * @param mode      SYNC (shared timeline) or ON_ENTRY (per-player timeline)
 * @param playlist  assigned playlist name, or null (a region may exist empty)
 * @param repeat    repeat mode applied to the region playlist
 * @param silent    when true the region suppresses both region and default
 *                  music (a deliberately quiet zone); it wins over playlist
 * @param createdAt creation timestamp (millis), metadata only
 */
public record GroupRegion(String name, UUID worldId, RegionBounds bounds, GroupPlaybackMode mode,
                          String playlist, RepeatMode repeat, boolean silent, long createdAt) {

    /** Region names are also YAML keys, so keep them simple. */
    public static final Pattern NAME_PATTERN = Pattern.compile("[a-z0-9_-]{1,32}");

    /** Compatibility constructor: a non-silent region. */
    public GroupRegion(String name, UUID worldId, RegionBounds bounds, GroupPlaybackMode mode,
                       String playlist, RepeatMode repeat, long createdAt) {
        this(name, worldId, bounds, mode, playlist, repeat, false, createdAt);
    }

    public GroupRegion {
        name = normalizeName(name);
        Objects.requireNonNull(worldId, "worldId");
        Objects.requireNonNull(bounds, "bounds");
        mode = mode == null ? GroupPlaybackMode.SYNC : mode;
        playlist = playlist == null || playlist.isBlank() ? null : playlist.trim();
        repeat = repeat == null ? RepeatMode.NONE : repeat;
    }

    public static String normalizeName(String name) {
        String normalized = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (!NAME_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid region name '" + name
                    + "': use 1-32 characters of a-z, 0-9, '_' or '-'");
        }
        return normalized;
    }

    public static boolean isValidName(String name) {
        return name != null && NAME_PATTERN.matcher(name.trim().toLowerCase(Locale.ROOT)).matches();
    }

    public boolean contains(UUID world, int x, int y, int z) {
        return worldId.equals(world) && bounds.contains(x, y, z);
    }

    /** Regions can only overlap inside the same world. */
    public boolean overlaps(GroupRegion other) {
        return other != null && worldId.equals(other.worldId) && bounds.overlaps(other.bounds);
    }

    public GroupRegion withPlaylist(String newPlaylist) {
        return new GroupRegion(name, worldId, bounds, mode, newPlaylist, repeat, silent, createdAt);
    }

    public GroupRegion withMode(GroupPlaybackMode newMode) {
        return new GroupRegion(name, worldId, bounds, newMode, playlist, repeat, silent, createdAt);
    }

    public GroupRegion withRepeat(RepeatMode newRepeat) {
        return new GroupRegion(name, worldId, bounds, mode, playlist, newRepeat, silent, createdAt);
    }

    public GroupRegion withSilent(boolean newSilent) {
        return new GroupRegion(name, worldId, bounds, mode, playlist, repeat, newSilent, createdAt);
    }

    public String describe() {
        return name + " [" + mode + "] " + bounds.describe()
                + " playlist=" + (playlist == null ? "-" : playlist) + " repeat=" + repeat
                + (silent ? " silent" : "");
    }
}
