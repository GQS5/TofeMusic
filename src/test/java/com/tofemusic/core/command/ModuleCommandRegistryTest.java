package com.tofemusic.core.command;

import com.tofemusic.core.module.ModuleId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleCommandRegistryTest {

    private final ModuleId individual = ModuleId.core("individual");
    private final ModuleId group = ModuleId.core("group");
    private final List<Throwable> reported = new ArrayList<>();
    private final ModuleCommandRegistry registry = new ModuleCommandRegistry(reported::add);

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static final class Source implements CommandSource {
        private final String name;
        private final boolean player;
        private final Set<String> permissions;
        private final List<String> messages = new ArrayList<>();

        private Source(String name, boolean player, String... permissions) {
            this.name = name;
            this.player = player;
            this.permissions = Set.of(permissions);
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean hasPermission(String permission) {
            return permissions.contains(permission);
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }

        @Override
        public boolean isPlayer() {
            return player;
        }
    }

    private static CommandSpec radioSpec(List<String> ran) {
        return CommandSpec.builder("radio")
                .description("Open the radio")
                .permission("myteam.radio")
                .handler(invocation -> ran.add("main:" + String.join(",", invocation.arguments())))
                .subcommand(new Subcommand("play", "Play a station", "myteam.radio.play",
                        invocation -> ran.add("play:" + String.join(",", invocation.arguments())),
                        CommandCompleter.options("jazz", "rock")))
                .subcommand(new Subcommand("stop", "Stop the radio", "myteam.radio.stop",
                        invocation -> ran.add("stop"), CommandCompleter.none()))
                .build();
    }

    private static CommandInvocation invocation(String label, Source source, String... args) {
        return new CommandInvocation(label, List.of(args), source);
    }

    private static final class RecordingBackend implements CommandBackend {
        private final List<List<String>> snapshots = new ArrayList<>();

        @Override
        public void sync(List<CommandSpec> commands) {
            snapshots.add(commands.stream().map(CommandSpec::name).toList());
        }

        private List<String> last() {
            return snapshots.isEmpty() ? List.of() : snapshots.get(snapshots.size() - 1);
        }
    }

    // ------------------------------------------------------------------
    // Registration and ownership
    // ------------------------------------------------------------------

    @Test
    void commandsAreOwnedAndFindable() {
        registry.register(individual, radioSpec(new ArrayList<>()));

        assertTrue(registry.find("radio").isPresent());
        assertEquals(1, registry.commandsOf(individual).size());
        assertTrue(registry.commandsOf(group).isEmpty());
        assertEquals(1, registry.all().size());
        assertEquals(1, registry.size());
    }

    @Test
    void duplicateCommandNamesAreRejectedWithOwnerAndPath() {
        registry.register(individual, radioSpec(new ArrayList<>()));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.register(group, radioSpec(new ArrayList<>())));

        assertTrue(error.getMessage().contains("radio"), error.getMessage());
        assertTrue(error.getMessage().contains(individual.key()), error.getMessage());
        assertTrue(error.getMessage().contains(group.key()), error.getMessage());
    }

    @Test
    void reservedCoreNamesAreRejected() {
        for (String reserved : CommandRegistry.RESERVED) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> registry.register(individual, CommandSpec.builder(reserved).build()));
            assertTrue(error.getMessage().contains("reserved"), error.getMessage());
        }
    }

    @Test
    void unregisterAllRemovesOnlyThatModulesCommands() {
        registry.register(individual, CommandSpec.builder("individual").build());
        registry.register(group, CommandSpec.builder("group").build());

        registry.unregisterAll(individual);

        assertTrue(registry.find("individual").isEmpty());
        assertTrue(registry.find("group").isPresent(), "another module's command is untouched");
        assertEquals(1, registry.all().size());
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    @Test
    void dispatchRunsTheHandlerWithArguments() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));

        DispatchResult result = registry.dispatch(invocation("radio", new Source("p", true,
                "myteam.radio"), "open"));

        assertEquals(DispatchResult.EXECUTED, result);
        assertEquals(List.of("main:open"), ran);
    }

    @Test
    void dispatchRejectsUnknownCommands() {
        assertEquals(DispatchResult.UNKNOWN,
                registry.dispatch(invocation("nope", new Source("p", true))));
    }

    @Test
    void dispatchRejectsMissingPermission() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));

        assertEquals(DispatchResult.NO_PERMISSION,
                registry.dispatch(invocation("radio", new Source("p", true))));
        assertTrue(ran.isEmpty());
    }

    @Test
    void adminPermissionImpliesEverything() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));

        assertEquals(DispatchResult.EXECUTED,
                registry.dispatch(invocation("radio", new Source("admin", true,
                        Permissions.ADMIN))));
        assertEquals(List.of("main:"), ran);
    }

    @Test
    void dispatchRejectsTheWrongSender() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, CommandSpec.builder("radio")
                .playerOnly()
                .handler(invocation -> ran.add("ran"))
                .build());

        assertEquals(DispatchResult.WRONG_SENDER,
                registry.dispatch(invocation("radio", new Source("console", false))));
        assertTrue(ran.isEmpty());
        assertEquals(DispatchResult.EXECUTED,
                registry.dispatch(invocation("radio", new Source("player", true))));
    }

    @Test
    void dispatchRoutesSubcommands() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));

        DispatchResult result = registry.dispatch(invocation("radio", new Source("p", true,
                "myteam.radio", "myteam.radio.play"), "play", "jazz"));

        assertEquals(DispatchResult.EXECUTED, result);
        assertEquals(List.of("play:jazz"), ran, "the subcommand handler runs, not the main one");
    }

    @Test
    void subcommandPermissionsAreEnforced() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));

        DispatchResult result = registry.dispatch(invocation("radio", new Source("p", true,
                "myteam.radio"), "play"));

        assertEquals(DispatchResult.NO_PERMISSION, result);
        assertTrue(ran.isEmpty());
    }

    @Test
    void handlerFailuresAreReportedNotThrown() {
        registry.register(individual, CommandSpec.builder("radio")
                .handler(invocation -> {
                    throw new IllegalStateException("boom");
                })
                .build());

        DispatchResult result = registry.dispatch(invocation("radio", new Source("p", true)));

        assertEquals(DispatchResult.FAILED, result);
        assertEquals(1, reported.size());
        assertEquals("boom", reported.get(0).getMessage());
    }

    // ------------------------------------------------------------------
    // Completion
    // ------------------------------------------------------------------

    private static CompletionRequest completion(Source source, String... args) {
        return new CompletionRequest("radio", List.of(args), source);
    }

    @Test
    void completionSuggestsSubcommandsForTheFirstArgument() {
        registry.register(individual, radioSpec(new ArrayList<>()));
        Source source = new Source("p", true, "myteam.radio", "myteam.radio.play");

        assertEquals(List.of("play"), registry.complete(completion(source, "")),
                "only subcommands the sender may use are suggested");
        assertEquals(List.of("play"), registry.complete(completion(source, "pl")),
                "partial arguments filter case-insensitively");
    }

    @Test
    void completionUsesTheSubcommandCompleter() {
        registry.register(individual, radioSpec(new ArrayList<>()));
        Source source = new Source("p", true, "myteam.radio", "myteam.radio.play");

        assertEquals(List.of("jazz"), registry.complete(completion(source, "play", "j")));
    }

    @Test
    void completionFallsBackToTheMainCompleter() {
        registry.register(individual, CommandSpec.builder("radio")
                .completer(CommandCompleter.options("alpha", "beta"))
                .build());
        Source source = new Source("p", true);

        assertEquals(List.of("alpha", "beta"), registry.complete(completion(source, "")));
        assertEquals(List.of("beta"), registry.complete(completion(source, "be")));
    }

    @Test
    void completionIsEmptyForUnknownOrUnauthorizedCommands() {
        registry.register(individual, radioSpec(new ArrayList<>()));
        assertEquals(List.of(), registry.complete(new CompletionRequest("nope", List.of(""), new Source("p", true))));
        assertEquals(List.of(), registry.complete(completion(new Source("p", true), "")),
                "no permission, no suggestions");
    }

    @Test
    void completionNeverExecutesTheCommand() {
        List<String> ran = new ArrayList<>();
        registry.register(individual, radioSpec(ran));
        Source source = new Source("p", true, "myteam.radio", "myteam.radio.play");

        registry.complete(completion(source, "play", ""));

        assertTrue(ran.isEmpty(), "completion only suggests");
    }

    @Test
    void completionSurvivesABrokenCompleter() {
        registry.register(individual, CommandSpec.builder("radio")
                .completer(request -> {
                    throw new IllegalStateException("broken");
                })
                .build());

        assertEquals(List.of(), registry.complete(completion(new Source("p", true), "")));
    }

    @Test
    void completionHandlesInvalidArgumentsSafely() {
        registry.register(individual, radioSpec(new ArrayList<>()));
        Source source = new Source("p", true, "myteam.radio", "myteam.radio.play");

        assertEquals(List.of(), registry.complete(completion(source, "play", "jazz", "x", "y")),
                "an unknown deep argument gets no suggestions and no exception");
    }

    @Test
    void completionIsCappedAndDeduplicated() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            many.add("option-" + i);
        }
        registry.register(individual, CommandSpec.builder("radio")
                .completer(CommandCompleter.options(many))
                .build());

        List<String> suggestions = registry.complete(completion(new Source("p", true), ""));

        assertEquals(50, suggestions.size(), "the client never gets an unbounded list");
        assertEquals(new LinkedHashSet<>(suggestions).size(), suggestions.size(), "no duplicates");
    }

    // ------------------------------------------------------------------
    // Help
    // ------------------------------------------------------------------

    @Test
    void helpListsOnlyUsableCommands() {
        registry.register(individual, radioSpec(new ArrayList<>()));
        registry.register(group, CommandSpec.builder("groupradio")
                .permission("myteam.groupradio").build());

        List<String> lines = registry.help(new Source("p", true, "myteam.radio", "myteam.radio.play"));

        assertTrue(lines.stream().anyMatch(line -> line.contains("/radio")), lines.toString());
        assertTrue(lines.stream().anyMatch(line -> line.contains("play")), "allowed subcommands listed");
        assertTrue(lines.stream().noneMatch(line -> line.contains("stop")), "forbidden subcommands hidden");
        assertTrue(lines.stream().noneMatch(line -> line.contains("groupradio")),
                "commands the sender cannot use are hidden");
    }

    @Test
    void helpRespectsTheSenderRequirement() {
        registry.register(individual, CommandSpec.builder("radio").playerOnly().build());

        assertTrue(registry.help(new Source("console", false)).isEmpty());
        assertEquals(1, registry.help(new Source("player", true)).size());
    }

    // ------------------------------------------------------------------
    // Backend synchronization
    // ------------------------------------------------------------------

    @Test
    void backendReceivesEveryChange() {
        RecordingBackend backend = new RecordingBackend();
        registry.bind(backend);
        assertEquals(List.of(), backend.last());

        registry.register(individual, CommandSpec.builder("radio").build());
        assertEquals(List.of("radio"), backend.last());

        registry.register(group, CommandSpec.builder("group").build());
        assertEquals(List.of("radio", "group"), backend.last());

        registry.unregisterAll(individual);
        assertEquals(List.of("group"), backend.last());
    }

    @Test
    void bindingAfterRegistrationsImmediatelySyncs() {
        registry.register(individual, CommandSpec.builder("radio").build());
        RecordingBackend backend = new RecordingBackend();

        registry.bind(backend);

        assertEquals(List.of("radio"), backend.last());
    }

    @Test
    void reloadingAModuleNeverDuplicatesCommands() {
        RecordingBackend backend = new RecordingBackend();
        registry.bind(backend);
        for (int i = 0; i < 5; i++) {
            registry.register(individual, CommandSpec.builder("radio").build());
            registry.unregisterAll(individual);
        }
        registry.register(individual, CommandSpec.builder("radio").build());

        assertEquals(List.of("radio"), backend.last());
        assertEquals(1, registry.all().size());
    }

    @Test
    void backendFailuresAreReported() {
        registry.bind(commands -> {
            throw new IllegalStateException("backend down");
        });
        reported.clear();

        registry.register(individual, CommandSpec.builder("radio").build());

        assertEquals(1, reported.size());
        assertEquals("backend down", reported.get(0).getMessage());
        assertFalse(registry.all().isEmpty(), "the registry keeps the command even if the mirror fails");
    }

    // ------------------------------------------------------------------
    // Branches under a core-owned root
    // ------------------------------------------------------------------

    @Test
    void branchesExtendACoreOwnedRoot() {
        registry.registerBranch(individual, "music", Subcommand.of("session", "Session", invocation -> {
        }));

        assertEquals(List.of("session"), registry.branchesOf("music").stream()
                .map(Subcommand::name).toList());
        assertTrue(registry.branch("music", "session").isPresent());
        assertTrue(registry.branch("MUSIC", "SESSION").isPresent(), "roots and names are case-insensitive");
        assertTrue(registry.branch("music", "nope").isEmpty());
        assertEquals(1, registry.branchCount());
        assertTrue(registry.branchesOf("musicdev").isEmpty());
    }

    @Test
    void onlyCoreOwnedRootsAcceptBranches() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.registerBranch(individual, "myroot", Subcommand.of("x", "x", invocation -> {
                })));
        assertTrue(error.getMessage().contains("core-owned"), error.getMessage());
        assertThrows(IllegalStateException.class,
                () -> registry.registerBranch(individual, "musicdev", Subcommand.of("x", "x", invocation -> {
                })));
    }

    @Test
    void duplicateBranchesReportBothOwnersAndThePath() {
        registry.registerBranch(individual, "music", Subcommand.of("session", "Session", invocation -> {
        }));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.registerBranch(group, "music", Subcommand.of("session", "Session", invocation -> {
                })));

        assertTrue(error.getMessage().contains("session"), error.getMessage());
        assertTrue(error.getMessage().contains(individual.key()), error.getMessage());
        assertTrue(error.getMessage().contains(group.key()), error.getMessage());
    }

    @Test
    void dispatchBranchRoutesArgumentsToTheBranch() {
        List<String> ran = new ArrayList<>();
        registry.registerBranch(individual, "music", new Subcommand("session", "Session", "my.session",
                invocation -> ran.add(String.join(",", invocation.arguments())),
                CommandCompleter.options("play")));
        Source permitted = new Source("p", true, "my.session");

        assertEquals(DispatchResult.EXECUTED, registry.dispatchBranch(new CommandInvocation(
                "music", List.of("session", "play", "song"), permitted)));
        assertEquals(List.of("play,song"), ran, "the branch sees its own arguments only");

        assertEquals(DispatchResult.NO_PERMISSION, registry.dispatchBranch(new CommandInvocation(
                "music", List.of("session"), new Source("p", true))));
        assertEquals(DispatchResult.UNKNOWN, registry.dispatchBranch(new CommandInvocation(
                "music", List.of("nope"), permitted)));
        assertEquals(DispatchResult.UNKNOWN, registry.dispatchBranch(new CommandInvocation(
                "music", List.of(), permitted)), "no branch token, nothing to route");
    }

    @Test
    void branchCompletionHandlesNestedArguments() {
        registry.registerBranch(individual, "music", new Subcommand("session", "Session", "my.session",
                invocation -> {
                }, CommandCompleter.options("play", "status")));
        Source source = new Source("p", true, "my.session");

        assertEquals(List.of("session"), registry.completeBranch(
                new CompletionRequest("music", List.of(""), source)));
        assertEquals(List.of("play"), registry.completeBranch(
                new CompletionRequest("music", List.of("session", "pl"), source)));
        assertEquals(List.of(), registry.completeBranch(
                new CompletionRequest("music", List.of("nope", ""), source)));
        assertEquals(List.of(), registry.completeBranch(
                new CompletionRequest("music", List.of(""), new Source("p", true))),
                "branches without permission are not suggested");
    }

    @Test
    void unregisterAllRemovesBranchesToo() {
        registry.registerBranch(individual, "music", Subcommand.of("a", "a", invocation -> {
        }));
        registry.registerBranch(group, "music", Subcommand.of("b", "b", invocation -> {
        }));

        registry.unregisterAll(individual);

        assertEquals(List.of("b"), registry.branchesOf("music").stream()
                .map(Subcommand::name).toList());

        registry.unregisterBranches(group);
        assertTrue(registry.branchesOf("music").isEmpty());
        assertEquals(0, registry.branchCount());
    }
}
