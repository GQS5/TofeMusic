package com.tofemusic.gui.menu;

import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, headless builder for the permanent player bar. The bar shows exactly
 * four controls, centred in the bottom row: repeat, previous, now playing and
 * next. Everything else (status text, shuffle, favorites, close) was removed
 * because it duplicated the player screen or the song rows.
 */
public final class TransportBar {

    private TransportBar() {
    }

    public static BarLayout build(Messages messages, TransportContext ctx) {
        List<MenuSlot> slots = new ArrayList<>(4);
        boolean controllable = ctx.controllable();
        String repeatLore = !controllable ? "gui.bar.managed-lore"
                : ctx.repeatOn() ? "gui.bar.repeat-on-lore" : "gui.bar.repeat-off-lore";

        // Repeat always carries an action: a managed (Group mode) bar explains
        // why it is disabled instead of silently doing nothing.
        slots.add(MenuSlot.of(Slots.BAR_REPEAT,
                new MenuItem(Icon.of(IconRegistry.REPEAT),
                        messages.format(ctx.repeatOn() ? "gui.bar.repeat-on" : "gui.bar.repeat-off"),
                        List.of(messages.format(repeatLore))),
                controllable ? new MenuAction.Repeat() : new MenuAction.Inform("gui.feedback.group-managed")));
        boolean canPrevious = controllable && ctx.canPrevious();
        boolean canNext = controllable && ctx.canNext();

        slots.add(MenuSlot.of(Slots.BAR_PREV,
                canPrevious
                        ? new MenuItem(Icon.of(IconRegistry.PREV), messages.format("gui.bar.prev"),
                                List.of(messages.format("gui.bar.prev-lore")))
                        : disabled(messages, IconRegistry.PREV, "gui.bar.prev-disabled", controllable),
                canPrevious ? new MenuAction.PreviousTrack() : null));

        slots.add(MenuSlot.of(Slots.BAR_NOW_PLAYING, nowPlayingItem(messages, ctx),
                new MenuAction.Open("now-playing")));

        slots.add(MenuSlot.of(Slots.BAR_NEXT,
                canNext
                        ? new MenuItem(Icon.of(IconRegistry.NEXT), messages.format("gui.bar.next"),
                                List.of(messages.format("gui.bar.next-lore")))
                        : disabled(messages, IconRegistry.NEXT, "gui.bar.next-disabled", controllable),
                canNext ? new MenuAction.NextTrack() : null));

        return new BarLayout(slots);
    }

    private static MenuItem nowPlayingItem(Messages messages, TransportContext ctx) {
        if (!ctx.hasActiveSession() || ctx.currentSongId() == null) {
            return new MenuItem(Icon.of(IconRegistry.NOW_PLAYING),
                    messages.format("gui.bar.now-playing.idle"),
                    List.of(messages.format("gui.bar.now-playing.idle-lore")));
        }
        List<String> lore = new ArrayList<>();
        if (ctx.currentArtist() != null && !ctx.currentArtist().isBlank()) {
            lore.add(messages.format("gui.bar.now-playing.artist", "artist", ctx.currentArtist()));
        }
        if (ctx.lengthSeconds() > 0) {
            lore.add(messages.format("gui.bar.now-playing.progress",
                    "position", formatSeconds(ctx.positionSeconds()),
                    "length", formatSeconds(ctx.lengthSeconds())));
        }
        lore.add(messages.format("gui.bar.now-playing.hint"));
        String name = messages.format("gui.bar.now-playing.active",
                "song", ctx.currentSongId(), "marker", messages.format(ctx.isPaused()
                        ? "gui.bar.now-playing.paused-marker"
                        : "gui.bar.now-playing.playing-marker"));
        return new MenuItem(Icon.of(IconRegistry.NOW_PLAYING), name, lore);
    }

    private static MenuItem disabled(Messages messages, String iconKey, String reasonKey,
                                     boolean controllable) {
        return new MenuItem(Icon.of(iconKey), messages.format(reasonKey),
                List.of(messages.format(controllable ? "gui.bar.disabled-lore" : "gui.bar.managed-lore")));
    }

    /** {@code 90} -> {@code "1:30"}; {@code 7} -> {@code "0:07"}. */
    private static String formatSeconds(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        long minutes = total / 60;
        long remaining = total % 60;
        return minutes + ":" + (remaining < 10 ? "0" : "") + remaining;
    }
}
