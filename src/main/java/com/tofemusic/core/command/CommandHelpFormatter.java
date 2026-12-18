package com.tofemusic.core.command;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Builds the help output from the registered specs. Only what the sender may
 * actually use is listed: permission and sender requirement are checked per
 * command and per subcommand.
 */
public final class CommandHelpFormatter {

    private CommandHelpFormatter() {
    }

    public static List<String> format(Collection<CommandSpec> specs, CommandSource source) {
        List<String> lines = new ArrayList<>();
        if (specs == null || source == null) {
            return lines;
        }
        specs.stream()
                .sorted(Comparator.comparing(CommandSpec::name))
                .forEach(spec -> {
                    if (!Permissions.has(source, spec.permission())
                            || !spec.senderRequirement().accepts(source)) {
                        return;
                    }
                    lines.add(spec.usage() + " - " + spec.description());
                    for (Subcommand subcommand : spec.subcommands()) {
                        if (!Permissions.has(source, subcommand.permission())) {
                            continue;
                        }
                        lines.add("  /" + spec.name() + " " + subcommand.name()
                                + " - " + subcommand.description());
                    }
                });
        return lines;
    }
}
