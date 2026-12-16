package com.tofemusic.gui.menu;

import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaylistRepeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure, headless builder for the permanent player bar (slots 45-53). The single
 * place that encodes the transport state machine: active playlist session vs
 * direct session vs idle. Unit-testable without Bukkit.
 */
public final class TransportBar {

    private TransportBar() {
    }

    public static BarLayout build(Messages messages, TransportContext ctx) {
        boolean playing = ctx.isPlaying();

        List<MenuSlot> slots = new ArrayList<>(9);
        slots.add(MenuSlot.of(Slots.BAR_CLOSE,
                new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.bar.close"),
                        List.of(messages.format("gui.bar.close.lore"))),
                new MenuAction.Close()));

        String repeatMode = ctx.playlistActive()
                ? repeatName(messages, ctx.playlistRepeat())
                : repeatName(messages, ctx.sessionRepeat());
        slots.add(MenuSlot.of(Slots.BAR_REPEAT,
                new MenuItem(Icon.of(IconRegistry.REPEAT),
                        messages.format("gui.bar.repeat", "mode", repeatMode),
                        List.of(messages.format("gui.bar.repeat.lore"))),
                new MenuAction.Repeat()));

        slots.add(MenuSlot.of(Slots.BAR_PREV,
                ctx.playlistActive()
                        ? new MenuItem(Icon.of(IconRegistry.PREV), messages.format("gui.bar.prev"),
                                List.of(messages.format("gui.bar.prev.lore")))
                        : disabled(messages, IconRegistry.PREV, "gui.bar.prev.disabled"),
                ctx.playlistActive() ? new MenuAction.PreviousTrack() : null));

        MenuItem playPause = playing
                ? new MenuItem(Icon.of(IconRegistry.PAUSE), messages.format("gui.bar.pause"),
                        List.of(messages.format("gui.bar.pause.lore")))
                : new MenuItem(Icon.of(IconRegistry.PLAY), messages.format("gui.bar.play"),
                        List.of(messages.format("gui.bar.play.lore")));
        slots.add(MenuSlot.of(Slots.BAR_PLAY, playPause, new MenuAction.PlayPause()));

        slots.add(MenuSlot.of(Slots.BAR_NEXT,
                ctx.playlistActive()
                        ? new MenuItem(Icon.of(IconRegistry.NEXT), messages.format("gui.bar.next"),
                                List.of(messages.format("gui.bar.next.lore")))
                        : disabled(messages, IconRegistry.NEXT, "gui.bar.next.disabled"),
                ctx.playlistActive() ? new MenuAction.NextTrack() : null));

        slots.add(MenuSlot.of(Slots.BAR_FAVORITE,
                ctx.hasActiveSession()
                        ? new MenuItem(Icon.of(IconRegistry.FAVORITE),
                                ctx.currentSongFavorite()
                                        ? messages.format("gui.bar.favorite.on")
                                        : messages.format("gui.bar.favorite"),
                                List.of(messages.format("gui.bar.favorite.lore")))
                        : disabled(messages, IconRegistry.FAVORITE, "gui.bar.favorite.disabled"),
                ctx.hasActiveSession() ? new MenuAction.FavoriteCurrent() : null));

        slots.add(MenuSlot.of(Slots.BAR_SHUFFLE,
                new MenuItem(Icon.of(IconRegistry.SHUFFLE),
                        messages.format(ctx.playlistActive() ? "gui.bar.shuffle.playlist" : "gui.bar.shuffle.random"),
                        List.of(messages.format("gui.bar.shuffle.lore"))),
                new MenuAction.Shuffle()));

        slots.add(MenuSlot.of(Slots.BAR_NOW_PLAYING,
                new MenuItem(Icon.of(IconRegistry.NOW_PLAYING),
                        messages.format("gui.bar.now-playing"),
                        List.of(messages.format("gui.bar.now-playing.lore"))),
                new MenuAction.Open("now-playing")));

        slots.add(MenuSlot.of(Slots.BAR_STATUS, statusItem(messages, ctx)));
        return new BarLayout(slots);
    }

    private static MenuItem disabled(Messages messages, String iconKey, String reasonKey) {
        return new MenuItem(Icon.of(iconKey), messages.format(reasonKey),
                List.of(messages.format("gui.bar.disabled.lore")));
    }

    private static MenuItem statusItem(Messages messages, TransportContext ctx) {
        List<String> lore = new ArrayList<>();
        if (ctx.hasActiveSession() && ctx.currentSongId() != null) {
            String marker = ctx.isPaused()
                    ? messages.format("gui.bar.status.paused-marker")
                    : messages.format("gui.bar.status.playing-marker");
            lore.add(messages.format("gui.bar.status", "marker", marker, "song", ctx.currentSongId()));
            if (ctx.lengthSeconds() > 0) {
                lore.add(messages.format("gui.bar.status.progress",
                        "position", formatSeconds(ctx.positionSeconds()),
                        "length", formatSeconds(ctx.lengthSeconds())));
            }
        } else {
            lore.add(messages.format("gui.bar.status.idle"));
        }
        return new MenuItem(Icon.of(IconRegistry.STATUS), messages.format("gui.bar.status.title"), lore);
    }

    /** {@code 90} -> {@code "1:30"}; {@code 7} -> {@code "0:07"}. */
    private static String formatSeconds(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        long minutes = total / 60;
        long remaining = total % 60;
        return minutes + ":" + (remaining < 10 ? "0" : "") + remaining;
    }

    private static String repeatName(Messages messages, PlaylistRepeat repeat) {
        String mode = repeat == null ? "none" : repeat.name().toLowerCase(Locale.ROOT);
        return messages.format("gui.bar.repeat.mode." + mode);
    }

    private static String repeatName(Messages messages, com.tofemusic.model.RepeatMode repeat) {
        String mode = repeat == null ? "none" : repeat.name().toLowerCase(Locale.ROOT);
        return messages.format("gui.bar.repeat.mode." + mode);
    }
}
