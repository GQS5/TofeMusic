package com.tofemusic.core.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSpecTest {

    @Test
    void builderFillsSensibleDefaults() {
        CommandSpec spec = CommandSpec.builder("radio").build();

        assertEquals("radio", spec.name());
        assertEquals("", spec.description());
        assertEquals("/radio", spec.usage());
        assertEquals("", spec.permission());
        assertFalse(spec.requiresPermission());
        assertEquals(CommandSpec.SenderRequirement.ANY, spec.senderRequirement());
        assertTrue(spec.subcommands().isEmpty());
    }

    @Test
    void invalidNamesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> CommandSpec.builder("bad name").build());
        assertThrows(IllegalArgumentException.class, () -> CommandSpec.builder("").build());
        assertThrows(IllegalArgumentException.class, () -> CommandSpec.builder("a".repeat(33)).build());
    }

    @Test
    void duplicateSubcommandsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> CommandSpec.builder("radio")
                .subcommand(Subcommand.of("play", "Play", invocation -> {
                }))
                .subcommand(Subcommand.of("play", "Play again", invocation -> {
                }))
                .build());
    }

    @Test
    void subcommandLookupIsCaseInsensitive() {
        CommandSpec spec = CommandSpec.builder("radio")
                .subcommand(Subcommand.of("play", "Play", invocation -> {
                }))
                .build();
        assertTrue(spec.subcommand("PLAY").isPresent());
        assertTrue(spec.subcommand("stop").isEmpty());
        assertTrue(spec.subcommand("").isEmpty());
    }

    @Test
    void senderRequirementsAcceptTheRightSources() {
        CommandSource player = new TestSource("player", true, List.of());
        CommandSource console = new TestSource("console", false, List.of());

        assertTrue(CommandSpec.SenderRequirement.ANY.accepts(player));
        assertTrue(CommandSpec.SenderRequirement.ANY.accepts(console));
        assertTrue(CommandSpec.SenderRequirement.PLAYER_ONLY.accepts(player));
        assertFalse(CommandSpec.SenderRequirement.PLAYER_ONLY.accepts(console));
        assertTrue(CommandSpec.SenderRequirement.CONSOLE_ONLY.accepts(console));
        assertFalse(CommandSpec.SenderRequirement.CONSOLE_ONLY.accepts(player));
    }

    @Test
    void subcommandDefaultsItsPermissionAndCompleter() {
        Subcommand sub = Subcommand.of("play", "Play", invocation -> {
        });
        assertEquals("", sub.permission());
        assertEquals(List.of(), sub.completer().complete(
                new CompletionRequest("radio", List.of("p"), new TestSource("p", true, List.of()))));
    }

    private record TestSource(String name, boolean player, List<String> messages) implements CommandSource {
        @Override
        public boolean hasPermission(String permission) {
            return false;
        }

        @Override
        public void sendMessage(String message) {
        }

        @Override
        public boolean isPlayer() {
            return player;
        }
    }
}
