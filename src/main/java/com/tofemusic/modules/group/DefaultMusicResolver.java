package com.tofemusic.modules.group;

import java.util.UUID;

/**
 * Pure resolution of which default playlist applies to a player's world.
 *
 * <h2>Precedence (highest first)</h2>
 * <ol>
 *   <li>A Music Disco region with an assigned playlist - the region source
 *       wins over every default. Regions are resolved by
 *       {@link GroupSessionManager}/{@link GroupRegionManager}, not here.</li>
 *   <li>The world-specific default assignment for the player's world UUID.</li>
 *   <li>The global default assignment.</li>
 *   <li>No assignment: silence outside regions.</li>
 * </ol>
 *
 * <p>A world assignment always overrides the global fallback, even when both
 * name the same playlist. An unknown {@code worldId} (null) can only match the
 * global fallback. This class is stateless and safe from every thread.</p>
 */
public final class DefaultMusicResolver {

    public enum Origin {
        WORLD,
        GLOBAL,
        NONE
    }

    /** The playlist that applies and where the decision came from. */
    public record Resolution(String playlist, Origin origin) {

        public Resolution {
            playlist = DefaultMusicAssignment.normalize(playlist);
            origin = playlist == null ? Origin.NONE : (origin == null ? Origin.NONE : origin);
        }

        public boolean hasPlaylist() {
            return playlist != null;
        }

        public static Resolution none() {
            return new Resolution(null, Origin.NONE);
        }
    }

    public Resolution resolve(UUID worldId, DefaultMusicAssignment assignment) {
        if (assignment == null) {
            return Resolution.none();
        }
        if (worldId != null) {
            String world = assignment.worldPlaylists().get(worldId);
            if (world != null) {
                return new Resolution(world, Origin.WORLD);
            }
        }
        if (assignment.globalPlaylist() != null) {
            return new Resolution(assignment.globalPlaylist(), Origin.GLOBAL);
        }
        return Resolution.none();
    }
}
