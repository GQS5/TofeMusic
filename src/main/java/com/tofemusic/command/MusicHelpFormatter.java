package com.tofemusic.command;

import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the {@code /music help} output from the {@link MusicSubcommand}
 * catalog. Pure so it can be unit-tested.
 */
public final class MusicHelpFormatter {

    private MusicHelpFormatter() {
    }

    public static List<String> help(Messages messages, String version) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("help.header", "version", version));
        lines.add(messages.format("help.subheader"));
        for (MusicSubcommand sub : MusicSubcommand.values()) {
            lines.add(messages.format("help.line",
                    "syntax", "/music " + sub.syntax(),
                    "description", messages.get(sub.descriptionKey()),
                    "permission", sub.permission() == null ? messages.get("help.no-permission") : sub.permission()));
        }
        lines.add(messages.format("help.footer"));
        return lines;
    }

    public static List<String> helpFor(Messages messages, String version, String command) {
        for (MusicSubcommand sub : MusicSubcommand.values()) {
            if (sub.sub().equalsIgnoreCase(command)) {
                List<String> lines = new ArrayList<>();
                lines.add(messages.format("help.header", "version", version));
                lines.add(messages.format("help.detail.description", "description", messages.get(sub.descriptionKey())));
                lines.add(messages.format("help.detail.syntax", "value", "/music " + sub.syntax()));
                lines.add(messages.format("help.detail.permission", "value", sub.permission()));
                return lines;
            }
        }
        return List.of(messages.format("help.no-such-command", "command", command));
    }
}
