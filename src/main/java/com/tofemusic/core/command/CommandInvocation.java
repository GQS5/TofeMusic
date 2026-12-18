package com.tofemusic.core.command;

import java.util.List;

/** One command call: its label, the raw arguments and who sent it. */
public record CommandInvocation(String label, List<String> arguments, CommandSource source) {

    public CommandInvocation {
        label = label == null ? "" : label.toLowerCase(java.util.Locale.ROOT);
        arguments = arguments == null ? List.of() : List.copyOf(arguments);
        if (source == null) {
            throw new IllegalArgumentException("A command invocation needs a source");
        }
    }

    public String argument(int index) {
        return index >= 0 && index < arguments.size() ? arguments.get(index) : "";
    }

    public int size() {
        return arguments.size();
    }
}
