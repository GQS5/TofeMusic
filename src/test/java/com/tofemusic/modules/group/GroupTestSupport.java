package com.tofemusic.modules.group;

import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Shared fake engine for the Group tests: behaves like the engine's session map. */
final class GroupTestSupport {

    private GroupTestSupport() {
    }

    static GroupRegion region(String name, GroupPlaybackMode mode, String playlist) {
        return new GroupRegion(name, UUID.randomUUID(),
                RegionBounds.between(0, 0, 0, 9, 9, 9), mode, playlist, RepeatMode.NONE, 0L);
    }

    static final class FakeEngine implements MusicEngineService {

        final List<String> log = new ArrayList<>();
        final List<String> fades = new ArrayList<>();
        final Map<UUID, PlaybackSession> sessions = new HashMap<>();
        final List<PlaybackListener> listeners = new ArrayList<>();
        final Map<UUID, RepeatMode> repeats = new HashMap<>();
        final Map<String, Song> library = new HashMap<>();
        final Set<String> unknown = new HashSet<>();
        final List<UUID> stopped = new ArrayList<>();

        FakeEngine() {
            library.put("song-a", TestSongs.syntheticSong("song-a", 400, 20.0));
            library.put("song-b", TestSongs.syntheticSong("song-b", 400, 20.0));
            library.put("song-c", TestSongs.syntheticSong("song-c", 400, 20.0));
        }

        // --- deferred starts (models the real engine's request tickets) ---
        // While deferring, a start stays pending until releaseStarts(). Like the
        // real dispatcher, a later play or stop for the same player makes an
        // older pending start obsolete: it completes as Superseded and starts
        // nothing.
        /** Songs the engine has not parsed yet: cachedSong() is empty until they first start. */
        final Set<String> uncached = new HashSet<>();
        private boolean deferStarts;
        private final Map<UUID, Long> latestRequest = new HashMap<>();
        private long requestCounter;
        private final List<PendingStart> pendingStarts = new ArrayList<>();

        private record PendingStart(UUID playerId, String songId, PlaybackOptions options,
                                    double startTick, long ticket, CompletableFuture<Receipt> future) {
        }

        void deferStarts() {
            deferStarts = true;
        }

        int pendingStartCount() {
            return pendingStarts.size();
        }

        /** Runs every pending start in request order; obsolete ones start nothing. */
        void releaseStarts() {
            deferStarts = false;
            while (!pendingStarts.isEmpty()) {
                PendingStart next = pendingStarts.remove(0);
                if (latestRequest.getOrDefault(next.playerId(), 0L) != next.ticket()) {
                    log.add("superseded:" + next.songId() + ":" + next.playerId());
                    next.future().complete(new Superseded(next.songId()));
                } else {
                    startNow(next.playerId(), next.songId(), next.options(), next.startTick())
                            .whenComplete((receipt, error) -> next.future().complete(receipt));
                }
            }
        }

        @Override
        public CompletableFuture<Receipt> playAt(UUID playerId, String songId, PlaybackOptions options,
                                                 double startTick) {
            long ticket = ++requestCounter;
            latestRequest.put(playerId, ticket);
            if (deferStarts) {
                CompletableFuture<Receipt> future = new CompletableFuture<>();
                log.add("pending:" + songId + ":" + playerId);
                pendingStarts.add(new PendingStart(playerId, songId, options, startTick, ticket, future));
                return future;
            }
            return startNow(playerId, songId, options, startTick);
        }

        private CompletableFuture<Receipt> startNow(UUID playerId, String songId, PlaybackOptions options,
                                                    double startTick) {
            uncached.remove(songId); // starting a song loads it into the cache
            if (unknown.contains(songId)) {
                log.add("reject:" + songId + ":" + playerId);
                return CompletableFuture.completedFuture(new Rejected(songId, "unknown song"));
            }
            PlaybackSession previous = sessions.get(playerId);
            if (previous != null) {
                for (PlaybackListener listener : List.copyOf(listeners)) {
                    listener.onStop(previous);
                }
            }
            Song song = library.getOrDefault(songId, TestSongs.syntheticSong(songId, 400, 20.0));
            PlaybackSession session = new PlaybackSession(UUID.randomUUID(), playerId, song,
                    LoopPolicy.disabled(), 0, PlaybackState.PLAYING, startTick, 0);
            sessions.put(playerId, session);
            log.add("play:" + songId + ":" + playerId + ":" + startTick);
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onStart(session);
            }
            return CompletableFuture.completedFuture(new Started(songId, session.getId()));
        }

