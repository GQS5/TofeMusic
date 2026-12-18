package com.tofemusic.gui.ux;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.settings.PlayerSettings;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent action bar shown to every listener for the whole song. It
 * listens to the playback lifecycle ({@link PlaybackListener}) and owns a
 * single shared repeating task that refreshes all active sessions once per
 * second (every 20 ticks) — not every tick — to minimize overhead. The bar
 * stays visible across pause (its content freezes) and is torn down only when
 * a session actually ends (stop, finish, or the player leaves). If the bar is
 * disabled via per-player settings, the listener is not registered and the
 * bar never appears.
 *
 * <p>Threading (Paper and Folia): lifecycle callbacks and the ticker run on
 * the scheduler while session snapshots and the actual {@code sendActionBar}
 * go through {@link ActionBarDisplay}, which dispatches to the player's
 * owning thread, so players are never touched off-thread.
 *
 * <p>One updater is shared for every active session; there is never a task
 * per player. The ticker is started when the first session becomes active and
 * stopped as soon as the last one ends, so no scheduled task or reference is
 * ever leaked after playback stops.
 */
public final class PersistentActionBar implements PlaybackListener {

    /** Refresh cadence: once per second. */
    static final long REFRESH_TICKS = 20;

    private final MusicAPI musicApi;
    private final ActionBarDisplay display;
    private final SettingsAPI settingsApi;
    private final GuiTicker ticker;
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    public PersistentActionBar(PlatformScheduler platform, MusicAPI musicApi, ActionBarDisplay display) {
        this(platform, musicApi, display, new SettingsAPI() {
            @Override
            public com.tofemusic.settings.PlayerSettings getSettings(UUID playerId) {
                return com.tofemusic.settings.PlayerSettings.defaults();
            }

            @Override
            public com.tofemusic.settings.PlayerSettings getSnapshot(UUID playerId) {
                return getSettings(playerId);
            }

            @Override
            public com.tofemusic.settings.PlayerSettings next(UUID playerId, com.tofemusic.settings.SettingKey key) {
                return getSettings(playerId);
            }

            @Override
            public com.tofemusic.settings.PlayerSettings previous(UUID playerId, com.tofemusic.settings.SettingKey key) {
                return getSettings(playerId);
            }

            @Override
            public com.tofemusic.settings.PlayerSettings update(UUID playerId,
                    java.util.function.UnaryOperator<com.tofemusic.settings.PlayerSettings> change) {
                return change.apply(getSettings(playerId));
            }
        });
    }

    public PersistentActionBar(PlatformScheduler platform, MusicAPI musicApi, ActionBarDisplay display, SettingsAPI settingsApi) {
        this.musicApi = musicApi;
        this.display = display;
        this.settingsApi = settingsApi;
        this.ticker = new GuiTicker(platform, this::refresh, REFRESH_TICKS);
    }

    @Override
    public void onStart(PlaybackSession session) {
        if (session == null || session.getPlayerId() == null) {
            return;
        }
        UUID playerId = session.getPlayerId();
        if (!isBarEnabledForPlayer(playerId)) {
            return;
        }
        active.add(playerId);
        ticker.start();
    }

    @Override
    public void onResume(PlaybackSession session) {
        onStart(session);
    }

    @Override
    public void onPause(PlaybackSession session) {
        // Keep the bar visible (frozen) during a pause so it reads as "the song
        // is here, just paused" rather than disappearing. It is only torn down
        // when playback actually stops via onStop/onFinish/logout.
    }

    @Override
    public void onStop(PlaybackSession session) {
        logout(session);
    }

    @Override
    public void onFinish(PlaybackSession session) {
        logout(session);
    }

    private boolean isBarEnabledForPlayer(UUID playerId) {
        if (playerId == null) return false;
        PlayerSettings settings = settingsApi.getSettings(playerId);
        return settings != null && settings.actionBarEnabled();
    }

    private void logout(PlaybackSession session) {
        if (session == null || session.getPlayerId() == null) {
            return;
        }
        UUID id = session.getPlayerId();
        active.remove(id);
        display.clear(id);
        if (active.isEmpty()) {
            ticker.stop();
        }
    }

    void refresh() {
        for (UUID playerId : active) {
            musicApi.getSessionAsync(playerId).whenComplete((session, error) -> {
                if (error != null || !active.contains(playerId)) {
                    return;
                }
                if (!isBarEnabledForPlayer(playerId)) {
                    active.remove(playerId);
                    display.clear(playerId);
                    if (active.isEmpty()) {
                        ticker.stop();
                    }
                    return;
                }
                session.ifPresent(s -> {
                    RepeatMode repeat = musicApi.getRepeat(playerId);
                    display.show(playerId, ActionBarText.render(s, repeat));
                });
            });
        }
    }

    boolean isActive(UUID playerId) {
        return active.contains(playerId);
    }

    int activeSessionCount() {
        return active.size();
    }

    /** Stops the ticker and clears every player; safe to call from shutdown. */
    public void closeAll() {
        ticker.stop();
        for (UUID playerId : active) {
            display.clear(playerId);
        }
        active.clear();
    }
}
