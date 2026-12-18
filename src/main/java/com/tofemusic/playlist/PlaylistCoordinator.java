package com.tofemusic.playlist;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaybackOwner;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.Song;
import com.tofemusic.settings.SettingsAPI;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runtime brain of the playlist feature. Implements {@link PlaylistAPI} for
 * commands and {@link PlaybackListener} to react to engine events, so the
 * engine always sees one {@link Song} at a time and the coordinator alone
 * decides what plays next. Playback advances only in response to
 * {@code onFinish} (no scheduler), missing songs are skipped without touching
 * the stored playlist, and an active playlist is cleared on stop, interruption
 * (a foreign song starting), or the player quitting (which funnels through a
 * stop event).
 *
 * <p>All cross-thread state is synchronized per player via {@link ActivePlaylist}.
 * The coordinator never blocks the playback owner thread: engine calls go
 * through the non-blocking {@link PlaybackOwner} surface.</p>
 */
public final class PlaylistCoordinator implements PlaylistAPI, PlaybackListener {

    /** Server-wide cap on stored playlists, enforced by {@link #create}. */
    public static final int MAX_PLAYLISTS = 5;

    /** Known song file extensions; only these are stripped when normalizing ids. */
    private static final List<String> SONG_EXTENSIONS = List.of("nbs");

    private final PlaybackOwner engine;
    private final PlaylistStore store;
    private final Logger logger;
    private final Random random;
    private final SettingsAPI settingsApi;
    private final long fadeDelayMillis;
    private final int maxPlaylists;
    private final ScheduledExecutorService delayScheduler;
    private final Map<UUID, ActivePlaylist> active = new ConcurrentHashMap<>();
    private final Map<UUID, PlaylistAPI> ownerViews = new ConcurrentHashMap<>();
    private final List<PlaylistListener> listeners = new CopyOnWriteArrayList<>();
    private final Object crudLock = new Object();

