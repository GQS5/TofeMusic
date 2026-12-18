package com.tofemusic.core.command;

import java.util.List;

/** One completion call: the command label, the arguments typed so far and who typed them. */
public record CompletionRequest(String label, List<String> arguments, CommandSource source) {

    public CompletionRequest {
        label = label == null ? "" : label.toLowerCase(java.util.Locale.ROOT);
        arguments = arguments == null ? List.of() : List.copyOf(arguments);
        if (source == null) {
            throw new IllegalArgumentException("A completion request needs a source");
        }
    }

    /** The argument being typed ("" when none). */
    public String current() {
        return arguments.isEmpty() ? "" : arguments.get(arguments.size() - 1);
    }

    /** 0-based index of the argument being typed. */
    public int index() {
        return Math.max(0, arguments.size() - 1);
    }

    /** The same request without the first argument (after a subcommand). */
    public CompletionRequest afterFirstArgument() {
        return arguments.size() <= 1
                ? new CompletionRequest(label, List.of(), source)
                : new CompletionRequest(label, arguments.subList(1, arguments.size()), source);
    }
}