        @Override
        public CompletableFuture<Receipt> play(UUID playerId, String songId, PlaybackOptions options) {
            return playAt(playerId, songId, options, 0.0);
        }

        final List<UUID> sessionStops = new ArrayList<>();

        @Override
        public CompletableFuture<Boolean> stopSession(UUID playerId, UUID sessionId) {
            sessionStops.add(sessionId);
            PlaybackSession current = sessions.get(playerId);
            if (current == null || !current.getId().equals(sessionId)) {
                return CompletableFuture.completedFuture(false);
            }
            return stop(playerId);
        }

        @Override
        public CompletableFuture<Boolean> stop(UUID playerId) {
            if (latestRequest.containsKey(playerId)) {
                latestRequest.put(playerId, ++requestCounter);
            }
            PlaybackSession session = sessions.remove(playerId);
            stopped.add(playerId);
            log.add("stop:" + playerId);
            if (session != null) {
                for (PlaybackListener listener : List.copyOf(listeners)) {
                    listener.onStop(session);
                }
            }
            return CompletableFuture.completedFuture(session != null);
        }

        @Override
        public CompletableFuture<Boolean> pause(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Boolean> resume(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Optional<Status>> status(UUID playerId) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public AutoCloseable observe(PlaybackListener listener) {
            listeners.add(listener);
            return () -> listeners.remove(listener);
        }

        @Override
        public RepeatMode repeat(UUID playerId) {
            return repeats.getOrDefault(playerId, RepeatMode.NONE);
        }

        @Override
        public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
            if (mode == null || mode == RepeatMode.NONE) {
                repeats.remove(playerId);
                return RepeatMode.NONE;
            }
            repeats.put(playerId, mode);
            return mode;
        }

        @Override
        public Collection<String> songIds() {
            return library.keySet();
        }

        @Override
        public Optional<Song> cachedSong(String songId) {
            if (uncached.contains(songId)) {
                return Optional.empty();
            }
            return Optional.ofNullable(library.get(songId));
        }

        @Override
        public void fadeIn(UUID playerId) {
            fades.add("in:" + playerId);
        }

        @Override
        public void fadeOut(UUID playerId) {
            fades.add("out:" + playerId);
        }

        @Override
        public void cancelFade(UUID playerId) {
            fades.add("cancel:" + playerId);
        }

        @Override
        public Snapshot snapshot() {
            return new Snapshot(sessions.size(), 0, library.size());
        }

        // --- test helpers ---

        void finish(UUID playerId) {
            PlaybackSession session = sessions.remove(playerId);
            if (session != null) {
                fireFinish(session);
            }
        }

        void fireFinish(PlaybackSession session) {
            for (PlaybackListener listener : List.copyOf(listeners)) {
                listener.onFinish(session);
            }
        }

        void finishForeign(UUID playerId) {
            PlaybackSession foreign = new PlaybackSession(UUID.randomUUID(), playerId,
                    TestSongs.syntheticSong("foreign", 10, 10.0), LoopPolicy.disabled(), 0,
                    PlaybackState.PLAYING, 0, 0);
            fireFinish(foreign);
        }

        List<String> playsOf(UUID playerId) {
            return log.stream()
                    .filter(line -> line.startsWith("play:") && line.endsWith(":" + playerId + ":0.0"))
                    .toList();
        }

        List<String> allPlaysOf(UUID playerId) {
            return log.stream()
                    .filter(line -> line.startsWith("play:") && line.contains(":" + playerId + ":"))
                    .toList();
        }

        double lastTickFor(UUID playerId) {
            List<String> plays = allPlaysOf(playerId);
            if (plays.isEmpty()) {
                return -1;
            }
            String last = plays.get(plays.size() - 1);
            return Double.parseDouble(last.substring(last.lastIndexOf(':') + 1));
        }

        List<String> lastSongFor(UUID playerId) {
            List<String> plays = allPlaysOf(playerId);
            if (plays.isEmpty()) {
                return List.of();
            }
            String[] parts = plays.get(plays.size() - 1).split(":");
            return List.of(parts[1]);
        }
    }
}
