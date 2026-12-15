package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;

import java.util.Collections;
import java.util.Set;

public record ViewRequest(String viewId, int page, String query, long renderToken,
                          int accentArgb, int pageSize, Set<String> playerPermissions,
                          SongsData songs, PlaylistData playlist, ConfirmData confirm,
                          StatsData stats, SettingsData settings, TransportContext transport) {

    public ViewRequest {
        if (playerPermissions == null) {
            playerPermissions = Set.of();
        }
        playerPermissions = Collections.unmodifiableSet(playerPermissions);
        pageSize = Math.max(1, Math.min(pageSize, Slots.PAGE_SIZE));
        page = Math.max(1, page);
        if (songs == null) {
            songs = SongsData.empty();
        }
        if (playlist == null) {
            playlist = PlaylistData.empty();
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
    }

    public ViewRequest(String viewId, int page, String query, long renderToken,
                       int accentArgb, int pageSize, Set<String> playerPermissions,
                       SongsData songs, PlaylistData playlist, ConfirmData confirm,
                       StatsData stats, SettingsData settings) {
        this(viewId, page, query, renderToken, accentArgb, pageSize, playerPermissions,
                songs, playlist, confirm, stats, settings, TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, String query, long renderToken,
                       int accentArgb, int pageSize, Set<String> playerPermissions) {
        this(viewId, page, query, renderToken, accentArgb, pageSize, playerPermissions,
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), SettingsData.empty(),
                TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, String query, long renderToken,
                       int accentArgb, int pageSize, Set<String> playerPermissions, SongsData songs) {
        this(viewId, page, query, renderToken, accentArgb, pageSize, playerPermissions,
                songs, PlaylistData.empty(), null, StatsData.empty(), SettingsData.empty(),
                TransportContext.idle());
    }

    public ViewRequest(String viewId, int page, String query, long renderToken,
                       int accentArgb, int pageSize, Set<String> playerPermissions,
                       SongsData songs, PlaylistData playlist, ConfirmData confirm) {
        this(viewId, page, query, renderToken, accentArgb, pageSize, playerPermissions,
                songs, playlist, confirm, StatsData.empty(), SettingsData.empty(), TransportContext.idle());
    }
}
