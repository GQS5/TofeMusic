package com.tofemusic.core.command;

import java.util.Collection;
import java.util.List;

/**
 * Produces tab suggestions for one command (or subcommand). Completers are
 * pure suggestion providers: they must never execute the command or perform
 * expensive synchronous work, and the registry filters their output by the
 * current prefix.
 */
@FunctionalInterface
public interface CommandCompleter {

    List<String> complete(CompletionRequest request);

    static CommandCompleter none() {
        return request -> List.of();
    }

    static CommandCompleter options(String... options) {
        return options(List.of(options));
    }

    static CommandCompleter options(Collection<String> options) {
        List<String> candidates = List.copyOf(options);
        return request -> candidates;
    }
}
