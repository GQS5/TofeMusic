package com.tofemusic.modules.group;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.core.storage.YamlStore;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the Default Music system of the Group module: assignment resolution,
 * the per-player sequential default playlist, transitions to and from region
 * sources, and persistence through the shared {@link YamlStore}.
 *
 * <h2>Precedence</h2>
 * Region music (a Music Disco region with a playlist) always wins. A silent
 * region suppresses everything. Otherwise the world assignment overrides the
 * global assignment; with neither, the player hears nothing outside regions.
 * A region <em>without</em> a playlist keeps the default soundtrack running.
 *
 * <h2>Ownership</h2>
 * This manager only ever starts or stops default sources. Region sessions stay
 * owned by {@link GroupSessionManager}; the manager observes membership, gates
 * a region's start until the default faded out, and resumes the default after
 * the region source has stopped.
 *
 * <h2>Threading</h2>
 * Membership and player work is serialized onto the player's entity thread
 * ({@link TransitionScheduler}); playlist resolution is asynchronous and every
 * completion carries a per-player token so a late answer is discarded. Engine
 * calls use {@link MusicEngineService}'s thread-safe contract. Player objects
 * are only touched on their entity thread - never in a storage callback.
 */
public final class DefaultMusicManager implements DefaultMusicService, PlaybackListener,
        GroupListener, GroupSessionManager.MembershipObserver, AutoCloseable {

    public static final String ROOT = "default-music";
    static final String GLOBAL_PATH = ROOT + ".global";
    static final String WORLDS_PATH = ROOT + ".worlds";
    static final String FADE_PATH = ROOT + ".fade-millis";
    static final String REPEAT_PATH = ROOT + ".repeat";

    private final MusicEngineService engine;
    private final PlaylistAPI playlists;
    private final GroupRegionManager regions;
    private final GroupSessionManager sessions;
    private final PlatformScheduler scheduler;
    private final TransitionScheduler playerScheduler;
    private final Supplier<Collection<? extends Player>> onlinePlayers;
    private final Logger logger;
    private final DefaultMusicResolver resolver = new DefaultMusicResolver();
    private final MusicTransitionCoordinator transitions;

    private final Object dataLock = new Object();
    private DefaultMusicAssignment assignment = DefaultMusicAssignment.empty();
    private DefaultMusicConfig config;
    private YamlStore store;
    private boolean writable = true;
    private boolean loaded;
    private volatile boolean closed;

    private final Map<UUID, DefaultPlaybackSession> sessionsByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> tokens = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> worlds = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> tracked = ConcurrentHashMap.newKeySet();
    private final List<DefaultMusicListener> listeners = new CopyOnWriteArrayList<>();

    public DefaultMusicManager(MusicEngineService engine, PlaylistAPI playlists,
                               GroupRegionManager regions, GroupSessionManager sessions,
                               PlatformScheduler scheduler,
                               Supplier<Collection<? extends Player>> onlinePlayers,
                               DefaultMusicConfig initialConfig, Logger logger) {
        this(engine, playlists, regions, sessions, scheduler, onlinePlayers, initialConfig,
                logger, null);
    }

    /**
     * @param playerScheduler test seam for per-player transition work; null
     *                        uses the platform entity scheduler
     */
    public DefaultMusicManager(MusicEngineService engine, PlaylistAPI playlists,
                               GroupRegionManager regions, GroupSessionManager sessions,
                               PlatformScheduler scheduler,
                               Supplier<Collection<? extends Player>> onlinePlayers,
                               DefaultMusicConfig initialConfig, Logger logger,
                               TransitionScheduler playerScheduler) {
        this.engine = engine;
        this.playlists = playlists;
        this.regions = regions;
        this.sessions = sessions;
        this.scheduler = scheduler;
        this.onlinePlayers = onlinePlayers == null ? List::of : onlinePlayers;
        this.config = initialConfig == null ? DefaultMusicConfig.defaults() : initialConfig;
        this.logger = logger;
        this.playerScheduler = playerScheduler != null ? playerScheduler
                : new EntityTransitionScheduler(scheduler, this.onlinePlayers);
        this.transitions = new MusicTransitionCoordinator(engine, this.playerScheduler,
                this::fadeMillis, logger);
        this.transitions.addListener(state -> {
            for (DefaultMusicListener listener : listeners) {
                try {
                    listener.onSourceChanged(state);
                } catch (RuntimeException e) {
                    warn("default music listener threw", e);
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // Developer API: assignments
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<DefaultMusicResult> setGlobalPlaylist(String playlist) {
        String name = DefaultMusicAssignment.normalize(playlist);
        if (name == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        return validate(name).thenCompose(refusal -> {
            if (refusal != null) {
                return completed(refusal);
            }
            DefaultMusicAssignment previous;
            synchronized (dataLock) {
                DefaultMusicResult refused = writeRefusalLocked();
                if (refused != null) {
                    return completed(refused);
                }
                previous = assignment;
                assignment = assignment.withGlobal(name);
            }
            return persist(data -> data.set(GLOBAL_PATH, name),
                    () -> restoreAssignment(a -> Objects.equals(a.globalPlaylist(), name),
                            a -> withGlobalValue(a, previous.globalPlaylist())));
        });
    }

    @Override
    public CompletableFuture<DefaultMusicResult> clearGlobalPlaylist() {
        DefaultMusicAssignment previous;
        synchronized (dataLock) {
            if (assignment.globalPlaylist() == null) {
                return completed(applied());
            }
            DefaultMusicResult refusal = writeRefusalLocked();
            if (refusal != null) {
                return completed(refusal);
            }
            previous = assignment;
            assignment = assignment.withoutGlobal();
        }
        return persist(data -> data.set(GLOBAL_PATH, null),
                () -> restoreAssignment(a -> a.globalPlaylist() == null,
                        a -> withGlobalValue(a, previous.globalPlaylist())));
    }

    @Override
    public CompletableFuture<DefaultMusicResult> setWorldPlaylist(UUID worldId, String playlist) {
        if (worldId == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "world"));
        }
        String name = DefaultMusicAssignment.normalize(playlist);
        if (name == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "playlist"));
        }
        return validate(name).thenCompose(refusal -> {
            if (refusal != null) {
                return completed(refusal);
            }
            DefaultMusicAssignment previous;
            synchronized (dataLock) {
                DefaultMusicResult refused = writeRefusalLocked();
                if (refused != null) {
                    return completed(refused);
                }
                previous = assignment;
                assignment = assignment.withWorld(worldId, name);
            }
            return persist(data -> data.set(WORLDS_PATH + "." + worldId, name),
                    () -> restoreAssignment(a -> Objects.equals(a.worldPlaylists().get(worldId), name),
                            a -> withWorldValue(a, worldId, previous.worldPlaylists().get(worldId))));
        });
    }

    @Override
    public CompletableFuture<DefaultMusicResult> clearWorldPlaylist(UUID worldId) {
        if (worldId == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "world"));
        }
        DefaultMusicAssignment previous;
        synchronized (dataLock) {
            if (!assignment.worldPlaylists().containsKey(worldId)) {
                return completed(applied());
            }
            DefaultMusicResult refusal = writeRefusalLocked();
            if (refusal != null) {
                return completed(refusal);
            }
            previous = assignment;
            assignment = assignment.withoutWorld(worldId);
        }
        return persist(data -> data.set(WORLDS_PATH + "." + worldId, null),
                () -> restoreAssignment(a -> !a.worldPlaylists().containsKey(worldId),
                        a -> withWorldValue(a, worldId, previous.worldPlaylists().get(worldId))));
    }

    @Override
    public CompletableFuture<DefaultMusicResult> setFadeMillis(long fadeMillis) {
        DefaultMusicConfig previous;
        long stored;
        synchronized (dataLock) {
            DefaultMusicResult refusal = writeRefusalLocked();
            if (refusal != null) {
                return completed(refusal);
            }
            previous = config;
            config = config.withFadeMillis(fadeMillis);
            stored = config.fadeMillis();
        }
        return persist(data -> data.set(FADE_PATH, stored),
                () -> restoreConfig(c -> c.fadeMillis() == stored, c -> c.withFadeMillis(previous.fadeMillis())));
    }

    @Override
    public CompletableFuture<DefaultMusicResult> setRepeat(RepeatMode repeat) {
        if (repeat == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "repeat"));
        }
        DefaultMusicConfig previous;
        synchronized (dataLock) {
            DefaultMusicResult refusal = writeRefusalLocked();
            if (refusal != null) {
                return completed(refusal);
            }
            previous = config;
            config = config.withRepeat(repeat);
        }
        for (DefaultPlaybackSession session : sessionsByPlayer.values()) {
            session.setRepeat(repeat);
        }
        return persist(data -> data.set(REPEAT_PATH, repeat.name()), () -> {
            if (!restoreConfig(c -> c.repeat() == repeat, c -> c.withRepeat(previous.repeat()))) {
                return;
            }
            for (DefaultPlaybackSession session : sessionsByPlayer.values()) {
                session.setRepeat(previous.repeat());
            }
        });
    }

    @Override
    public CompletableFuture<DefaultMusicResult> requestTransition(UUID playerId) {
        if (playerId == null) {
            return completed(rejected(DefaultMusicResult.Reason.INVALID_ARGUMENT, "player"));
        }
        tracked.add(playerId);
        playerScheduler.run(playerId, () -> reconcile(playerId), () -> retire(playerId));
        return completed(new DefaultMusicResult.TransitionRequested(playerId,
                transitions.snapshot(playerId)));
    }

    @Override
    public DefaultMusicAssignment assignments() {
        synchronized (dataLock) {
            return assignment;
        }
    }

    @Override
    public DefaultMusicConfig config() {
        synchronized (dataLock) {
            return config;
        }
    }

    @Override
    public DefaultMusicResolver.Resolution resolve(UUID worldId) {
        return resolver.resolve(worldId, assignments());
    }

    @Override
    public Optional<PlayerMusicSourceState> currentSource(UUID playerId) {
        if (playerId == null || !transitions.isTracked(playerId)) {
            return Optional.empty();
        }
        return Optional.of(transitions.snapshot(playerId));
    }

    @Override
    public void addListener(DefaultMusicListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    @Override
    public void removeListener(DefaultMusicListener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------

    public void attach(YamlStore store) {
        synchronized (dataLock) {
            this.store = store;
        }
    }

    public boolean isLoaded() {
        synchronized (dataLock) {
            return loaded;
        }
    }

    public boolean isWritable() {
        synchronized (dataLock) {
            return writable;
        }
    }

    /**
     * Applies an already-read configuration (call on the main thread after the
     * asynchronous read). Invalid entries are reported and skipped but kept in
     * the file; a structurally broken section disables saving instead of
     * overwriting the admin's data.
     */
    public void applyLoaded(YamlConfiguration data) {
        DefaultMusicAssignment loadedAssignment = DefaultMusicAssignment.empty();
        DefaultMusicConfig loadedConfig = config();
        boolean canWrite = true;

        if (data != null && data.isConfigurationSection(ROOT)) {
            ConfigurationSection root = data.getConfigurationSection(ROOT);
            if (root.isString("global")) {
                loadedAssignment = loadedAssignment.withGlobal(root.getString("global"));
            } else if (root.contains("global")) {
                canWrite = false;
                logger.severe("TofeMusic: " + GLOBAL_PATH + " is not a playlist name - default "
                        + "music storage is left untouched and saving is disabled");
            }
            if (root.isConfigurationSection("worlds")) {
                ConfigurationSection worldsSection = root.getConfigurationSection("worlds");
                for (String key : worldsSection.getKeys(false)) {
                    String playlist = worldsSection.getString(key);
                    UUID worldId;
                    try {
                        worldId = UUID.fromString(key);
                    } catch (IllegalArgumentException invalid) {
                        logger.warning("TofeMusic: default music world key '" + key
                                + "' is not a world UUID - entry kept in the file but not loaded");
                        continue;
                    }
                    if (playlist == null || playlist.isBlank()) {
                        logger.warning("TofeMusic: default music world '" + key
                                + "' has no playlist - entry kept in the file but not loaded");
                        continue;
                    }
                    loadedAssignment = loadedAssignment.withWorld(worldId, playlist);
                }
            } else if (root.contains("worlds")) {
                canWrite = false;
                logger.severe("TofeMusic: " + WORLDS_PATH + " is not a map - default music "
                        + "storage is left untouched and saving is disabled");
            }
            long fade = root.contains("fade-millis")
                    ? root.getLong("fade-millis") : loadedConfig.fadeMillis();
            RepeatMode repeat = loadedConfig.repeat();
            String repeatText = root.getString("repeat");
            if (repeatText != null) {
                RepeatMode parsed = DefaultMusicConfig.parseRepeat(repeatText);
                if (parsed != null) {
                    repeat = parsed;
                } else {
                    logger.warning("TofeMusic: unknown default music repeat mode '" + repeatText
                            + "' - keeping " + repeat);
                }
            }
            loadedConfig = new DefaultMusicConfig(fade, repeat);
        } else if (data != null && data.contains(ROOT)) {
            canWrite = false;
            logger.severe("TofeMusic: " + ROOT + " is not a map - default music storage is "
                    + "left untouched and saving is disabled");
        }

        synchronized (dataLock) {
            assignment = loadedAssignment;
            config = loadedConfig;
            writable = canWrite;
            loaded = true;
        }
        fireAssignmentsChanged();
    }

    /**
     * Applies defaults without storage (headless tests or a module without a
     * storage backend).
     */
    public void applyDefaults() {
        synchronized (dataLock) {
            loaded = true;
        }
    }

    private CompletableFuture<DefaultMusicResult> persist(Consumer<YamlConfiguration> mutation,
                                                          Runnable rollback) {
        YamlStore target;
        synchronized (dataLock) {
            target = store;
        }
        if (target == null) {
            fireAssignmentsChanged();
            refreshAllAsync();
            return completed(applied());
        }
        return target.updateAsync(mutation).thenApply(save -> {
            if (!save.saved()) {
                rollback.run();
                return rejected(DefaultMusicResult.Reason.STORAGE_FAILURE,
                        String.valueOf(save.cause()));
            }
            fireAssignmentsChanged();
            refreshAllAsync();
            return applied();
        });
    }

    /**
     * Must hold {@code dataLock}. Refuses a change before the stored file was
     * loaded (it would be applied to empty data and could replace the file) and
     * while the file is unwritable.
     */
    private DefaultMusicResult writeRefusalLocked() {
        if (store != null && !loaded) {
            return rejected(DefaultMusicResult.Reason.NOT_READY, "default music storage is still loading");
        }
        if (!writable) {
            return rejected(DefaultMusicResult.Reason.STORAGE_FAILURE, "assignment storage is not writable");
        }
        return null;
    }

    /**
     * Undoes one failed change, and only while that change is still in place:
     * a later successful change to the same key is never reverted.
     */
    private void restoreAssignment(Predicate<DefaultMusicAssignment> stillOurs,
                                   UnaryOperator<DefaultMusicAssignment> undo) {
        synchronized (dataLock) {
            if (stillOurs.test(assignment)) {
                assignment = undo.apply(assignment);
            }
        }
    }

    private boolean restoreConfig(Predicate<DefaultMusicConfig> stillOurs, UnaryOperator<DefaultMusicConfig> undo) {
        synchronized (dataLock) {
            if (!stillOurs.test(config)) {
                return false;
            }
            config = undo.apply(config);
            return true;
        }
    }

    private static DefaultMusicAssignment withGlobalValue(DefaultMusicAssignment assignment, String global) {
        return global == null ? assignment.withoutGlobal() : assignment.withGlobal(global);
    }

    private static DefaultMusicAssignment withWorldValue(DefaultMusicAssignment assignment, UUID worldId,
                                                         String playlist) {
        return playlist == null ? assignment.withoutWorld(worldId) : assignment.withWorld(worldId, playlist);
    }

    // ------------------------------------------------------------------
    // Runtime refresh
    // ------------------------------------------------------------------

    /** Re-evaluates every online player on the main/global thread. */
    public void refreshAllAsync() {
        if (closed) {
            return;
        }
        scheduler.runOnMain(() -> refreshAll(onlinePlayers.get()));
    }

    /** Re-evaluates every online player (scheduling per-player work on entities). */
    public void refreshAll(Collection<? extends Player> online) {
        if (closed || online == null) {
            return;
        }
        for (Player player : online) {
            UUID playerId = player.getUniqueId();
            scheduler.runOnEntity(player, () -> {
                if (closed || !player.isOnline()) {
                    return;
                }
                tracked.add(playerId);
                worlds.put(playerId, player.getWorld().getUID());
                reconcile(playerId);
            }, () -> retire(playerId));
        }
    }

    // ------------------------------------------------------------------
    // Group membership observer
    // ------------------------------------------------------------------

    /**
     * Gate used by {@link GroupSessionManager} before a region source starts:
     * fades the default soundtrack out and completes once its engine session
     * is gone. Never touches the region session itself.
     */
    public CompletableFuture<Void> prepareRegionStart(UUID playerId, GroupRegion region) {
        if (closed || playerId == null) {
            return CompletableFuture.completedFuture(null);
        }
        return transitions.prepareRegion(playerId);
    }

    @Override
    public void onMembershipChanged(UUID playerId, UUID worldId, GroupRegion region,
                                    boolean regionSourceStopping) {
        if (closed || playerId == null) {
            return;
        }
        tracked.add(playerId);
        if (worldId != null) {
            worlds.put(playerId, worldId);
        }
        if (region != null) {
            if (region.silent()) {
                transitions.toSilence(playerId, true);
                return;
            }
            if (region.playlist() != null) {
                transitions.regionIntent(playerId, region.name());
                return;
            }
        }
        if (regionSourceStopping) {
            // The region source is still stopping; onRegionSourceStopped resumes
            // the default afterwards so a late stop can never kill it.
            return;
        }
        playerScheduler.run(playerId, () -> reconcile(playerId), () -> retire(playerId));
    }

    @Override
    public void onRegionSourceStopped(UUID playerId, String regionName) {
        if (closed || playerId == null) {
            return;
        }
        playerScheduler.run(playerId, () -> {
            if (!tracked.contains(playerId)) {
                return;
            }
            transitions.regionSourceStopped(playerId, regionName);
            GroupRegion current = currentRegion(playerId);
            if (current == null || (!current.silent() && current.playlist() == null)) {
                reconcile(playerId);
            }
        }, () -> retire(playerId));
    }

    @Override
    public void onPlayerQuit(UUID playerId) {
        retire(playerId);
    }

    private void retire(UUID playerId) {
        if (playerId == null) {
            return;
        }
        tracked.remove(playerId);
        worlds.remove(playerId);
        tokens.merge(playerId, 1L, Long::sum);
        DefaultPlaybackSession session = sessionsByPlayer.remove(playerId);
        if (session != null) {
            session.stop();
        }
        transitions.playerQuit(playerId);
    }

    // ------------------------------------------------------------------
    // Group events
    // ------------------------------------------------------------------

    @Override
    public void onRegionSaved(GroupRegion region) {
        refreshAllAsync();
    }

    @Override
    public void onRegionDeleted(String name) {
        refreshAllAsync();
    }

    // ------------------------------------------------------------------
    // Playback events
    // ------------------------------------------------------------------

    @Override
    public void onFinish(PlaybackSession finished) {
        if (finished == null || finished.getPlayerId() == null || finished.getId() == null) {
            return;
        }
        DefaultPlaybackSession session = sessionsByPlayer.get(finished.getPlayerId());
        if (session != null) {
            session.handleFinish(finished.getId());
        }
    }

    @Override
    public void onStop(PlaybackSession stopped) {
        if (stopped == null || stopped.getPlayerId() == null || stopped.getId() == null) {
            return;
        }
        DefaultPlaybackSession session = sessionsByPlayer.get(stopped.getPlayerId());
        if (session != null) {
            session.handleEngineStop(stopped.getId());
        }
    }

    // ------------------------------------------------------------------
    // Reconciliation
    // ------------------------------------------------------------------

    /**
     * Resolves the source a player should own right now. Must run on the
     * player's entity thread (or a serialized test equivalent).
     */
    private void reconcile(UUID playerId) {
        if (closed) {
            return;
        }
        GroupRegion region = currentRegion(playerId);
        UUID worldId = region != null ? region.worldId() : worlds.get(playerId);
        if (region != null) {
            if (region.silent()) {
                transitions.toSilence(playerId, true);
                return;
            }
            if (region.playlist() != null) {
                transitions.regionIntent(playerId, region.name());
                return;
            }
        }
        long token = tokens.merge(playerId, 1L, Long::sum);
        resolvePlayable(worldId).thenAccept(outcome -> playerScheduler.run(playerId, () -> {
            if (closed || token != tokens.getOrDefault(playerId, 0L)) {
                return;
            }
            GroupRegion current = currentRegion(playerId);
            if (current != null && (current.silent() || current.playlist() != null)) {
                return; // membership changed while resolving: the newer path owns it
            }
            switch (outcome) {
                case Playable playable -> {
                    if (playable.warning() != null) {
                        reportProblem(playerId, playable.warning());
                    }
                    transitions.toDefault(playerId, playable.playlist(),
                            () -> createSource(playerId, playable.playlist(), playable.songs()));
                }
                case Failed failed -> {
                    reportProblem(playerId, "default playlist '" + failed.playlist()
                            + "' could not be played: " + failed.reason());
                    transitions.toSilence(playerId, true);
                }
                case Silent ignored -> transitions.toSilence(playerId, true);
            }
        }, () -> retire(playerId)));
    }

    private GroupRegion currentRegion(UUID playerId) {
        return sessions.regionOf(playerId).flatMap(regions::find).orElse(null);
    }

    private MusicTransitionCoordinator.DefaultSource createSource(UUID playerId, String playlist,
                                                                  List<String> songs) {
        DefaultPlaybackSession session = new DefaultPlaybackSession(playerId, playlist, songs,
                config().repeat(), engine, logger,
                message -> reportProblem(playerId, message),
                ended -> {
                    sessionsByPlayer.remove(playerId, ended);
                    transitions.sourceEnded(playerId, ended);
                });
        sessionsByPlayer.put(playerId, session);
        session.start();
        return session;
    }

    private CompletableFuture<PlaybackResolution> resolvePlayable(UUID worldId) {
        DefaultMusicResolver.Resolution resolution = resolver.resolve(worldId, assignments());
        if (!resolution.hasPlaylist()) {
            return CompletableFuture.completedFuture(new Silent());
        }
        String playlist = resolution.playlist();
        return loadSongs(playlist).thenCompose(first -> {
            if (first.ok()) {
                return CompletableFuture.completedFuture(new Playable(playlist, first.songs(), null));
            }
            if (resolution.origin() == DefaultMusicResolver.Origin.WORLD) {
                String global = assignments().globalPlaylist();
                if (global != null && !global.equals(playlist)) {
                    String warning = "world default '" + playlist + "' could not be played ("
                            + first.describe() + "); using the global default '" + global + "'";
                    return loadSongs(global).thenApply(second -> second.ok()
                            ? new Playable(global, second.songs(), warning)
                            : new Failed(global, second.describe()
                            + "; world default '" + playlist + "': " + first.describe()));
                }
            }
            return CompletableFuture.completedFuture(new Failed(playlist, first.describe()));
        });
    }

    private CompletableFuture<SongLoad> loadSongs(String playlist) {
        if (playlist == null || playlist.isBlank()) {
            return CompletableFuture.completedFuture(SongLoad.failed(LoadFailure.NOT_FOUND));
        }
        CompletableFuture<PlaylistResult> shown;
        try {
            shown = playlists.show(playlist);
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(SongLoad.failed(LoadFailure.STORAGE));
        }
        if (shown == null) {
            return CompletableFuture.completedFuture(SongLoad.failed(LoadFailure.STORAGE));
        }
        return shown.handle((result, error) -> {
            if (error != null) {
                return SongLoad.failed(LoadFailure.STORAGE);
            }
            return switch (result) {
                case PlaylistResult.Shown(var snapshot) -> {
                    List<String> songs = snapshot.getEffectiveOrder();
                    yield songs.isEmpty() ? SongLoad.failed(LoadFailure.EMPTY) : SongLoad.ok(songs);
                }
                case PlaylistResult.NotFound(String missing) -> SongLoad.failed(LoadFailure.NOT_FOUND);
                default -> SongLoad.failed(LoadFailure.STORAGE);
            };
        });
    }

    private CompletableFuture<DefaultMusicResult> validate(String playlist) {
        return loadSongs(playlist).thenApply(load -> switch (load.failure()) {
            case null -> null;
            case NOT_FOUND -> rejected(DefaultMusicResult.Reason.PLAYLIST_NOT_FOUND, playlist);
            case EMPTY -> rejected(DefaultMusicResult.Reason.PLAYLIST_EMPTY, playlist);
            case STORAGE -> rejected(DefaultMusicResult.Reason.STORAGE_FAILURE, playlist);
        });
    }

    // ------------------------------------------------------------------
    // Events and helpers
    // ------------------------------------------------------------------

    private void fireAssignmentsChanged() {
        DefaultMusicAssignment snapshot = assignments();
        DefaultMusicConfig current = config();
        for (DefaultMusicListener listener : listeners) {
            try {
                listener.onAssignmentsChanged(snapshot, current);
            } catch (RuntimeException e) {
                warn("default music listener threw", e);
            }
        }
    }

    private void reportProblem(UUID playerId, String message) {
        for (DefaultMusicListener listener : listeners) {
            try {
                listener.onPlaybackProblem(playerId, message);
            } catch (RuntimeException e) {
                warn("default music listener threw", e);
            }
        }
    }

    private long fadeMillis() {
        return config().fadeMillis();
    }

    private DefaultMusicResult applied() {
        return new DefaultMusicResult.Applied(assignments(), config());
    }

    private static DefaultMusicResult rejected(DefaultMusicResult.Reason reason, String detail) {
        return new DefaultMusicResult.Rejected(reason, detail);
    }

    private static CompletableFuture<DefaultMusicResult> completed(DefaultMusicResult result) {
        return CompletableFuture.completedFuture(result);
    }

    private void warn(String message, Throwable error) {
        if (logger != null) {
            logger.log(Level.WARNING, "TofeMusic: " + message, error);
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /** Cancels every default source and transition. Region sources stay Group-owned. */
    public void shutdown() {
        if (closed) {
            return;
        }
        closed = true;
        transitions.shutdown();
        for (DefaultPlaybackSession session : List.copyOf(sessionsByPlayer.values())) {
            session.stop();
        }
        sessionsByPlayer.clear();
        tokens.clear();
        worlds.clear();
        tracked.clear();
    }

    @Override
    public void close() {
        shutdown();
    }

    // ------------------------------------------------------------------
    // Internal value types
    // ------------------------------------------------------------------

    private sealed interface PlaybackResolution permits Playable, Failed, Silent {
    }

    private record Playable(String playlist, List<String> songs, String warning)
            implements PlaybackResolution {
    }

    private record Failed(String playlist, String reason) implements PlaybackResolution {
    }

    private record Silent() implements PlaybackResolution {
    }

    private enum LoadFailure {
        NOT_FOUND,
        EMPTY,
        STORAGE
    }

    private record SongLoad(List<String> songs, LoadFailure failure) {

        static SongLoad ok(List<String> songs) {
            return new SongLoad(List.copyOf(songs), null);
        }

        static SongLoad failed(LoadFailure failure) {
            return new SongLoad(List.of(), failure);
        }

        boolean ok() {
            return failure == null && !songs.isEmpty();
        }

        String describe() {
            return switch (failure) {
                case NOT_FOUND -> "playlist not found";
                case EMPTY -> "playlist is empty";
                case STORAGE -> "playlist storage could not read it";
                case null -> "ok";
            };
        }
    }
}
