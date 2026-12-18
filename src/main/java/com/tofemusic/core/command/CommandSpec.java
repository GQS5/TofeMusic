package com.tofemusic.core.command;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * One command a module contributes: identity, permission, sender rule,
 * optional subcommands, a handler and a completer. Built through
 * {@link #builder(String)} so future fields stay backwards compatible.
 */
public record CommandSpec(String name, String description, String usage, String permission,
                          SenderRequirement senderRequirement, List<Subcommand> subcommands,
                          Handler handler, CommandCompleter completer) {

    public CommandSpec {
        name = normalizeName(name);
        description = description == null ? "" : description.trim();
        usage = usage == null || usage.isBlank() ? "/" + name : usage.trim();
        permission = permission == null ? "" : permission.trim();
        senderRequirement = senderRequirement == null ? SenderRequirement.ANY : senderRequirement;
        subcommands = subcommands == null ? List.of() : List.copyOf(subcommands);
        Objects.requireNonNull(handler, "handler");
        completer = completer == null ? CommandCompleter.none() : completer;

        Set<String> seen = new HashSet<>();
        for (Subcommand subcommand : subcommands) {
            if (!seen.add(subcommand.name())) {
                throw new IllegalArgumentException("Duplicate subcommand '" + subcommand.name()
                        + "' in /" + name);
            }
        }
    }

    static String normalizeName(String name) {
        if (name == null || !name.toLowerCase(Locale.ROOT).matches("[a-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("Invalid command name '" + name
                    + "': use 1-32 characters of a-z, 0-9, '_' or '-'");
        }
        return name.toLowerCase(Locale.ROOT);
    }

    public static Builder builder(String name) {
        return new Builder(name);
    }

    public boolean requiresPermission() {
        return !permission.isBlank();
    }

    public Optional<Subcommand> subcommand(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        String needle = name.toLowerCase(Locale.ROOT);
        return subcommands.stream().filter(sub -> sub.name().equals(needle)).findFirst();
    }

    /** Who may run the command. */
    public enum SenderRequirement {

        ANY,
        PLAYER_ONLY,
        CONSOLE_ONLY;

        public boolean accepts(CommandSource source) {
            return switch (this) {
                case ANY -> true;
                case PLAYER_ONLY -> source.isPlayer();
                case CONSOLE_ONLY -> !source.isPlayer();
            };
        }
    }

    @FunctionalInterface
    public interface Handler {
        void execute(CommandInvocation invocation);
    }

    /** Fluent builder; the only way to construct a spec with many options. */
    public static final class Builder {

        private final String name;
        private String description = "";
        private String usage;
        private String permission = "";
        private SenderRequirement senderRequirement = SenderRequirement.ANY;
        private final List<Subcommand> subcommands = new ArrayList<>();
        private Handler handler = invocation -> {
        };
        private CommandCompleter completer = CommandCompleter.none();

        private Builder(String name) {
            this.name = name;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder usage(String usage) {
            this.usage = usage;
            return this;
        }

        public Builder permission(String permission) {
            this.permission = permission;
            return this;
        }

        public Builder sender(SenderRequirement senderRequirement) {
            this.senderRequirement = senderRequirement;
            return this;
        }

        public Builder playerOnly() {
            return sender(SenderRequirement.PLAYER_ONLY);
        }

        public Builder consoleOnly() {
            return sender(SenderRequirement.CONSOLE_ONLY);
        }

        public Builder subcommand(Subcommand subcommand) {
            this.subcommands.add(subcommand);
            return this;
        }

        public Builder handler(Handler handler) {
            this.handler = handler;
            return this;
        }

        public Builder completer(CommandCompleter completer) {
            this.completer = completer;
            return this;
        }

        public CommandSpec build() {
            return new CommandSpec(name, description, usage, permission, senderRequirement,
                    subcommands, handler, completer);
        }
    }
}
