package com.tofemusic.api.v1;

import com.tofemusic.api.v1.defaultmusic.DefaultAssignments;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicSettings;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.api.v1.group.RegionStatus;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.api.v1.individual.ListeningStats;
import com.tofemusic.api.v1.individual.PlaybackProgress;
import com.tofemusic.api.v1.individual.PlaybackStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Immutability and invariants of the public data and result types. */
class PublicModelTest {

    private final UUID player = UUID.randomUUID();
    private final UUID world = UUID.randomUUID();

    @Test
    void collectionsAreCopiedAndUnmodifiable() {
        List<String> queue = new ArrayList<>(List.of("a", "b"));
        PlaybackStatus status = new PlaybackStatus(player, "x", null, null, 50, 1.0, queue, -3, false, -1, null);
        queue.add("c");
        assertEquals(List.of("a", "b"), status.queue(), "a later change to the source list is not visible");
        assertThrows(UnsupportedOperationException.class, () -> status.queue().add("d"));
        assertEquals(PlaybackState.STOPPED, status.state());
        assertEquals(RepeatMode.OFF, status.repeat());
        assertEquals(0, status.historySize());
        assertEquals(0L, status.listeningMillis());

        List<UUID> participants = new ArrayList<>(List.of(player));
        RegionStatus region = new RegionStatus("arena", null, null, null, true, null, -1, participants, -1, null);
        participants.clear();
        assertEquals(List.of(player), region.participants());
        assertThrows(UnsupportedOperationException.class, () -> region.participants().clear());
        assertEquals(PlaybackMode.SYNC, region.mode());

        Map<UUID, String> worlds = new HashMap<>(Map.of(world, "forest"));
        DefaultAssignments assignments = new DefaultAssignments(" ", worlds);
        worlds.clear();
        assertNull(assignments.globalPlaylist(), "blank means no assignment");
        assertEquals("forest", assignments.forWorld(world).orElseThrow());
        assertThrows(UnsupportedOperationException.class, () -> assignments.worldPlaylists().put(world, "x"));

        ListeningStats stats = new ListeningStats(-5, -1, null, -2, null, new ArrayList<>(List.of("a")));
        assertThrows(UnsupportedOperationException.class, () -> stats.recentlyPlayed().add("b"));
        assertEquals(0L, stats.totalListeningMillis());
        assertTrue(ListeningStats.empty().topSong().isEmpty());
    }

