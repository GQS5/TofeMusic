package com.tofemusic.integration;

import com.tofemusic.api.v1.PlaybackState;
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.defaultmusic.DefaultAssignments;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicSettings;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.api.v1.group.RegionStatus;
import com.tofemusic.api.v1.individual.ListeningStats;
import com.tofemusic.api.v1.individual.PlaybackProgress;
import com.tofemusic.api.v1.individual.PlaybackStatus;
import com.tofemusic.modules.group.DefaultMusicAssignment;
import com.tofemusic.modules.group.DefaultMusicConfig;
import com.tofemusic.modules.group.DefaultMusicResolver;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import com.tofemusic.modules.individual.IndividualProgress;
import com.tofemusic.modules.individual.IndividualStatus;
import com.tofemusic.stats.PlayerStats;

import java.util.Objects;
import java.util.UUID;

/**
 * Converts between internal module types and the public API records. Every
 * conversion copies; nothing internal or mutable escapes through the API.
 */
public final class ApiMapper {

    private ApiMapper() {
    }

    // ------------------------------------------------------------------
    // Shared enums
    // ------------------------------------------------------------------

    public static RepeatMode repeat(com.tofemusic.model.RepeatMode internal) {
        if (internal == null) {
            return RepeatMode.OFF;
        }
        return switch (internal) {
            case NONE -> RepeatMode.OFF;
            case ONE -> RepeatMode.ONE;
            case ALL -> RepeatMode.ALL;
        };
    }

    public static com.tofemusic.model.RepeatMode repeat(RepeatMode external) {
        Objects.requireNonNull(external, "repeat");
        return switch (external) {
            case OFF -> com.tofemusic.model.RepeatMode.NONE;
            case ONE -> com.tofemusic.model.RepeatMode.ONE;
            case ALL -> com.tofemusic.model.RepeatMode.ALL;
        };
    }

    public static PlaybackState state(com.tofemusic.model.PlaybackState internal) {
        if (internal == null) {
            return PlaybackState.STOPPED;
        }
        return switch (internal) {
            case PLAYING -> PlaybackState.PLAYING;
            case PAUSED -> PlaybackState.PAUSED;
            case STOPPED -> PlaybackState.STOPPED;
            case FINISHED -> PlaybackState.FINISHED;
        };
    }

    public static PlaybackMode mode(GroupPlaybackMode internal) {
        return internal == GroupPlaybackMode.ON_ENTRY ? PlaybackMode.ON_ENTRY : PlaybackMode.SYNC;
    }

    public static GroupPlaybackMode mode(PlaybackMode external) {
        Objects.requireNonNull(external, "mode");
        return external == PlaybackMode.ON_ENTRY ? GroupPlaybackMode.ON_ENTRY : GroupPlaybackMode.SYNC;
    }

    // ------------------------------------------------------------------
    // Individual
    // ------------------------------------------------------------------

    public static PlaybackStatus status(UUID playerId, IndividualStatus internal) {
        return new PlaybackStatus(playerId, internal.currentSong(), state(internal.state()),
                repeat(internal.repeat()), internal.volume(), internal.speed(), internal.queue(),
                internal.historySize(), internal.favorite(), internal.listeningMillis(),
                internal.lastError());
    }

    public static PlaybackProgress progress(IndividualProgress internal) {
        return new PlaybackProgress(internal.songId(), internal.artist(), state(internal.state()),
                internal.positionSeconds(), internal.lengthSeconds());
    }

    public static ListeningStats stats(PlayerStats internal) {
        if (internal == null) {
            return ListeningStats.empty();
        }
        return new ListeningStats(internal.totalListeningMillis(), internal.songsPlayed(),
                internal.mostPlayedSong(), internal.mostPlayedSongCount(),
                internal.mostPlayedArtist(), internal.recentlyPlayed());
    }

    // ------------------------------------------------------------------
    // Group
    // ------------------------------------------------------------------

    public static RegionBounds bounds(com.tofemusic.modules.group.RegionBounds internal) {
        return new RegionBounds(internal.minX(), internal.minY(), internal.minZ(),
                internal.maxX(), internal.maxY(), internal.maxZ());
    }

    public static com.tofemusic.modules.group.RegionBounds bounds(RegionBounds external) {
        return new com.tofemusic.modules.group.RegionBounds(external.minX(), external.minY(),
                external.minZ(), external.maxX(), external.maxY(), external.maxZ());
    }

    public static Region region(GroupRegion internal) {
        return new Region(internal.name(), internal.worldId(), bounds(internal.bounds()),
                mode(internal.mode()), internal.playlist(), repeat(internal.repeat()),
                internal.silent(), internal.createdAt());
    }

    public static RegionStatus status(GroupStatus internal) {
        return new RegionStatus(internal.region(), mode(internal.mode()), internal.playlist(),
                repeat(internal.repeat()), internal.sessionActive(), internal.currentSong(),
                internal.positionSeconds(), internal.participants(), internal.queuedSongs(),
                internal.lastError());
    }

    // ------------------------------------------------------------------
    // Default Music
    // ------------------------------------------------------------------

    public static DefaultAssignments assignments(DefaultMusicAssignment internal) {
        if (internal == null) {
            return new DefaultAssignments(null, java.util.Map.of());
        }
        return new DefaultAssignments(internal.globalPlaylist(), internal.worldPlaylists());
    }

    public static DefaultMusicSettings settings(DefaultMusicConfig internal) {
        DefaultMusicConfig config = internal == null ? DefaultMusicConfig.defaults() : internal;
        return new DefaultMusicSettings(config.fadeMillis(), repeat(config.repeat()));
    }

    public static Resolution resolution(DefaultMusicResolver.Resolution internal) {
        if (internal == null) {
            return new Resolution(null, Resolution.Origin.NONE);
        }
        Resolution.Origin origin = switch (internal.origin()) {
            case WORLD -> Resolution.Origin.WORLD;
            case GLOBAL -> Resolution.Origin.GLOBAL;
            case NONE -> Resolution.Origin.NONE;
        };
        return new Resolution(internal.playlist(), origin);
    }

    public static MusicSource source(PlayerMusicSourceState internal) {
        MusicSource.Kind kind = switch (internal.kind()) {
            case SILENT -> MusicSource.Kind.SILENT;
            case DEFAULT -> MusicSource.Kind.DEFAULT;
            case REGION -> MusicSource.Kind.REGION;
            case TRANSITIONING -> MusicSource.Kind.TRANSITIONING;
        };
        return new MusicSource(internal.playerId(), kind, internal.region(), internal.playlist(),
                internal.song(), internal.fading());
    }
}
