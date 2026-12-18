package com.tofemusic.gui;

import com.tofemusic.api.CacheStats;
import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.render.MenuPageDiff;
import com.tofemusic.gui.view.MainMenuView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.gui.view.QueueData;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.gui.view.SettingsCategoryView;
import com.tofemusic.gui.view.SettingsData;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsData;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsData;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.gui.view.ViewRequest;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.stats.StatsAPI;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.lang.reflect.Proxy;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shared headless harness for GUI flow tests: direct scheduler, fake API
 * surfaces, page seeding and bar-diff assertions. No Bukkit server is needed.
 */
final class GuiTestSupport {

    static final Messages MESSAGES = Messages.defaults();
    static final GuiSettings SETTINGS = new GuiSettings(true, GuiOverlayStyle.ACTIONBAR, 5000, 36);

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

    private GuiTestSupport() {
    }

    static List<String> thirtySongs() {
        List<String> names = new ArrayList<>(30);
        for (int i = 0; i < 30; i++) {
            names.add("song-" + i);
        }
        return names;
    }

    static Song song(String id) {
        return new Song(id, new SongMetadata("", "Zun", "", "", 10, 4, false, 0, 0, 5),
                TempoMap.constant(10), 1000, List.of(), List.of());
    }

    static PlaybackSession session(UUID playerId, String songId, double positionTicks, PlaybackState state) {
        return new PlaybackSession(UUID.randomUUID(), playerId, song(songId), LoopPolicy.disabled(),
                0, state, positionTicks, 0);
    }

    static PlaylistSnapshot snapshot(UUID playerId, String songId, PlaybackState state,
                                     PlaylistRepeat repeat, boolean shuffle) {
        return new PlaylistSnapshot(playerId, "Roadtrip", 0, List.of(songId, "second"), songId,
                repeat, shuffle, state, 0);
    }

    /** Renders a real page for the view and attaches it to the GUI with a no-op inventory. */
    static MenuPage seed(PlayerGui gui, String viewId) {
        MenuPage page = pageFor(viewId);
        gui.setView(viewId);
        gui.setPage(page.page());
        gui.stack().push(viewId);
        gui.setCurrentPage(page);
        Inventory inv = noopInventory();
        gui.setInventory(inv);
        gui.setRenderedInventory(inv);
        return page;
    }

    static MenuPage pageFor(String viewId) {
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        return switch (viewId) {
            case "songs" -> new SongsView().render(MESSAGES, new ViewRequest("songs", 2, 36, perms,
                    SongsData.of(thirtySongs(), Map.of(), null, Set.of(), false)));
            case "settings" -> new SettingsView().render(MESSAGES, new ViewRequest("settings", 1, 36,
                    perms, SettingsData.of(PlayerSettings.defaults())));
            case "settings-category" -> new SettingsCategoryView().render(MESSAGES,
                    new ViewRequest("settings-category", 1, 36, perms,
                            SettingsData.of(PlayerSettings.defaults(), SettingsCategory.AUDIO)));
            case "stats" -> new StatsView().render(MESSAGES, new ViewRequest("stats", 1, 36, perms,
                    StatsData.of(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0)));
            case "now-playing" -> new NowPlayingView().render(MESSAGES,
                    new ViewRequest("now-playing", 1, 36, perms, SongsData.empty(),
                            QueueData.empty(),
                            StatsData.of(PlayerStats.empty(), null, null, PlaybackState.STOPPED, 0, 0),
                            SettingsData.of(PlayerSettings.defaults())));
            default -> new MainMenuView().render(MESSAGES, new ViewRequest("main", 1, 36, perms));
        };
    }

