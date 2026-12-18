package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Entity;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Shared doubles for the Default Music tests. */
final class DefaultMusicTestSupport {

    private DefaultMusicTestSupport() {
    }

    // ------------------------------------------------------------------
    // Schedulers
    // ------------------------------------------------------------------

    /** Runs entity work inline and queues delayed work for the test to drive. */
    static final class ManualTransitionScheduler implements TransitionScheduler {

        record Queued(UUID playerId, Runnable task, Runnable retired, Handle handle) {
        }

        private final List<Queued> queue = new ArrayList<>();

        @Override
        public void run(UUID playerId, Runnable task, Runnable retired) {
            task.run();
        }

        @Override
        public Task schedule(UUID playerId, long delayMillis, Runnable task, Runnable retired) {
            Handle handle = new Handle();
            queue.add(new Queued(playerId, task, retired, handle));
            return handle;
        }

        int pending() {
            return queue.size();
        }

        int pendingFor(UUID playerId) {
            return (int) queue.stream().filter(entry -> entry.playerId().equals(playerId)).count();
        }

        void runNext() {
            Queued entry = queue.remove(0);
            if (!entry.handle().cancelled) {
                entry.task().run();
            }
        }

        /** Runs the next queued task even if it was cancelled (stale callback simulation). */
        void runNextForced() {
            Queued entry = queue.remove(0);
            entry.task().run();
        }

        void runAll() {
            while (!queue.isEmpty()) {
                runNext();
            }
        }

        void runFor(UUID playerId) {
            List<Queued> matching = new ArrayList<>();
            queue.removeIf(entry -> {
                if (entry.playerId().equals(playerId)) {
                    matching.add(entry);
                    return true;
                }
                return false;
            });
            for (Queued entry : matching) {
                if (!entry.handle().cancelled) {
                    entry.task().run();
                }
            }
        }

        void clear() {
            queue.clear();
        }

        static final class Handle implements Task {
            private boolean cancelled;

            @Override
            public void cancel() {
                cancelled = true;
            }

            boolean cancelled() {
                return cancelled;
            }
        }
    }

    /** Immediate platform scheduler for manager/module tests. */
    static final PlatformScheduler DIRECT = new PlatformScheduler() {
        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            task.run();
        }
    };

    // ------------------------------------------------------------------
    // Sources
    // ------------------------------------------------------------------

    static final class FakeDefaultSource implements MusicTransitionCoordinator.DefaultSource {

        private final String playlist;
        private String song;
        private boolean active = true;
        private int stops;
        private CompletableFuture<Void> stopFuture = CompletableFuture.completedFuture(null);

        FakeDefaultSource(String playlist, String song) {
            this.playlist = playlist;
            this.song = song;
        }

        void song(String song) {
            this.song = song;
        }

        void active(boolean active) {
            this.active = active;
        }

        void stopFuture(CompletableFuture<Void> future) {
            this.stopFuture = future;
        }

        int stops() {
            return stops;
        }

        @Override
        public String playlistName() {
            return playlist;
        }

        @Override
        public String songId() {
            return song;
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public CompletableFuture<Void> stop() {
            stops++;
            active = false;
            return stopFuture;
        }
    }

    // ------------------------------------------------------------------
    // Playlists
    // ------------------------------------------------------------------

    /** In-memory PlaylistAPI exposing {@code show} and {@code playlistNames}. */
    static PlaylistAPI playlists(Map<String, List<String>> content) {
        Map<String, List<String>> songs = new LinkedHashMap<>(content);
        PlaylistAPI[] holder = new PlaylistAPI[1];
        holder[0] = (PlaylistAPI) Proxy.newProxyInstance(PlaylistAPI.class.getClassLoader(),
                new Class<?>[]{PlaylistAPI.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "forPlayer" -> holder[0];
                    case "playlistNames" -> List.copyOf(songs.keySet());
                    case "show" -> {
                        String name = String.valueOf(args[0]);
                        List<String> order = songs.get(name);
                        yield CompletableFuture.completedFuture(order == null
                                ? new PlaylistResult.NotFound(name)
                                : new PlaylistResult.Shown(new PlaylistSnapshot(UUID.randomUUID(),
                                name, -1, order, null, PlaylistRepeat.NONE, false,
                                PlaybackState.STOPPED, 0.0)));
                    }
                    default -> defaultValue(method.getReturnType());
                });
        return holder[0];
    }

    static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0.0;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == CompletableFuture.class) {
            return CompletableFuture.completedFuture(null);
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Worlds
    // ------------------------------------------------------------------

    static final class FakeWorlds implements DefaultMusicCommands.WorldLookup {

        private final Map<String, UUID> byName = new LinkedHashMap<>();

        FakeWorlds world(String name, UUID id) {
            byName.put(name, id);
            return this;
        }

        @Override
        public Optional<UUID> find(String nameOrId) {
            if (nameOrId == null) {
                return Optional.empty();
            }
            UUID direct = byName.get(nameOrId);
            if (direct != null) {
                return Optional.of(direct);
            }
            try {
                return Optional.of(UUID.fromString(nameOrId));
            } catch (IllegalArgumentException notUuid) {
                return Optional.empty();
            }
        }

        @Override
        public List<String> names() {
            return List.copyOf(byName.keySet());
        }

        @Override
        public Optional<String> nameOf(UUID worldId) {
            return byName.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(worldId))
                    .map(Map.Entry::getKey)
                    .findFirst();
        }
    }
}
