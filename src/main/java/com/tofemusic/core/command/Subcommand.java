package com.tofemusic.core.command;

import java.util.Objects;

/**
 * One named branch of a command ({@code /radio play}). It has its own
 * permission, handler and completer; the registry routes the first argument to
 * it.
 */
public record Subcommand(String name, String description, String permission,
                         CommandSpec.Handler handler, CommandCompleter completer) {

    public Subcommand {
        name = CommandSpec.normalizeName(name);
        description = description == null ? "" : description.trim();
        permission = permission == null ? "" : permission.trim();
        Objects.requireNonNull(handler, "handler");
        completer = completer == null ? CommandCompleter.none() : completer;
    }

    public static Subcommand of(String name, String description, CommandSpec.Handler handler) {
        return new Subcommand(name, description, "", handler, CommandCompleter.none());
    }
}