    /** A player proxy that fails the test if the inventory is ever re-opened. */
    static Player strictPlayer(UUID id) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (target, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId":
                            return id;
                        case "isOnline":
                            return true;
                        case "openInventory":
                            throw new AssertionError("a live refresh must never re-open the inventory");
                        default:
                            Class<?> returnType = method.getReturnType();
                            if (returnType == boolean.class) {
                                return false;
                            }
                            if (returnType == int.class || returnType == long.class) {
                                return 0;
                            }
                            if (returnType == double.class || returnType == float.class) {
                                return 0.0;
                            }
                            return null;
                    }
                });
    }

    /** A benign inventory proxy: nothing may be written to it headlessly. */
    static Inventory noopInventory() {
        return (Inventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class},
                (proxy, method, args) -> {
                    if ("setItem".equals(method.getName())) {
                        throw new AssertionError("a live refresh must not write inventory slots headlessly "
                                + "- the write decision is covered by assertOnlyBarSlotsChange");
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class || returnType == long.class) {
                        return 0;
                    }
                    return null;
                });
    }

    /**
     * The refresh must stay a partial diff and rewrite exactly the expected
     * slots, all inside the player bar.
     */
    static void assertOnlyBarSlotsChange(MenuPage before, MenuPage after, int... expected) {
        assertTrue(MenuPageDiff.isDiffable(before, after),
                "a live refresh must stay a partial diff, not a full re-render");
        List<Integer> changed = MenuPageDiff.changedSlots(before, after);
        assertEquals(expected.length, changed.size(), "exactly the expected slots must change, got " + changed);
        for (int e : expected) {
            assertTrue(changed.contains(e), "expected slot " + e + " rewritten, got " + changed);
        }
        for (int slot : changed) {
            assertTrue(slot >= Slots.BAR_FIRST && slot <= Slots.BAR_LAST,
                    "only the player bar may change, got slot " + slot);
        }
    }

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    static final class FakeMusicAPI implements MusicAPI {

        final Map<UUID, PlaybackSession> sessions = new HashMap<>();
        final List<PlaybackListener> listeners = new ArrayList<>();
        CompletableFuture<Optional<PlaybackSession>> asyncSession;
        List<String> songs = List.of();
        Map<String, Song> library = Map.of();
        RepeatMode repeat = RepeatMode.NONE;
        String playedSong;
        boolean playedLoop;
        /** When set, every metadata load waits on this future (stale-render tests). */
        CompletableFuture<SongLoadResult> pendingLoad;

        void put(UUID playerId, PlaybackSession session) {
            if (session == null) {
                sessions.remove(playerId);
            } else {
                sessions.put(playerId, session);
            }
        }

        void fireStart(PlaybackSession session) {
            listeners.forEach(listener -> listener.onStart(session));
        }

        @Override
        public Optional<PlaybackSession> getSession(UUID playerId) {
            return Optional.ofNullable(sessions.get(playerId));
        }

        @Override
        public CompletableFuture<Optional<PlaybackSession>> getSessionAsync(UUID playerId) {
            if (asyncSession != null) {
                return asyncSession;
            }
            return MusicAPI.super.getSessionAsync(playerId);
        }

        @Override
        public CompletableFuture<SongLoadResult> loadSong(String songName) {
            if (pendingLoad != null) {
                return pendingLoad;
            }
            Song loaded = library.get(songName);
            return CompletableFuture.completedFuture(loaded == null
                    ? new SongLoadResult.NotFound()
                    : new SongLoadResult.Loaded(loaded));
        }

        @Override
        public Optional<Song> getCachedSong(String songName) {
            return Optional.ofNullable(library.get(songName));
        }

        @Override
        public Collection<String> listSongs() {
            return songs;
        }

        @Override
        public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName) {
            return play(playerId, songName, false);
        }

        @Override
        public CompletableFuture<PlaybackStartResult> play(UUID playerId, String songName, boolean loop) {
            playedSong = songName;
            playedLoop = loop;
            return CompletableFuture.completedFuture(new PlaybackStartResult.NotFound(songName));
        }

        @Override
        public Optional<PlaybackSession> play(UUID playerId, Song song, LoopPolicy loopPolicy) {
            return Optional.empty();
        }

        @Override
        public CompletableFuture<PlaybackSession> playAsync(UUID playerId, Song song, LoopPolicy loopPolicy) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public boolean pause(UUID playerId) {
            return false;
        }

        @Override
        public boolean resume(UUID playerId) {
            return false;
        }

        @Override
        public boolean stop(UUID playerId) {
            return false;
        }

        @Override
        public CompletableFuture<Boolean> pauseAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Boolean> resumeAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Boolean> stopAsync(UUID playerId) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public void stopAll() {
        }

        @Override
        public RepeatMode getRepeat(UUID playerId) {
            return repeat;
        }

        @Override
        public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
            repeat = mode;
            return mode;
        }

        @Override
        public RepeatMode cycleRepeat(UUID playerId) {
            repeat = repeat.next();
            return repeat;
        }

        @Override
        public Set<UUID> getActivePlayers() {
            return Set.of();
        }

        @Override
        public int getActiveSessionCount() {
            return 0;
        }

        @Override
        public int getCachedSongCount() {
            return 0;
        }

        @Override
        public CacheStats getCacheStats() {
            return new CacheStats(0, 0, 0, 0, 0);
        }

        @Override
        public long getTotalNotesPlayed() {
            return 0;
        }

        @Override
        public void addListener(PlaybackListener listener) {
            listeners.add(listener);
        }

        @Override
        public void removeListener(PlaybackListener listener) {
            listeners.remove(listener);
        }

        @Override
        public void reloadSongs() {
        }

        @Override
        public void shutdown() {
        }
    }

    static final class FakePlaylistAPI implements PlaylistAPI {

        PlaylistResult active;
        final List<PlaylistListener> listeners = new ArrayList<>();
        int nextCalls;
        int previousCalls;

        void setActive(PlaylistSnapshot snapshot) {
            this.active = new PlaylistResult.Active(snapshot);
        }

        void fireStarted(PlaylistSnapshot snapshot) {
            listeners.forEach(listener -> listener.onStarted(snapshot));
        }

        private CompletableFuture<PlaylistResult> inert() {
            return CompletableFuture.completedFuture(new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> list() {
            return CompletableFuture.completedFuture(new PlaylistResult.Listed(List.of()));
        }

        @Override
        public CompletableFuture<PlaylistResult> create(String name) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> delete(String name) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> rename(String from, String to) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> addSong(String name, String songId) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> removeSong(String name, int position) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> clear(String name) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> setSongs(String name, List<String> orderedIds) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> setRepeat(String name, PlaylistRepeat repeat) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> setShuffle(String name, boolean shuffle) {
            return inert();
        }

        @Override
        public List<String> playlistNames() {
            return List.of();
        }

        @Override
        public CompletableFuture<PlaylistResult> show(String name) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> getActive(UUID playerId) {
            return CompletableFuture.completedFuture(active != null ? active : new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> start(UUID playerId, String name) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> stop(UUID playerId) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> pause(UUID playerId) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> resume(UUID playerId) {
            return inert();
        }

        @Override
        public CompletableFuture<PlaylistResult> next(UUID playerId) {
            nextCalls++;
            return CompletableFuture.completedFuture(active != null ? active : new PlaylistResult.NoActive());
        }

        @Override
        public CompletableFuture<PlaylistResult> previous(UUID playerId) {
            previousCalls++;
            return CompletableFuture.completedFuture(active != null ? active : new PlaylistResult.NoActive());
        }

        @Override
        public void addListener(PlaylistListener listener) {
            listeners.add(listener);
        }

        @Override
        public void removeListener(PlaylistListener listener) {
            listeners.remove(listener);
        }
    }

    static final class FakeFavoritesAPI implements FavoritesAPI {

        Set<String> favorites = Set.of();

        @Override
        public boolean isFavorite(UUID playerId, String songId) {
            return favorites.contains(songId);
        }

        @Override
        public boolean add(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean added = favorites.add(songId);
            favorites = Set.copyOf(favorites);
            return added;
        }

        @Override
        public boolean remove(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean removed = favorites.remove(songId);
            favorites = Set.copyOf(favorites);
            return removed;
        }

        @Override
        public boolean toggle(UUID playerId, String songId) {
            favorites = new HashSet<>(favorites);
            boolean added = favorites.add(songId);
            if (!added) {
                favorites.remove(songId);
            }
            favorites = Set.copyOf(favorites);
            return added;
        }

        @Override
        public Set<String> list(UUID playerId) {
            return favorites;
        }

        @Override
        public int count(UUID playerId) {
            return favorites.size();
        }
    }

    static final class FakeStatsAPI implements StatsAPI {

        PlayerStats stats = PlayerStats.empty();

        @Override
        public PlayerStats getStats(UUID playerId) {
            return stats;
        }

        @Override
        public PlayerStats getSnapshot(UUID playerId) {
            return stats;
        }
    }

    static final class FakeSettingsAPI implements SettingsAPI {

        PlayerSettings settings = PlayerSettings.defaults();
        SettingKey lastKey;
        boolean lastForward;

        @Override
        public PlayerSettings getSettings(UUID playerId) {
            return settings;
        }

        @Override
        public PlayerSettings getSnapshot(UUID playerId) {
            return settings;
        }

        @Override
        public PlayerSettings next(UUID playerId, SettingKey key) {
            lastKey = key;
            lastForward = true;
            settings = settings.next(key);
            return settings;
        }

        @Override
        public PlayerSettings previous(UUID playerId, SettingKey key) {
            lastKey = key;
            lastForward = false;
            settings = settings.previous(key);
            return settings;
        }

        @Override
        public PlayerSettings update(UUID playerId, java.util.function.UnaryOperator<PlayerSettings> change) {
            settings = change.apply(settings);
            return settings;
        }
    }
}
