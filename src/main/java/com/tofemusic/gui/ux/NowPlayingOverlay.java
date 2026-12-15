package com.tofemusic.gui.ux;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NowPlayingOverlay implements PlaybackListener {

    private static final double FADE_IN_RATIO = 0.20;
    private static final double FADE_OUT_RATIO = 0.25;

    private final OverlayDisplay display;
    private final Messages messages;
    private final GradientAnimator gradient;
    private final long durationMillis;
    private final long fadeInMillis;
    private final long fadeOutMillis;
    private final MusicAPI musicApi;
    private final SettingsAPI settingsApi;
    private final Map<UUID, OverlaySession> sessions = new ConcurrentHashMap<>();

    public NowPlayingOverlay(OverlayDisplay display, Messages messages, GradientAnimator gradient,
                             long durationMillis) {
        this(display, messages, gradient, durationMillis, null, null);
    }

    public NowPlayingOverlay(OverlayDisplay display, Messages messages, GradientAnimator gradient,
                             long durationMillis, MusicAPI musicApi, SettingsAPI settingsApi) {
        this.display = display;
        this.messages = messages;
        this.gradient = gradient;
        this.durationMillis = Math.max(1, durationMillis);
        this.fadeInMillis = (long) (this.durationMillis * FADE_IN_RATIO);
        this.fadeOutMillis = (long) (this.durationMillis * FADE_OUT_RATIO);
        this.musicApi = musicApi;
        this.settingsApi = settingsApi;
    }

    @Override
    public void onStart(PlaybackSession session) {
        show(session);
    }

    @Override
    public void onLoop(PlaybackSession session) {
        show(session);
    }

    @Override
    public void onStop(PlaybackSession session) {
        hide(session);
    }

    @Override
    public void onPause(PlaybackSession session) {
        hide(session);
    }

    @Override
    public void onResume(PlaybackSession session) {
        show(session);
    }

    private void show(PlaybackSession session) {
        if (session == null || session.getPlayerId() == null || session.getSong() == null) {
            return;
        }
        UUID id = session.getPlayerId();
        OverlaySession state = sessions.computeIfAbsent(id,
                ignored -> new OverlaySession(durationMillis, fadeInMillis, fadeOutMillis));
        String artist = session.getSong().metadata() != null
                ? session.getSong().metadata().author() : null;
        state.show(session.getSong().id(), artist, System.currentTimeMillis());
    }

    private void hide(PlaybackSession session) {
        if (session == null || session.getPlayerId() == null) {
            return;
        }
        hideById(session.getPlayerId());
    }

    private void hideById(UUID id) {
        OverlaySession state = sessions.remove(id);
        if (state != null) {
            state.hide();
            display.clear(id);
        }
    }

    public void tick(long nowMillis) {
        for (UUID id : sessions.keySet()) {
            OverlaySession state = sessions.get(id);
            if (state == null) {
                continue;
            }
            if (settingsApi != null) {
                com.tofemusic.settings.PlayerSettings playerSettings = settingsApi.getSettings(id);
                if (playerSettings != null && (!playerSettings.overlayEnabled()
                        || playerSettings.overlayStyle() == com.tofemusic.settings.OverlayStyle.OFF)) {
                    hideById(id);
                    continue;
                }
            }
            if (state.isExpired(nowMillis)) {
                hideById(id);
            } else if (state.isActive()) {
                double alpha = state.alphaAt(nowMillis);
                if (alpha > 0.0) {
                    tickShow(id, state, nowMillis, alpha);
                }
            }
        }
    }

    private void tickShow(UUID playerId, OverlaySession state, long nowMillis, double alpha) {
        if (musicApi == null) {
            display.show(playerId, OverlayText.colorize(buildLine(playerId, state, Optional.empty()),
                    gradient, nowMillis, alpha), alpha);
            return;
        }
        musicApi.getSessionAsync(playerId).whenComplete((session, error) -> {
            if (error != null || sessions.get(playerId) != state) {
                return;
            }
            display.show(playerId, OverlayText.colorize(buildLine(playerId, state, session),
                    gradient, nowMillis, alpha), alpha);
        });
    }

    private String buildLine(UUID playerId, OverlaySession state, Optional<PlaybackSession> session) {
        StringBuilder sb = new StringBuilder();
        sb.append(state.songName());
        if (state.artist() != null && !state.artist().isBlank()) {
            sb.append(" \u00b7 ").append(state.artist());
        }
        if (settingsApi != null) {
            PlayerSettings settings = settingsApi.getSettings(playerId);
            sb.append("  ");
            sb.append(messages.plainFormat("gui.now-playing.volume", "vol", String.valueOf(settings.volume())));
            sb.append("  ");
            sb.append(messages.plainFormat("gui.now-playing.speed", "spd", formatSpeed(settings.playbackSpeed())));
        }
        if (session != null && session.isPresent() && session.get().getSong() != null) {
            double progress = session.get().getPositionTicks() / (double) session.get().getSong().lengthTicks();
            sb.append("  [").append(String.format("%.0f%%", progress * 100)).append("]");
        }
        return sb.toString();
    }

    private static String formatSpeed(double speed) {
        if (speed == 1.0) {
            return "\u00d71";
        }
        return "\u00d7" + (speed == (long) speed ? String.valueOf((long) speed) : String.valueOf(speed));
    }

    public boolean isActive(UUID playerId) {
        OverlaySession state = sessions.get(playerId);
        return state != null && state.isActive();
    }

    public int activeCount() {
        return sessions.size();
    }

    OverlaySession session(UUID playerId) {
        return sessions.get(playerId);
    }

    public void closeAll() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            hideById(id);
        }
    }
}
