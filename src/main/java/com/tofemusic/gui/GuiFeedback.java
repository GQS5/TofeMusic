package com.tofemusic.gui;

import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.DefaultMusicResult;
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.individual.IndividualResult;

import java.util.Locale;

/**
 * Turns service results into the player-facing chat line. Every text comes
 * from {@code messages.yml} (the same keys the commands use), so GUI and
 * command feedback read the same and stay configurable. Pure: unit-testable.
 */
public final class GuiFeedback {

    private GuiFeedback() {
    }

    public static String individual(Messages messages, IndividualResult result) {
        return switch (result) {
            case IndividualResult.Playing(var song) -> messages.prefixed("individual.session.started", "song", song);
            case IndividualResult.Queued(var song, var position) -> messages.prefixed("individual.queue.added",
                    "song", song, "position", String.valueOf(position));
            case IndividualResult.Removed(var song, var position) -> messages.prefixed("individual.queue.removed",
                    "song", song, "position", String.valueOf(position));
            case IndividualResult.Cleared(var count) -> messages.prefixed("individual.queue.cleared",
                    "count", String.valueOf(count));
            case IndividualResult.Stopped() -> messages.prefixed("individual.session.stopped");
            case IndividualResult.Paused() -> messages.prefixed("individual.session.paused");
            case IndividualResult.Resumed() -> messages.prefixed("individual.session.resumed");
            case IndividualResult.Rejected(var reason, var detail) -> switch (reason) {
                // The command text points at /music session; the GUI explains in its own terms.
                case NO_SESSION -> messages.prefixed("gui.feedback.no-session");
                default -> messages.prefixed("individual.errors." + kebab(reason.name()), "value", detail);
            };
        };
    }

    public static String group(Messages messages, GroupResult result) {
        return switch (result) {
            case GroupResult.RegionSaved(var region) -> messages.prefixed("group.region.saved", "name", region.name());
            case GroupResult.RegionDeleted(var name) -> messages.prefixed("group.region.deleted", "name", name);
            case GroupResult.Started(var status) -> messages.prefixed("group.session.started", "name", status.region());
            case GroupResult.Stopped(var region) -> messages.prefixed("group.session.stopped", "name", region);
            case GroupResult.Advanced(var status) -> messages.prefixed("group.session.advanced",
                    "song", status.currentSong() == null ? "-" : status.currentSong());
            case GroupResult.Rejected(var reason, var detail) ->
                    messages.prefixed("group.errors." + kebab(reason.name()), "value", detail);
        };
    }

    public static String defaults(Messages messages, DefaultMusicResult result) {
        return switch (result) {
            case DefaultMusicResult.Applied(var assignment, var config) -> messages.prefixed(
                    "gui.admin.default.updated",
                    "global", assignment.global().orElse("-"),
                    "worlds", String.valueOf(assignment.worldPlaylists().size()),
                    "fade", String.format(Locale.ROOT, "%.1f", config.fadeSeconds()),
                    "repeat", NowPlayingView.repeatLabel(messages, config.repeat()));
            case DefaultMusicResult.TransitionRequested(var player, var state) ->
                    messages.prefixed("gui.admin.default.updated-plain");
            case DefaultMusicResult.Rejected(var reason, var detail) ->
                    messages.prefixed("group.default.errors." + kebab(reason.name()), "value", detail);
        };
    }

    static String kebab(String enumName) {
        return enumName.toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
