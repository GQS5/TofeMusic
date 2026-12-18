package com.tofemusic.modules.group;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Assignment precedence: world-specific over global, global fallback, silence
 * when neither exists, and world identity by UUID.
 */
class DefaultMusicResolverTest {

    private final DefaultMusicResolver resolver = new DefaultMusicResolver();
    private final UUID worldA = UUID.randomUUID();
    private final UUID worldB = UUID.randomUUID();

    @Test
    void globalIsTheFallback() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty().withGlobal("calm");

        DefaultMusicResolver.Resolution result = resolver.resolve(worldA, assignment);

        assertEquals("calm", result.playlist());
        assertEquals(DefaultMusicResolver.Origin.GLOBAL, result.origin());
        assertTrue(result.hasPlaylist());
    }

    @Test
    void worldAssignmentOverridesGlobal() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withGlobal("calm").withWorld(worldA, "forest");

        assertEquals("forest", resolver.resolve(worldA, assignment).playlist());
        assertEquals(DefaultMusicResolver.Origin.WORLD,
                resolver.resolve(worldA, assignment).origin());
    }

    @Test
    void anotherWorldStillUsesGlobal() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withGlobal("calm").withWorld(worldA, "forest");

        DefaultMusicResolver.Resolution result = resolver.resolve(worldB, assignment);

        assertEquals("calm", result.playlist());
        assertEquals(DefaultMusicResolver.Origin.GLOBAL, result.origin());
    }

    @Test
    void worldOnlyAssignmentAppliesWithoutGlobal() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withWorld(worldA, "forest");

        assertEquals("forest", resolver.resolve(worldA, assignment).playlist());
        assertFalse(resolver.resolve(worldB, assignment).hasPlaylist());
    }

    @Test
    void noAssignmentMeansSilence() {
        DefaultMusicResolver.Resolution result = resolver.resolve(worldA,
                DefaultMusicAssignment.empty());

        assertFalse(result.hasPlaylist());
        assertEquals(DefaultMusicResolver.Origin.NONE, result.origin());
    }

    @Test
    void nullWorldCanOnlyMatchGlobal() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withGlobal("calm").withWorld(worldA, "forest");

        assertEquals("calm", resolver.resolve(null, assignment).playlist());
    }

    @Test
    void nullAssignmentIsSilence() {
        assertFalse(resolver.resolve(worldA, null).hasPlaylist());
    }

    @Test
    void worldIdentityIsTheUuidNotTheName() {
        // Two different UUIDs never share an assignment even if a display name
        // would look the same; the map is keyed by UUID only.
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withWorld(worldA, "forest");

        assertEquals("forest", resolver.resolve(worldA, assignment).playlist());
        assertFalse(resolver.resolve(worldB, assignment).hasPlaylist());
        assertEquals(Map.of(worldA, "forest"), assignment.worldPlaylists());
    }

    @Test
    void removingAWorldRevealsTheGlobalAgain() {
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty()
                .withGlobal("calm").withWorld(worldA, "forest");

        DefaultMusicAssignment updated = assignment.withoutWorld(worldA);

        assertEquals("calm", resolver.resolve(worldA, updated).playlist());
        assertEquals(DefaultMusicResolver.Origin.GLOBAL,
                resolver.resolve(worldA, updated).origin());
    }

    @Test
    void blankPlaylistsAreNotAssignments() {
        DefaultMusicAssignment assignment = new DefaultMusicAssignment("  ", Map.of(worldA, " "));

        assertTrue(assignment.isEmpty());
        assertFalse(resolver.resolve(worldA, assignment).hasPlaylist());
    }
}
