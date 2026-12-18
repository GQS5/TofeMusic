package com.tofemusic.integration;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.defaultmusic.DefaultAssignments;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicListener;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicSettings;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Default Music public contract. */
class DefaultMusicApiAdapterTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();
    private final ApiFakes.FakeDefaults internal = new ApiFakes.FakeDefaults();
    private final UUID world = UUID.randomUUID();
    private final UUID player = UUID.randomUUID();
    private DefaultMusicService api;

    @BeforeEach
    void setUp() {
        ApiFakes.enableGroup(registry, internal);
        presence.worlds.add(world);
        presence.online.add(player);
        api = ApiFakes.provider(registry, com.tofemusic.core.mode.MusicMode.GROUP, presence)
                .defaultMusic().orElseThrow();
    }

    private static DefaultMusicResult join(CompletionStage<DefaultMusicResult> stage) {
        return stage.toCompletableFuture().join();
    }

    private static DefaultMusicResult.Reason reason(DefaultMusicResult result) {
        return assertInstanceOf(DefaultMusicResult.Rejected.class, result).reason();
    }

    @Test
    void assignmentsFollowThePrecedenceWorldThenGlobalThenSilence() {
        join(api.setGlobalPlaylist("ambient"));
        DefaultMusicResult applied = join(api.setWorldPlaylist(world, "forest"));

        DefaultAssignments assignments = assertInstanceOf(DefaultMusicResult.Applied.class, applied).assignments();
        assertEquals("ambient", assignments.globalPlaylist());
        assertEquals(Map.of(world, "forest"), assignments.worldPlaylists());
        assertThrows(UnsupportedOperationException.class, () -> assignments.worldPlaylists().clear());
        assertEquals(new Resolution("forest", Resolution.Origin.WORLD), api.resolve(world));
        assertEquals(new Resolution("ambient", Resolution.Origin.GLOBAL), api.resolve(UUID.randomUUID()));

        join(api.clearWorldPlaylist(world));
        join(api.clearGlobalPlaylist());
        assertEquals(Resolution.Origin.NONE, api.resolve(world).origin());
        assertTrue(api.resolve(world).resolvedPlaylist().isEmpty());
    }

    @Test
    void settingsAreMappedAndValidated() {
        DefaultMusicResult result = join(api.setFadeMillis(500));
        DefaultMusicSettings settings = assertInstanceOf(DefaultMusicResult.Applied.class, result).settings();
        assertEquals(500L, settings.fadeMillis());
        join(api.setRepeat(RepeatMode.ONE));
        assertEquals(new DefaultMusicSettings(500L, RepeatMode.ONE), api.settings());

        assertEquals(DefaultMusicResult.Reason.INVALID_ARGUMENT, reason(join(api.setFadeMillis(-1))));
        assertEquals(DefaultMusicResult.Reason.INVALID_ARGUMENT, reason(join(api.setRepeat(null))));
        assertEquals(DefaultMusicSettings.MAX_FADE_MILLIS,
                new DefaultMusicSettings(Long.MAX_VALUE, null).fadeMillis());
    }

    @Test
    void worldAndPlayerArgumentsAreCheckedExplicitly() {
        assertEquals(DefaultMusicResult.Reason.INVALID_WORLD,
                reason(join(api.setWorldPlaylist(UUID.randomUUID(), "forest"))));
        assertEquals(DefaultMusicResult.Reason.INVALID_ARGUMENT, reason(join(api.setWorldPlaylist(null, "x"))));
        assertEquals(DefaultMusicResult.Reason.INVALID_ARGUMENT, reason(join(api.setGlobalPlaylist(" "))));
        assertEquals(DefaultMusicResult.Reason.PLAYER_OFFLINE,
                reason(join(api.requestTransition(UUID.randomUUID()))));
        assertTrue(internal.calls.isEmpty(), internal.calls.toString());

        // A world that no longer exists can still have its stale assignment removed.
        assertTrue(join(api.clearWorldPlaylist(UUID.randomUUID())).isSuccess());
    }

    @Test
    void internalRejectionsKeepAnExplicitReason() {
        for (com.tofemusic.modules.group.DefaultMusicResult.Reason value
                : com.tofemusic.modules.group.DefaultMusicResult.Reason.values()) {
            internal.nextResult = new com.tofemusic.modules.group.DefaultMusicResult.Rejected(value, "x");
            DefaultMusicResult.Reason mapped = reason(join(api.setGlobalPlaylist("calm")));
            String expected = value == com.tofemusic.modules.group.DefaultMusicResult.Reason.WORLD_NOT_FOUND
                    ? "INVALID_WORLD" : value.name();
            assertEquals(expected, mapped.name());
        }
    }

    @Test
    void transitionsAndSourcesAreReportedWithoutPlayerObjects() {
        DefaultMusicResult result = join(api.requestTransition(player));
        MusicSource scheduled = assertInstanceOf(DefaultMusicResult.TransitionRequested.class, result).source();
        assertEquals(MusicSource.Kind.SILENT, scheduled.kind());

        internal.sources.put(player, new PlayerMusicSourceState(player, PlayerMusicSourceState.Kind.REGION,
                "arena", null, "song", 3L, false));
        MusicSource source = api.currentSource(player).orElseThrow();
        assertEquals(MusicSource.Kind.REGION, source.kind());
        assertEquals("arena", source.regionName().orElseThrow());
        assertTrue(source.isPlaying());
        assertTrue(api.currentSource(UUID.randomUUID()).isEmpty());
    }

    @Test
    void listenersReceiveAssignmentsSourcesAndProblems() {
        List<Object> events = new CopyOnWriteArrayList<>();
        api.addListener(new DefaultMusicListener() {
            @Override
            public void onAssignmentsChanged(DefaultAssignments assignments, DefaultMusicSettings settings) {
                events.add(assignments);
            }

            @Override
            public void onSourceChanged(MusicSource source) {
                events.add(source);
            }

            @Override
            public void onPlaybackProblem(UUID playerId, String message) {
                events.add(message);
            }
        });
        com.tofemusic.modules.group.DefaultMusicListener bridge = internal.listeners.get(0);

        bridge.onAssignmentsChanged(internal.assignment.withGlobal("ambient"), internal.config);
        bridge.onSourceChanged(new PlayerMusicSourceState(player, PlayerMusicSourceState.Kind.TRANSITIONING,
                null, "ambient", null, 1L, true));
        bridge.onPlaybackProblem(player, "playlist empty");

        assertEquals("ambient", ((DefaultAssignments) events.get(0)).globalPlaylist());
        assertEquals(MusicSource.Kind.TRANSITIONING, ((MusicSource) events.get(1)).kind());
        assertTrue(((MusicSource) events.get(1)).fading());
        assertEquals("playlist empty", events.get(2));
    }
}