    @Test
    void regionBoundsRejectInvertedBoxes() {
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(5, 0, 0, 0, 1, 1));
        RegionBounds box = RegionBounds.between(9, 9, 9, 0, 0, 0);
        assertEquals(1000L, box.volume());
        assertTrue(box.contains(0, 9, 5));
        assertTrue(box.overlaps(new RegionBounds(9, 9, 9, 12, 12, 12)), "a shared boundary block overlaps");
        assertFalse(box.overlaps(new RegionBounds(10, 0, 0, 12, 1, 1)));
    }

    @Test
    void regionDistinguishesSilentFromNoPlaylist() {
        RegionBounds box = new RegionBounds(0, 0, 0, 1, 1, 1);
        Region silent = new Region("quiet", world, box, null, "calm", null, true, 0L);
        Region empty = new Region("empty", world, box, null, " ", null, false, 0L);
        Region playing = new Region("arena", world, box, PlaybackMode.ON_ENTRY, "calm", RepeatMode.ALL, false, 0L);

        assertFalse(silent.hasSoundtrack());
        assertFalse(empty.hasSoundtrack());
        assertTrue(empty.assignedPlaylist().isEmpty());
        assertTrue(playing.hasSoundtrack());
        assertTrue(playing.contains(world, 1, 1, 1));
        assertFalse(playing.contains(UUID.randomUUID(), 1, 1, 1));
        assertThrows(NullPointerException.class, () -> new Region(null, world, box, null, null, null, false, 0L));
    }

    @Test
    void resultsTellSuccessFromRejection() {
        assertTrue(new IndividualResult.Playing("a").isSuccess());
        assertTrue(new IndividualResult.Stopped().isSuccess());
        assertFalse(new IndividualResult.Rejected(IndividualResult.Reason.UNKNOWN_SONG, null).isSuccess());
        assertEquals("", new IndividualResult.Rejected(IndividualResult.Reason.UNAVAILABLE, null).detail());
        assertThrows(NullPointerException.class, () -> new IndividualResult.Rejected(null, "x"));
        assertThrows(NullPointerException.class, () -> new IndividualResult.Playing(null));

        assertTrue(new GroupResult.Stopped("arena").isSuccess());
        assertFalse(new GroupResult.Rejected(GroupResult.Reason.OVERLAP, "x").isSuccess());
        assertThrows(NullPointerException.class, () -> new GroupResult.Rejected(null, "x"));

        DefaultMusicResult applied = new DefaultMusicResult.Applied(new DefaultAssignments(null, null),
                new DefaultMusicSettings(0, null));
        assertTrue(applied.isSuccess());
        assertFalse(new DefaultMusicResult.Rejected(DefaultMusicResult.Reason.STORAGE_FAILURE, "x").isSuccess());
    }

    @Test
    void everyResultFamilyHasExplicitUnavailableAndInternalErrorReasons() {
        for (String name : List.of("UNAVAILABLE", "INVALID_ARGUMENT", "INTERNAL_ERROR")) {
            IndividualResult.Reason.valueOf(name);
            GroupResult.Reason.valueOf(name);
            DefaultMusicResult.Reason.valueOf(name);
        }
        IndividualResult.Reason.valueOf("PLAYER_OFFLINE");
        IndividualResult.Reason.valueOf("STORAGE_FAILURE");
        GroupResult.Reason.valueOf("INVALID_WORLD");
        GroupResult.Reason.valueOf("OVERLAP");
        GroupResult.Reason.valueOf("STORAGE_FAILURE");
        DefaultMusicResult.Reason.valueOf("INVALID_WORLD");
        DefaultMusicResult.Reason.valueOf("PLAYER_OFFLINE");
        DefaultMusicResult.Reason.valueOf("PLAYLIST_NOT_FOUND");
    }

    @Test
    void sourcesResolutionsAndSettingsNormalize() {
        assertEquals(Resolution.Origin.NONE, new Resolution(null, Resolution.Origin.WORLD).origin(),
                "no playlist always means NONE");
        assertTrue(new Resolution("calm", Resolution.Origin.GLOBAL).hasPlaylist());
        MusicSource source = new MusicSource(player, null, null, null, null, false);
        assertEquals(MusicSource.Kind.SILENT, source.kind());
        assertFalse(source.isPlaying());
        assertEquals(0L, new DefaultMusicSettings(-10, RepeatMode.ONE).fadeMillis());
        assertEquals(RepeatMode.ALL, new DefaultMusicSettings(100, null).repeat());
    }

    @Test
    void progressAndMembershipHelpers() {
        PlaybackProgress progress = new PlaybackProgress("a", null, null, 150, 100);
        assertEquals(1.0, progress.fraction());
        assertEquals(0.0, new PlaybackProgress("a", null, null, 10, 0).fraction());

        MembershipChange moved = new MembershipChange(player, "lobby", "arena", false);
        assertTrue(moved.entered("arena"));
        assertTrue(moved.left("lobby"));
        assertFalse(moved.entered("lobby"));
    }

    @Test
    void availabilityHelpers() {
        AvailabilityChange up = new AvailabilityChange(ServiceType.GROUP, Availability.MODULE_DISABLED,
                Availability.AVAILABLE);
        assertTrue(up.becameAvailable());
        assertFalse(up.becameUnavailable());
        assertTrue(Availability.AVAILABLE.isAvailable());
        assertFalse(Availability.INACTIVE_MODE.isAvailable());
        assertEquals(ServiceType.GROUP, new ServiceUnavailableException(ServiceType.GROUP).service());
    }

    @Test
    void subscriptionCloseDelegatesToUnsubscribe() {
        boolean[] cancelled = {false};
        Subscription subscription = new Subscription() {
            @Override
            public void unsubscribe() {
                cancelled[0] = true;
            }

            @Override
            public boolean isActive() {
                return !cancelled[0];
            }
        };
        try (subscription) {
            assertTrue(subscription.isActive());
        }
        assertTrue(cancelled[0]);
    }
}