    public PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger) {
        this(engine, store, logger, new Random(), null, 0);
    }

    PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, Random random) {
        this(engine, store, logger, random, null, 0);
    }

    public PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, SettingsAPI settingsApi) {
        this(engine, store, logger, new Random(), settingsApi, 0);
    }

    public PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, SettingsAPI settingsApi,
                               long fadeDelayMillis) {
        this(engine, store, logger, new Random(), settingsApi, fadeDelayMillis, MAX_PLAYLISTS);
    }

    public PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, SettingsAPI settingsApi,
                               long fadeDelayMillis, int maxPlaylists) {
        this(engine, store, logger, new Random(), settingsApi, fadeDelayMillis, maxPlaylists);
    }

    PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, Random random,
                        SettingsAPI settingsApi, long fadeDelayMillis) {
        this(engine, store, logger, random, settingsApi, fadeDelayMillis, MAX_PLAYLISTS);
    }

    PlaylistCoordinator(PlaybackOwner engine, PlaylistStore store, Logger logger, Random random,
                        SettingsAPI settingsApi, long fadeDelayMillis, int maxPlaylists) {
        this.engine = engine;
        this.store = store;
        this.logger = logger;
        this.random = random;
        this.settingsApi = settingsApi;
        this.fadeDelayMillis = fadeDelayMillis;
        this.maxPlaylists = Math.max(1, maxPlaylists);
        this.delayScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "TofeMusic-PlaylistDelay");
            t.setDaemon(true);
            return t;
        });
    }

    // ------------------------------------------------------------------
    // PlaylistAPI: persistence CRUD
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<PlaylistResult> create(String name) {
        return createFor(PlaylistStore.SERVER_OWNER, name);
    }

    public CompletableFuture<PlaylistResult> createFor(UUID owner, String name) {
        UUID scoped = scope(owner);
        try {
            String valid = PlaylistNames.validateName(name);
            synchronized (crudLock) {
                if (store.size(scoped) >= maxPlaylists) {
                    return CompletableFuture.completedFuture(new PlaylistResult.LimitReached(maxPlaylists));
                }
                Playlist playlist = new Playlist(valid, List.of(), PlaylistRepeat.NONE, false);
                return CompletableFuture.completedFuture(switch (store.create(scoped, playlist)) {
                    case CREATED -> new PlaylistResult.Created(playlist);
                    case EXISTS -> new PlaylistResult.InvalidName("playlist.errors.exists");
                    case DAMAGED_FILE -> new PlaylistResult.InvalidName("playlist.errors.damaged");
                });
            }
        } catch (PlaylistFormatException e) {
            return CompletableFuture.completedFuture(new PlaylistResult.InvalidName(e.reason()));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> delete(String name) {
        return deleteFor(PlaylistStore.SERVER_OWNER, name);
    }

    public CompletableFuture<PlaylistResult> deleteFor(UUID owner, String name) {
        UUID scoped = scope(owner);
        synchronized (crudLock) {
            return CompletableFuture.completedFuture(
                    store.delete(scoped, name)
                            .<PlaylistResult>map(PlaylistResult.Deleted::new)
                            .orElseGet(() -> new PlaylistResult.NotFound(name)));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> rename(String from, String to) {
        return renameFor(PlaylistStore.SERVER_OWNER, from, to);
    }

    public CompletableFuture<PlaylistResult> renameFor(UUID owner, String from, String to) {
        UUID scoped = scope(owner);
        try {
            String valid = PlaylistNames.validateName(to);
            synchronized (crudLock) {
                Optional<Playlist> current = store.get(scoped, from);
                if (current.isEmpty()) {
                    return completed(new PlaylistResult.NotFound(from));
                }
                if (!from.trim().equalsIgnoreCase(valid) && store.contains(scoped, valid)) {
                    return completed(new PlaylistResult.InvalidName("playlist.errors.exists"));
                }
                if (!from.trim().equalsIgnoreCase(valid) && store.isBlockedByDamagedFile(scoped, valid)) {
                    return completed(new PlaylistResult.InvalidName("playlist.errors.damaged"));
                }
                Playlist renamed = current.get().withName(valid);
                store.rename(scoped, from, renamed);
                for (ActivePlaylist activePlaylist : active.values()) {
                    synchronized (activePlaylist) {
                        if (activePlaylist.owner().equals(scoped)
                                && activePlaylist.playlistName().equalsIgnoreCase(from)) {
                            activePlaylist.renameTo(valid);
                        }
                    }
                }
                return completed(new PlaylistResult.Renamed(renamed));
            }
        } catch (PlaylistFormatException e) {
            return completed(new PlaylistResult.InvalidName(e.reason()));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> addSong(String name, String songId) {
        return addSongFor(PlaylistStore.SERVER_OWNER, name, songId);
    }

    public CompletableFuture<PlaylistResult> addSongFor(UUID owner, String name, String songId) {
        UUID scoped = scope(owner);
        String normalized = resolveSongId(songId);
        if (normalized == null) {
            return completed(new PlaylistResult.MissingSong(songId));
        }
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            Playlist playlist = current.get();
            for (PlaylistEntry entry : playlist.getEntries()) {
                if (canonicalSongId(entry.songId()).equals(normalized)) {
                    return completed(new PlaylistResult.DuplicateSong(playlist.getName(), normalized));
                }
            }
            List<PlaylistEntry> entries = new ArrayList<>(playlist.getEntries());
            entries.add(PlaylistEntry.of(normalized));
            Playlist updated = playlist.withEntries(entries);
            store.save(scoped, updated);
            return completed(new PlaylistResult.Added(updated, entries.size()));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> removeSong(String name, int position) {
        return removeSongFor(PlaylistStore.SERVER_OWNER, name, position);
    }

    public CompletableFuture<PlaylistResult> removeSongFor(UUID owner, String name, int position) {
        UUID scoped = scope(owner);
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            List<PlaylistEntry> entries = current.get().getEntries();
            if (position < 1 || position > entries.size()) {
                return completed(new PlaylistResult.InvalidPosition(position));
            }
            List<PlaylistEntry> updated = new ArrayList<>(entries);
            updated.remove(position - 1);
            Playlist playlist = current.get().withEntries(updated);
            store.save(scoped, playlist);
            return completed(new PlaylistResult.Removed(playlist, position));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> clear(String name) {
        return clearFor(PlaylistStore.SERVER_OWNER, name);
    }

    public CompletableFuture<PlaylistResult> clearFor(UUID owner, String name) {
        UUID scoped = scope(owner);
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            Playlist cleared = current.get().withEntries(List.of());
            store.save(scoped, cleared);
            return completed(new PlaylistResult.Cleared(cleared));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> setSongs(String name, List<String> orderedIds) {
        return setSongsFor(PlaylistStore.SERVER_OWNER, name, orderedIds);
    }

    public CompletableFuture<PlaylistResult> setSongsFor(UUID owner, String name, List<String> orderedIds) {
        UUID scoped = scope(owner);
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            List<PlaylistEntry> entries = new ArrayList<>(orderedIds == null ? 0 : orderedIds.size());
            for (String songId : orderedIds == null ? List.<String>of() : orderedIds) {
                String normalized = resolveSongId(songId);
                if (normalized == null) {
                    return completed(new PlaylistResult.MissingSong(songId));
                }
                entries.add(PlaylistEntry.of(normalized));
            }
            Playlist updated = current.get().withEntries(entries);
            store.save(scoped, updated);
            return completed(new PlaylistResult.Updated(updated));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat) {
        return setRepeatFor(PlaylistStore.SERVER_OWNER, name, repeat);
    }

    public CompletableFuture<PlaylistResult> setRepeatFor(UUID owner, String name, PlaylistRepeat repeat) {
        UUID scoped = scope(owner);
        PlaylistRepeat mode = repeat == null ? PlaylistRepeat.NONE : repeat;
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            Playlist updated = current.get().withRepeat(mode);
            store.save(scoped, updated);
            for (ActivePlaylist activePlaylist : active.values()) {
                boolean restart = false;
                synchronized (activePlaylist) {
                    if (activePlaylist.owner().equals(scoped)
                            && activePlaylist.playlistName().equalsIgnoreCase(name)
                            && activePlaylist.isPlaying()) {
                        restart = activePlaylist.repeat() != mode;
                        activePlaylist.updateRepeat(mode);
                    }
                }
                if (restart) {
                    restartCurrent(activePlaylist.playerId());
                }
            }
            return completed(new PlaylistResult.Updated(updated));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle) {
        return setShuffleFor(PlaylistStore.SERVER_OWNER, name, shuffle);
    }

    public CompletableFuture<PlaylistResult> setShuffleFor(UUID owner, String name, boolean shuffle) {
        UUID scoped = scope(owner);
        synchronized (crudLock) {
            Optional<Playlist> current = store.get(scoped, name);
            if (current.isEmpty()) {
                return completed(new PlaylistResult.NotFound(name));
            }
            Playlist updated = current.get().withShuffle(shuffle);
            store.save(scoped, updated);
            for (ActivePlaylist activePlaylist : active.values()) {
                synchronized (activePlaylist) {
                    if (activePlaylist.owner().equals(scoped)
                            && activePlaylist.playlistName().equalsIgnoreCase(name)) {
                        activePlaylist.setShuffle(shuffle);
                    }
                }
            }
            return completed(new PlaylistResult.Updated(updated));
        }
    }

    @Override
    public CompletableFuture<PlaylistResult> list() {
        return listFor(PlaylistStore.SERVER_OWNER);
    }

    public CompletableFuture<PlaylistResult> listFor(UUID owner) {
        List<PlaylistInfo> infos = new ArrayList<>();
        for (Playlist playlist : store.all(scope(owner))) {
            infos.add(PlaylistInfo.of(playlist));
        }
        return completed(new PlaylistResult.Listed(infos));
    }

    @Override
    public List<String> playlistNames() {
        return playlistNamesFor(PlaylistStore.SERVER_OWNER);
    }

    public List<String> playlistNamesFor(UUID owner) {
        List<String> names = new ArrayList<>();
        for (Playlist playlist : store.all(scope(owner))) {
            names.add(playlist.getName());
        }
        return names;
    }

    @Override
    public CompletableFuture<PlaylistResult> show(String name) {
        return showFor(PlaylistStore.SERVER_OWNER, name);
    }

    public CompletableFuture<PlaylistResult> showFor(UUID owner, String name) {
        Optional<Playlist> current = store.get(scope(owner), name);
        if (current.isEmpty()) {
            return completed(new PlaylistResult.NotFound(name));
        }
        Playlist playlist = current.get();
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), playlist.getName(), -1,
                playlist.getSongIds(), null, playlist.getRepeat(), playlist.isShuffle(),
                PlaybackState.STOPPED, 0.0);
        return completed(new PlaylistResult.Shown(snapshot));
    }

    @Override
    public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
        if (playerId == null) {
            return completed(new PlaylistResult.NoActive());
        }
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null) {
            return completed(new PlaylistResult.NoActive());
        }
        // Snapshot the playlist state immediately, then enrich the position from
        // the engine without ever blocking the caller (region/global) thread.
        PlaylistSnapshot base = activePlaylist.snapshot(0.0);
        return engine.getSessionAsync(playerId).thenApply(session ->
                new PlaylistResult.Active(base.withPlayback(base.getCurrentIndex(), base.getCurrentSongId(),
                        base.getState(), session.map(PlaybackSession::getPositionTicks).orElse(0.0))));
    }

    // ------------------------------------------------------------------
    // PlaylistAPI: playback control
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<PlaylistResult> start(UUID playerId, String name) {
        return startFor(playerId, PlaylistStore.SERVER_OWNER, name);
    }

    public CompletableFuture<PlaylistResult> startFor(UUID playerId, UUID owner, String name) {
        return startAtFor(playerId, owner, name, 1);
    }

    @Override
    public CompletableFuture<PlaylistResult> startAt(UUID playerId, String name, int index) {
        return startAtFor(playerId, PlaylistStore.SERVER_OWNER, name, index);
    }

    public CompletableFuture<PlaylistResult> startAtFor(UUID playerId, UUID owner, String name, int index) {
        UUID scoped = scope(owner);
        Optional<Playlist> stored = store.get(scoped, name);
        if (stored.isEmpty()) {
            return completed(new PlaylistResult.NotFound(name));
        }
        Playlist playlist = stored.get();
        if (playlist.isEmpty()) {
            return completed(new PlaylistResult.EmptyPlaylist(name));
        }
        boolean effectiveShuffle = playlist.isShuffle()
                || (settingsApi != null && settingsApi.getSettings(playerId).shuffle());
        ActivePlaylist activePlaylist = new ActivePlaylist(playerId, scoped, playlist.getName(),
                playlist.getSongIds(), playlist.getRepeat(), effectiveShuffle, random);
        int zeroBased = Math.min(Math.max(0, index - 1), Math.max(0, activePlaylist.size() - 1));
        activePlaylist.markRestarting();
        ActivePlaylist replaced = active.put(playerId, activePlaylist);
        if (replaced != null) {
            engine.stopAsync(playerId);
        }
        return playAt(playerId, activePlaylist, zeroBased,
                PlaylistResult.Started::new, "playlist.errors.no-playable");
    }

    @Override
    public CompletableFuture<PlaylistResult> stop(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null) {
            return completed(new PlaylistResult.NoActive());
        }
        active.remove(playerId, activePlaylist);
        return engine.stopAsync(playerId).thenApply(stopped -> {
            fireStopped(activePlaylist.snapshot(0.0));
            return new PlaylistResult.Stopped(activePlaylist.snapshot(0.0));
        });
    }

    @Override
    public CompletableFuture<PlaylistResult> pause(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null || !activePlaylist.isActive()) {
            return completed(new PlaylistResult.NoActive());
        }
        return engine.pauseAsync(playerId).thenApply(ok -> {
            if (Boolean.TRUE.equals(ok)) {
                activePlaylist.setState(PlaybackState.PAUSED);
            }
            return new PlaylistResult.Paused(activePlaylist.snapshot(positionOf(playerId)));
        });
    }

    @Override
    public CompletableFuture<PlaylistResult> resume(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null || activePlaylist.state() != PlaybackState.PAUSED) {
            return completed(new PlaylistResult.NoActive());
        }
        return engine.resumeAsync(playerId).thenApply(ok -> {
            if (Boolean.TRUE.equals(ok)) {
                activePlaylist.setState(PlaybackState.PLAYING);
            }
            return new PlaylistResult.Resumed(activePlaylist.snapshot(positionOf(playerId)));
        });
    }

    @Override
    public CompletableFuture<PlaylistResult> next(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null || !activePlaylist.isActive()) {
            return completed(new PlaylistResult.NoActive());
        }
        int index = activePlaylist.manualNextIndex();
        if (index < 0) {
            return completed(new PlaylistResult.NoActive());
        }
        return playAt(playerId, activePlaylist, index,
                PlaylistResult.Advanced::new, "playlist.errors.no-playable");
    }

    @Override
    public CompletableFuture<PlaylistResult> previous(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null || !activePlaylist.isActive()) {
            return completed(new PlaylistResult.NoActive());
        }
        int index = activePlaylist.previousIndex();
        if (index < 0) {
            return completed(new PlaylistResult.NoActive());
        }
        return playAt(playerId, activePlaylist, index,
                PlaylistResult.Advanced::new, "playlist.errors.no-playable");
    }

    @Override
    public void addListener(PlaylistListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(PlaylistListener listener) {
        listeners.remove(listener);
    }

    @Override
    public PlaylistAPI forPlayer(UUID playerId) {
        if (playerId == null) {
            return this;
        }
        return ownerViews.computeIfAbsent(playerId, OwnerView::new);
    }

    private static UUID scope(UUID owner) {
        return owner == null ? PlaylistStore.SERVER_OWNER : owner;
    }

    /** Flushes pending playlist writes and shuts down the persistence I/O thread. */
    public void shutdown() {
        store.shutdown();
        delayScheduler.shutdownNow();
    }

    // ------------------------------------------------------------------
    // PlaybackListener: engine events (owner thread)
    // ------------------------------------------------------------------

    @Override
    public void onStart(PlaybackSession session) {
        UUID playerId = session.getPlayerId();
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null) {
            return;
        }
        if (activePlaylist.isCurrent(session.getSong().id())) {
            activePlaylist.setState(PlaybackState.PLAYING);
            activePlaylist.consumeRestartFlag();
            boolean started = activePlaylist.isFreshStart();
            activePlaylist.markStarted();
            preloadNextSong(playerId, activePlaylist);
            PlaylistSnapshot snapshot = activePlaylist.snapshot(0.0);
            if (started) {
                fireStarted(snapshot);
            } else {
                fireSongChanged(snapshot);
            }
        } else {
            // A foreign song started while a playlist was active: interruption.
            active.remove(playerId, activePlaylist);
            fireStopped(activePlaylist.snapshot(0.0));
        }
    }

    @Override
    public void onPause(PlaybackSession session) {
        ActivePlaylist activePlaylist = active.get(session.getPlayerId());
        if (activePlaylist != null && activePlaylist.isCurrent(session.getSong().id())) {
            activePlaylist.setState(PlaybackState.PAUSED);
        }
    }

    @Override
    public void onResume(PlaybackSession session) {
        ActivePlaylist activePlaylist = active.get(session.getPlayerId());
        if (activePlaylist != null && activePlaylist.isCurrent(session.getSong().id())) {
            activePlaylist.setState(PlaybackState.PLAYING);
        }
    }

    @Override
    public void onStop(PlaybackSession session) {
        UUID playerId = session.getPlayerId();
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist != null && activePlaylist.isCurrent(session.getSong().id())) {
            if (activePlaylist.consumeRestartFlag()) {
                // Internal restart (repeat toggle): the engine stopped the old
                // session to replace it with the same song. The playlist stays
                // active; the replacement's onStart re-anchors it.
                return;
            }
            active.remove(playerId, activePlaylist);
            fireStopped(activePlaylist.snapshot(session.getPositionTicks()));
        }
    }

    @Override
    public void onFinish(PlaybackSession session) {
        UUID playerId = session.getPlayerId();
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null || !activePlaylist.isCurrent(session.getSong().id())) {
            return;
        }
        if (!isAutoPlayNextEnabled(playerId)) {
            active.remove(playerId, activePlaylist);
            fireStopped(activePlaylist.snapshot(0.0));
            return;
        }
        if (fadeDelayMillis > 0) {
            delayScheduler.schedule(() -> advancePlaylist(playerId, activePlaylist),
                    fadeDelayMillis, TimeUnit.MILLISECONDS);
        } else {
            advancePlaylist(playerId, activePlaylist);
        }
    }

    private boolean isAutoPlayNextEnabled(UUID playerId) {
        if (settingsApi == null) {
            return true;
        }
        return settingsApi.getSettings(playerId).autoPlayNext();
    }

    private void advancePlaylist(UUID playerId, ActivePlaylist activePlaylist) {
        ActivePlaylist current = active.get(playerId);
        if (current != activePlaylist || !activePlaylist.isActive()) {
            return;
        }
        int next = activePlaylist.nextIndex();
        if (next < 0) {
            active.remove(playerId, activePlaylist);
            fireStopped(activePlaylist.snapshot(0.0));
            return;
        }
        playAt(playerId, activePlaylist, next,
                PlaylistResult.Advanced::new, "playlist.errors.no-playable");
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    /**
     * Fire-and-forget preload of the predicted next song so the loader thread
     * can parse it in the background while the current song plays. Uses the
     * same single-flight dedup as {@link #playAt}, so a future real request
     * for the same song shares the in-flight parse. Never blocks the playback
     * owner thread.
     */
    private void preloadNextSong(UUID playerId, ActivePlaylist activePlaylist) {
        int next = activePlaylist.nextIndex();
        if (next < 0) {
            return;
        }
        String songId = activePlaylist.songAt(next);
        if (songId != null) {
            engine.loadSong(songId);
        }
    }

    /**
     * Plays the song at {@code index}, skipping missing songs forward. The
     * result is {@code success} applied to the snapshot once a song actually
     * starts; {@code noPlayableKey} is fired as an error when every remaining
     * song is missing. The whole chain re-checks the cursor before committing,
     * so a concurrent stop/next never plays a stale song.
     */
    private CompletableFuture<PlaylistResult> playAt(UUID playerId, ActivePlaylist activePlaylist, int index,
                                                     Function<PlaylistSnapshot, PlaylistResult> success,
                                                     String noPlayableKey) {
        String songId = activePlaylist.songAt(index);
        if (songId == null) {
            clearAndError(playerId, activePlaylist, noPlayableKey);
            return completed(new PlaylistResult.EmptyPlaylist(activePlaylist.playlistName()));
        }
        activePlaylist.beginAt(index);
        activePlaylist.markRestarting();
        String expected = activePlaylist.currentSongId();
        return engine.loadSong(expected).thenCompose(result -> {
            ActivePlaylist current = active.get(playerId);
            if (current != activePlaylist || !activePlaylist.isCurrent(expected)) {
                activePlaylist.consumeRestartFlag();
                return completed(new PlaylistResult.NoActive());
            }
            return switch (result) {
                case SongLoadResult.Loaded(Song song) -> {
                    LoopPolicy policy = activePlaylist.repeat() == PlaylistRepeat.ONE
                            ? LoopPolicy.fromFlag(true) : LoopPolicy.disabled();
                    yield engine.playAsync(playerId, song, policy).thenApply(session -> session == null
                            ? new PlaylistResult.Failed("playlist.errors.start-failed")
                            : success.apply(activePlaylist.snapshot(0.0)));
                }
                case SongLoadResult.NotFound() -> playAt(playerId, activePlaylist, index + 1, success, noPlayableKey);
                case SongLoadResult.ParseFailed(String ignoredId, String ignoredReason) ->
                        playAt(playerId, activePlaylist, index + 1, success, noPlayableKey);
            };
        });
    }

    /** Re-starts the current song after its loop policy changed (repeat toggle). */
    private void restartCurrent(UUID playerId) {
        ActivePlaylist activePlaylist = active.get(playerId);
        if (activePlaylist == null) {
            return;
        }
        int index = activePlaylist.currentIndex();
        String songId = activePlaylist.songAt(index);
        if (songId == null) {
            return;
        }
        activePlaylist.markRestarting();
        activePlaylist.beginAt(index);
        engine.loadSong(songId).thenCompose(result -> {
            if (!activePlaylist.isCurrent(songId)) {
                activePlaylist.consumeRestartFlag();
                return CompletableFuture.<PlaylistResult>completedFuture(null);
            }
            return switch (result) {
                case SongLoadResult.Loaded(Song song) -> {
                    LoopPolicy policy = activePlaylist.repeat() == PlaylistRepeat.ONE
                            ? LoopPolicy.fromFlag(true) : LoopPolicy.disabled();
                    yield engine.playAsync(playerId, song, policy)
                            .thenApply(session -> null);
                }
                case SongLoadResult.NotFound() -> {
                    activePlaylist.consumeRestartFlag();
                    yield CompletableFuture.<PlaylistResult>completedFuture(null);
                }
                case SongLoadResult.ParseFailed(String id, String message) -> {
                    activePlaylist.consumeRestartFlag();
                    yield CompletableFuture.<PlaylistResult>completedFuture(null);
                }
            };
        });
    }

    private void clearAndError(UUID playerId, ActivePlaylist activePlaylist, String reasonKey) {
        active.remove(playerId, activePlaylist);
        fireError(activePlaylist.snapshot(0.0), reasonKey);
    }

    /**
     * Runs listener notifications on the playback owner thread. Some events
     * originate on the fade-delay or song-loader threads, but
     * {@link PlaylistListener} guarantees owner-thread delivery.
     */
    private void onOwnerThread(Runnable action) {
        if (engine.isOwnerThread()) {
            action.run();
        } else {
            engine.executeOnOwner(action);
        }
    }

    private void fireStarted(PlaylistSnapshot snapshot) {
        onOwnerThread(() -> {
            for (PlaylistListener listener : listeners) {
                try {
                    listener.onStarted(snapshot);
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "TofeMusic: playlist listener threw on onStarted", e);
                }
            }
        });
    }

    private void fireSongChanged(PlaylistSnapshot snapshot) {
        onOwnerThread(() -> {
            for (PlaylistListener listener : listeners) {
                try {
                    listener.onSongChanged(snapshot);
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "TofeMusic: playlist listener threw on onSongChanged", e);
                }
            }
        });
    }

    private void fireStopped(PlaylistSnapshot snapshot) {
        onOwnerThread(() -> {
            for (PlaylistListener listener : listeners) {
                try {
                    listener.onStopped(snapshot);
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "TofeMusic: playlist listener threw on onStopped", e);
                }
            }
        });
    }

    private void fireError(PlaylistSnapshot snapshot, String reasonKey) {
        onOwnerThread(() -> {
            for (PlaylistListener listener : listeners) {
                try {
                    listener.onError(snapshot, reasonKey);
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "TofeMusic: playlist listener threw on onError", e);
                }
            }
        });
    }

    private double positionOf(UUID playerId) {
        Optional<PlaybackSession> session = engine.getSession(playerId);
        return session.map(PlaybackSession::getPositionTicks).orElse(0.0);
    }

    private String resolveSongId(String typed) {
        String songId = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
        for (String candidate : engine.listSongs()) {
            if (candidate.equals(songId)) {
                return candidate;
            }
        }
        String stripped = stripKnownExtension(songId);
        if (!stripped.equals(songId)) {
            for (String candidate : engine.listSongs()) {
                if (candidate.equals(stripped)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** Only real song extensions are stripped; dots inside a song name are preserved. */
    private static String stripKnownExtension(String songId) {
        int dot = songId.lastIndexOf('.');
        if (dot > 0 && SONG_EXTENSIONS.contains(songId.substring(dot + 1))) {
            return songId.substring(0, dot);
        }
        return songId;
    }

    /**
     * Normalizes a song id for duplicate comparison using the same rules as the
     * song library: trim, lowercase, and drop a known trailing extension, so
     * {@code Bad Apple}, {@code bad apple} and {@code bad apple.nbs} compare
     * equal while {@code Mr. Sandman} keeps its dot.
     */
    private static String canonicalSongId(String songId) {
        String id = songId == null ? "" : songId.trim().toLowerCase(Locale.ROOT);
        return stripKnownExtension(id);
    }

    /** Owner-bound view: every CRUD call targets one player's personal playlists. */
    private final class OwnerView implements PlaylistAPI {

        private final UUID owner;

        private OwnerView(UUID owner) {
            this.owner = owner;
        }

        @Override
        public CompletableFuture<PlaylistResult> create(String name) {
            return createFor(owner, name);
        }

        @Override
        public CompletableFuture<PlaylistResult> delete(String name) {
            return deleteFor(owner, name);
        }

        @Override
        public CompletableFuture<PlaylistResult> rename(String from, String to) {
            return renameFor(owner, from, to);
        }

        @Override
        public CompletableFuture<PlaylistResult> addSong(String name, String songId) {
            return addSongFor(owner, name, songId);
        }

        @Override
        public CompletableFuture<PlaylistResult> removeSong(String name, int position) {
            return removeSongFor(owner, name, position);
        }

        @Override
        public CompletableFuture<PlaylistResult> clear(String name) {
            return clearFor(owner, name);
        }

        @Override
        public CompletableFuture<PlaylistResult> setSongs(String name, List<String> orderedIds) {
            return setSongsFor(owner, name, orderedIds);
        }

        @Override
        public CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat) {
            return setRepeatFor(owner, name, repeat);
        }

        @Override
        public CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle) {
            return setShuffleFor(owner, name, shuffle);
        }

        @Override
        public CompletableFuture<PlaylistResult> list() {
            return listFor(owner);
        }

        @Override
        public List<String> playlistNames() {
            return playlistNamesFor(owner);
        }

        @Override
        public CompletableFuture<PlaylistResult> show(String name) {
            return showFor(owner, name);
        }

        @Override
        public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
            return PlaylistCoordinator.this.getActive(playerId);
        }

        @Override
        public CompletableFuture<PlaylistResult> start(UUID playerId, String name) {
            return startFor(playerId, owner, name);
        }

        @Override
        public CompletableFuture<PlaylistResult> startAt(UUID playerId, String name, int index) {
            return startAtFor(playerId, owner, name, index);
        }

        @Override
        public CompletableFuture<PlaylistResult> stop(UUID playerId) {
            return PlaylistCoordinator.this.stop(playerId);
        }

        @Override
        public CompletableFuture<PlaylistResult> pause(UUID playerId) {
            return PlaylistCoordinator.this.pause(playerId);
        }

        @Override
        public CompletableFuture<PlaylistResult> resume(UUID playerId) {
            return PlaylistCoordinator.this.resume(playerId);
        }

        @Override
        public CompletableFuture<PlaylistResult> next(UUID playerId) {
            return PlaylistCoordinator.this.next(playerId);
        }

        @Override
        public CompletableFuture<PlaylistResult> previous(UUID playerId) {
            return PlaylistCoordinator.this.previous(playerId);
        }

        @Override
        public void addListener(PlaylistListener listener) {
            PlaylistCoordinator.this.addListener(listener);
        }

        @Override
        public void removeListener(PlaylistListener listener) {
            PlaylistCoordinator.this.removeListener(listener);
        }

        @Override
        public PlaylistAPI forPlayer(UUID playerId) {
            return PlaylistCoordinator.this.forPlayer(playerId);
        }
    }

    private static CompletableFuture<PlaylistResult> completed(PlaylistResult result) {
        return CompletableFuture.completedFuture(result);
    }
}
