package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;

import java.util.Collections;
import java.util.Set;

public record ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                          SongsData songs, QueueData queue, StatsData stats, SettingsData settings,
                          TransportContext transport, NowPlayingData nowPlaying) {

    public ViewRequest {
        if (playerPermissions == null) {
            playerPermissions = Set.of();
        }
        playerPermissions = Collections.unmodifiableSet(playerPermissions);
        pageSize = Slots.normalizePageSize(pageSize);
        page = Math.max(1, page);
        if (songs == null) {
            songs = SongsData.empty();
        }
        if (queue == null) {
            queue = QueueData.empty();
        }
        if (stats == null) {
            stats = StatsData.empty();
        }
        if (settings == null) {
            settings = SettingsData.empty();
        }
        if (transport == null) {
            transport = TransportContext.idle();
        }
        if (nowPlaying == null) {
            nowPlaying = NowPlayingData.empty();
        }
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                       SongsData songs, QueueData queue, StatsData stats, SettingsData settings,
                       TransportContext transport) {
        this(viewId, page, pageSize, playerPermissions, songs, queue, stats, settings, transport,
                NowPlayingData.empty());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions) {
        this(viewId, page, pageSize, playerPermissions, SongsData.empty(), QueueData.empty(),
                StatsData.empty(), SettingsData.empty(), TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions, SongsData songs) {
        this(viewId, page, pageSize, playerPermissions, songs, QueueData.empty(),
                StatsData.empty(), SettingsData.empty(), TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                       SongsData songs, QueueData queue, StatsData stats, SettingsData settings) {
        this(viewId, page, pageSize, playerPermissions, songs, queue, stats, settings,
                TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                       SongsData songs, QueueData queue) {
        this(viewId, page, pageSize, playerPermissions, songs, queue,
                StatsData.empty(), SettingsData.empty(), TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                       StatsData stats) {
        this(viewId, page, pageSize, playerPermissions, SongsData.empty(), QueueData.empty(),
                stats, SettingsData.empty(), TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, int pageSize, Set<String> playerPermissions,
                       SettingsData settings) {
        this(viewId, page, pageSize, playerPermissions, SongsData.empty(), QueueData.empty(),
                StatsData.empty(), settings, TransportContext.idle());
    }
}
