package com.tofemusic.gui;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.render.InventoryRenderer;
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
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.StatsAPI;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

final class GuiController {

    private final Map<String, MenuView> views;
    private final InventoryRenderer renderer;
    private final Messages messages;
    private final GuiSettings settings;
    private final MusicAPI musicAPI;
    private final PlaylistAPI playlistAPI;
    private final PlatformScheduler platform;
    private final FavoritesAPI favoritesAPI;
    private final StatsAPI statsAPI;
    private final SettingsAPI settingsAPI;

    GuiController(Map<String, MenuView> views, InventoryRenderer renderer,
                  Messages messages, GuiSettings settings, MusicAPI musicAPI, PlaylistAPI playlistAPI,
                  PlatformScheduler platform, FavoritesAPI favoritesAPI, StatsAPI statsAPI,
                  SettingsAPI settingsAPI) {
        this.views = views;
        this.renderer = renderer;
        this.messages = messages;
        this.settings = settings;
        this.musicAPI = musicAPI;
        this.playlistAPI = playlistAPI;
        this.platform = platform;
        this.favoritesAPI = favoritesAPI;
        this.statsAPI = statsAPI;
        this.settingsAPI = settingsAPI;
    }

    private PlaylistAPI playlists(Player player) {
        return playlistAPI.forPlayer(player.getUniqueId());
    }

    /**
     * Effective GUI page size: the server cap and the player's own preference,
     * whichever is smaller, snapped to whole content rows so the grid never
     * leaves a ragged half-row.
     */
    private int pageSize(Player player) {
        int playerSize = settingsAPI.getSettings(player.getUniqueId()).pageSize();
        return Slots.normalizePageSize(Math.min(settings.pageSize(), playerSize));
    }

    void open(Player player, PlayerGui gui, String rootId) {
        gui.stack().clear();
        gui.stack().push(rootId);
        gui.setView(rootId);
        gui.setPage(1);
        gui.invalidateRender();

        MenuView view = views.get(rootId);
        if (view == null) {
            return;
        }
        ViewRequest request = new ViewRequest(rootId, gui.page(), pageSize(player), permissionsOf(player));
        MenuPage pageModel = view.render(messages, request);
        gui.setPage(pageModel.page());
        gui.setCurrentPage(pageModel);

        String title = Messages.colorize(messages.format("gui.title"));
        Inventory inv = player.getServer().createInventory(player, Slots.SIZE, title);
        gui.setInventory(inv);
        player.openInventory(inv);

        renderer.render(inv, pageModel);
        gui.setRenderedInventory(inv);
        refreshBar(player, gui);
    }

    void handle(Player player, PlayerGui gui, MenuAction action) {
        switch (action) {
            case MenuAction.Open(var viewId) -> openView(player, gui, viewId);
            case MenuAction.Back() -> back(player, gui);
            case MenuAction.NextPage() -> render(player, gui, gui.view(), gui.page() + 1);
            case MenuAction.PreviousPage() -> render(player, gui, gui.view(), Math.max(1, gui.page() - 1));
            case MenuAction.Refresh() -> render(player, gui, gui.view(), gui.page());
            case MenuAction.PlaySong(String songName) -> playSong(player, songName);
            case MenuAction.ToggleFavorite(String songName) -> toggleFavorite(player, gui, songName);
            case MenuAction.Repeat() -> toggleRepeat(player, gui);
            case MenuAction.OpenFavorites() -> openFavorites(player, gui);
            case MenuAction.NextSetting(String key) -> changeSetting(player, gui, key, true);
            case MenuAction.PreviousSetting(String key) -> changeSetting(player, gui, key, false);
            case MenuAction.OpenSettingsCategory(String category) ->
                    openSettingsCategory(player, gui, category);
            case MenuAction.PreviousTrack() -> previousTrack(player, gui);
            case MenuAction.NextTrack() -> nextTrack(player, gui);
        }
    }

    private void back(Player player, PlayerGui gui) {
        if (gui.stack().depth() <= 1) {
            player.closeInventory();
            return;
        }
        gui.stack().pop();
        String parent = gui.stack().peek();
        if (parent == null) {
            player.closeInventory();
            return;
        }
        if (!"songs".equals(parent)) {
            gui.setFavoritesOnly(false);
        }
        render(player, gui, parent, 1);
    }

    void close(Player player, PlayerGui gui) {
        gui.reset();
    }

    private void render(Player player, PlayerGui gui, String viewId, int page) {
        MenuView view = views.get(viewId);
        if (view == null) {
            return;
        }
        gui.setView(viewId);
        gui.setPage(page);
        gui.invalidateRender();
        long token = gui.renderToken();

        if (view instanceof SongsView songsView) {
            renderSongs(player, gui, songsView, token);
        } else if (view instanceof StatsView) {
            renderStats(player, gui, token);
        } else if (view instanceof NowPlayingView) {
            renderNowPlaying(player, gui, token);
        } else if (view instanceof SettingsCategoryView) {
            renderSettingsCategory(player, gui, token);
        } else if (view instanceof SettingsView) {
            renderSettings(player, gui, token);
        } else {
            renderPlain(player, gui, view, token, null);
        }
    }

    /** Renders any view with a fully-built payload; the shared tail of every render path. */
    private void renderPage(Player player, PlayerGui gui, MenuView view, long token,
                            SongsData songs, QueueData queue, StatsData stats, SettingsData settingsData) {
        ViewRequest request = new ViewRequest(view.id(), gui.page(), pageSize(player),
                permissionsOf(player), songs, queue, stats, settingsData, gui.transport());
        MenuPage pageModel = view.render(messages, request);
        gui.setPage(pageModel.page());
        MenuPage previous = gui.currentPage();

        Inventory inv = gui.inventory();
        if (inv == null) {
            gui.setCurrentPage(pageModel);
            refreshBar(player, gui);
            return;
        }
        boolean sameInventory = gui.renderedInventory() == inv;
        gui.setCurrentPage(pageModel);
        gui.setRenderedInventory(inv);
        if (sameInventory) {
            renderer.renderDiff(inv, previous, pageModel);
        } else {
            renderer.render(inv, pageModel);
        }
        refreshBar(player, gui);
    }

    /**
     * Re-reads the live session + active playlist, caches a fresh
     * {@link TransportContext} on the {@link PlayerGui} and re-renders only the
     * player bar (diff). Safe from any thread: reads are async and the
     * re-render is dispatched to the entity thread. The render token is never
     * invalidated, so in-flight content renders are not aborted - every full
     * render bakes in the latest cached snapshot anyway.
     */
    void refreshBar(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, activeError) ->
                musicAPI.getSessionAsync(playerId).whenComplete((session, sessionError) -> {
                    if (activeError != null && sessionError != null) {
                        return;
                    }
                    TransportContext ctx = buildTransport(player, session, activeResult);
                    platform.runOnEntity(player, () -> {
                        gui.setTransport(ctx);
                        if (!player.isOnline() || gui.inventory() == null || gui.currentPage() == null) {
                            return;
                        }
                        MenuPage current = gui.currentPage();
                        MenuPage fresh = current.withBar(TransportBar.build(messages, ctx));
                        gui.setCurrentPage(fresh);
                        renderer.renderDiff(gui.inventory(), current, fresh);
                    });
                }));
    }

    /** Transport bar state from the live session + active playlist snapshot. */
    private TransportContext buildTransport(Player player, Optional<PlaybackSession> session,
                                            PlaylistResult activeResult) {
        boolean playlistActive = activeResult instanceof PlaylistResult.Active(var snapshot)
                && snapshot.isActive();
        PlaybackState state = PlaybackState.STOPPED;
        String currentSongId = null;
        if (playlistActive && activeResult instanceof PlaylistResult.Active(var snapshot)) {
            state = snapshot.getState();
            currentSongId = snapshot.getCurrentSongId();
        }
        String artist = null;
        double positionSeconds = 0;
        double lengthSeconds = 0;
        if (session.isPresent()) {
            PlaybackSession current = session.get();
            if (!playlistActive) {
                state = current.getState();
                currentSongId = current.getSong() == null ? null : current.getSong().id();
            }
            if (current.getSong() != null) {
                artist = current.getSong().metadata().author();
                positionSeconds = current.getSong().tempoMap().secondsFor(current.getPositionTicks());
                lengthSeconds = current.getSong().durationSeconds();
            }
        }
        if (artist == null && currentSongId != null) {
            artist = musicAPI.getCachedSong(currentSongId)
                    .map(song -> song.metadata().author()).orElse(null);
        }
        boolean repeatOn = TransportContext.repeatOn(musicAPI.getRepeat(player.getUniqueId()));
        return new TransportContext(state, currentSongId, artist, positionSeconds, lengthSeconds,
                repeatOn, playlistActive);
    }

    private void renderPlain(Player player, PlayerGui gui, MenuView view, long token, SongsData songs) {
        renderPage(player, gui, view, token, songs, QueueData.empty(), StatsData.empty(), SettingsData.empty());
    }

    /**
     * Songs provisioning: render a LOADING page immediately, then resolve
     * metadata lazily for the current page only. Cached songs render at once;
     * the remaining page songs load async and the re-render is dispatched back
     * to the entity thread, guarded by the stale-render token. In favorites
     * mode the library is filtered synchronously (pure in-memory work) before
     * the same provisioning pipeline runs.
     */
    private void renderSongs(Player player, PlayerGui gui, SongsView view, long token) {
        int requestedPage = gui.page();
        boolean favoritesOnly = gui.favoritesOnly();
        renderPlain(player, gui, view, token, SongsData.provisioning(favoritesOnly));

        musicAPI.getSessionAsync(player.getUniqueId()).whenComplete((session, error) -> {
            if (error != null) {
                return;
            }
            String currentSongId = session.map(s -> s.getSong() == null ? null : s.getSong().id()).orElse(null);
            platform.runOnEntity(player, () -> {
                if (!gui.matchesToken(token)) {
                    return;
                }
                List<String> library;
                try {
                    library = new ArrayList<>(musicAPI.listSongs());
                } catch (RuntimeException e) {
                    renderPlain(player, gui, view, token, SongsData.error(messages.format("errors.internal")));
                    return;
                }
                Set<String> favorites = favoritesAPI.list(player.getUniqueId());
                if (favoritesOnly) {
                    library.removeIf(name -> !favorites.contains(name));
                }
                provisionSongs(player, gui, view, token, library, requestedPage, currentSongId,
                        favoritesOnly, favorites);
            });
        });
    }

    private void provisionSongs(Player player, PlayerGui gui, MenuView view, long token,
                                List<String> names, int requestedPage, String currentSongId,
                                boolean favoritesOnly, Set<String> favorites) {
        SongsView.Provision provision = SongsView.planPage(
                names, requestedPage, pageSize(player), musicAPI::getCachedSong);
        gui.setPage(provision.page());

        Map<String, Song> metadata = new ConcurrentHashMap<>();
        for (String name : provision.pageNames()) {
            musicAPI.getCachedSong(name).ifPresent(song -> metadata.put(name, song));
        }

        if (provision.toLoad().isEmpty()) {
            renderSongsContent(player, gui, view, token, names, metadata, currentSongId, favoritesOnly, favorites);
            return;
        }

        List<CompletableFuture<Void>> loads = new ArrayList<>();
        for (String name : provision.toLoad()) {
            loads.add(musicAPI.loadSong(name).thenAccept(result -> {
                if (result instanceof SongLoadResult.Loaded(var song)) {
                    metadata.put(name, song);
                }
            }));
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, error) -> platform.runOnEntity(player, () -> {
                    if (gui.matchesToken(token)) {
                        renderSongsContent(player, gui, view, token, names, metadata, currentSongId,
                                favoritesOnly, favorites);
                    }
                }));
    }

    private void renderSongsContent(Player player, PlayerGui gui, MenuView view, long token,
                                    List<String> names, Map<String, Song> metadata, String currentSongId,
                                    boolean favoritesOnly, Set<String> favorites) {
        if (!gui.matchesToken(token)) {
            return;
        }
        renderPlain(player, gui, view, token,
                SongsData.of(names, metadata, currentSongId, favorites, favoritesOnly));
    }

    private void playSong(Player player, String songName) {
        UUID playerId = player.getUniqueId();
        musicAPI.getSessionAsync(playerId).whenComplete((current, error) -> {
            if (error != null) {
                return;
            }
            if (current.isPresent() && current.get().isActive()) {
                platform.runOnEntity(player, () -> player.sendMessage(messages.prefixed("play.already-playing")));
                return;
            }
            boolean loop = musicAPI.getRepeat(playerId) != RepeatMode.NONE;
            musicAPI.play(playerId, songName, loop).whenComplete((result, playError) -> {
                if (playError != null) {
                    platform.runOnEntity(player, () -> {
                        if (player.isOnline()) {
                            player.sendMessage(messages.prefixed(
                                    "play.parse-failed", "song", songName, "reason", safeReason(playError)));
                        }
                    });
                    return;
                }
                String feedback = switch (result) {
                    case PlaybackStartResult.Started(var session) ->
                            messages.prefixed("play.started", "song", session.getSong().id());
                    case PlaybackStartResult.NotFound(String name) ->
                            messages.prefixed("play.not-found", "song", name);
                    case PlaybackStartResult.ParseFailed(String songId, String message) ->
                            messages.prefixed("play.parse-failed", "song", songId, "reason", message);
                };
                platform.runOnEntity(player, () -> {
                    if (player.isOnline()) {
                        player.sendMessage(feedback);
                    }
                });
            });
        });
    }

    /** Right-click on a song row: flips the favorite state and re-renders. */
    private void toggleFavorite(Player player, PlayerGui gui, String songName) {
        favoritesAPI.toggle(player.getUniqueId(), songName);
        render(player, gui, gui.view(), gui.page());
    }

    /** Bar Repeat: one on/off toggle for the current song, no mode cycling. */
    private void toggleRepeat(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        boolean on = musicAPI.getRepeat(playerId) != RepeatMode.NONE;
        musicAPI.setRepeat(playerId, on ? RepeatMode.NONE : RepeatMode.ONE);
        render(player, gui, gui.view(), gui.page());
    }

    /** Bar Previous: previous track of the active playlist session. */
    private void previousTrack(Player player, PlayerGui gui) {
        playlists(player).previous(player.getUniqueId())
                .whenComplete((result, error) -> onEntityIfOnline(player,
                        () -> render(player, gui, gui.view(), gui.page())));
    }

    /** Bar Next: next track of the active playlist session. */
    private void nextTrack(Player player, PlayerGui gui) {
        playlists(player).next(player.getUniqueId())
                .whenComplete((result, error) -> onEntityIfOnline(player,
                        () -> render(player, gui, gui.view(), gui.page())));
    }

    /** Main Menu Favorites card: open the Songs menu in favorites mode. */
    private void openFavorites(Player player, PlayerGui gui) {
        gui.setFavoritesOnly(true);
        if (!"songs".equals(gui.view()) && !gui.stack().push("songs")) {
            return;
        }
        render(player, gui, "songs", 1);
    }

    private static String safeReason(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private void openView(Player player, PlayerGui gui, String viewId) {
        MenuView target = views.get(viewId);
        if (target == null) {
            return;
        }
        String current = gui.stack().peek();
        boolean universal = "now-playing".equals(viewId);
        if (!universal && target.parentId() != null && !target.parentId().equals(current)) {
            return;
        }
        if (!viewId.equals(gui.stack().peek()) && !gui.stack().push(viewId)) {
            return;
        }
        render(player, gui, viewId, 1);
    }

    // ------------------------------------------------------------------
    // Statistics
    // ------------------------------------------------------------------

    /**
     * Statistics menu: render LOADING immediately, then build the immutable
     * {@link StatsData} (stats snapshot + live playback) once the session
     * resolves. The result is cached on the {@link PlayerGui} so the global
     * ticker can refresh only the live rows without re-fetching.
     */
    private void renderStats(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("stats");
        renderPage(player, gui, view, token, SongsData.empty(), QueueData.empty(),
                StatsData.loadingState(), SettingsData.empty());
        musicAPI.getSessionAsync(player.getUniqueId()).whenComplete((session, sessionError) -> {
            if (sessionError != null || !gui.matchesToken(token)) {
                return;
            }
            StatsData data = buildStatsData(player, session);
            onEntityIfOnline(player, () -> {
                if (gui.matchesToken(token)) {
                    gui.setStatsData(data);
                    renderPage(player, gui, view, token, SongsData.empty(), QueueData.empty(),
                            data, SettingsData.empty());
                }
            });
        });
    }

    /** Now Playing: the player screen built from the live session, queue and settings. */
    private void renderNowPlaying(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("now-playing");
        renderPage(player, gui, view, token, SongsData.empty(), QueueData.empty(),
                StatsData.empty(), SettingsData.empty());
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, activeError) ->
                musicAPI.getSessionAsync(playerId).whenComplete((session, sessionError) -> {
                    if (activeError != null || sessionError != null || !gui.matchesToken(token)) {
                        return;
                    }
                    StatsData stats = buildStatsData(player, session);
                    QueueData queue = activeQueue(activeResult);
                    onEntityIfOnline(player, () -> {
                        if (gui.matchesToken(token)) {
                            renderPage(player, gui, view, token, SongsData.empty(), queue,
                                    stats, SettingsData.empty());
                        }
                    });
                }));
    }

    /** The full stats snapshot: immutable {@code StatsAPI} data + live playback. */
    private StatsData buildStatsData(Player player, Optional<PlaybackSession> session) {
        LivePlayback live = livePlayback(session);
        return StatsData.of(statsAPI.getStats(player.getUniqueId()), live.songId, live.artist,
                live.state, live.positionSeconds, live.lengthSeconds);
    }

    /** Converts the active playlist snapshot into the read-only queue preview. */
    private QueueData activeQueue(PlaylistResult activeResult) {
        if (activeResult instanceof PlaylistResult.Active(var snapshot) && snapshot.isActive()) {
            return new QueueData(snapshot.getPlaylistName(), snapshot.getEffectiveOrder(),
                    snapshot.getCurrentIndex(), true);
        }
        return QueueData.empty();
    }

    /**
     * Ticker path: recomputes only the live playback fields from the current
     * session and re-renders in place, keeping the accumulated statistics
     * untouched. Runs on the entity thread via the ticker, and reads the
     * session without blocking the main/global thread.
     */
    void refreshStatsLive(Player player, PlayerGui gui) {
        if (!"stats".equals(gui.view())) {
            return;
        }
        StatsData current = gui.statsData();
        if (current == null || current.isLoading() || current.hasError()) {
            return;
        }
        musicAPI.getSessionAsync(player.getUniqueId()).whenComplete((session, error) -> {
            if (error != null) {
                return;
            }
            platform.runOnEntity(player, () -> {
                MenuView view = views.get("stats");
                if (!player.isOnline() || !"stats".equals(gui.view()) || view == null) {
                    return;
                }
                LivePlayback live = livePlayback(session);
                StatsData refreshed = StatsData.of(current.stats(), live.songId, live.artist, live.state,
                        live.positionSeconds, live.lengthSeconds);
                gui.setStatsData(refreshed);
                renderPage(player, gui, view, gui.renderToken(), SongsData.empty(), QueueData.empty(),
                        refreshed, SettingsData.empty());
            });
        });
    }

    /** Live updates for the Now Playing screen: refresh progress, queue and state in place. */
    void refreshNowPlayingLive(Player player, PlayerGui gui) {
        if (!"now-playing".equals(gui.view())) {
            return;
        }
        MenuView view = views.get("now-playing");
        if (view == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, activeError) ->
                musicAPI.getSessionAsync(playerId).whenComplete((session, sessionError) -> {
                    if (activeError != null || sessionError != null) {
                        return;
                    }
                    platform.runOnEntity(player, () -> {
                        if (!player.isOnline() || !"now-playing".equals(gui.view())) {
                            return;
                        }
                        StatsData stats = buildStatsData(player, session);
                        QueueData queue = activeQueue(activeResult);
                        renderPage(player, gui, view, gui.renderToken(), SongsData.empty(), queue,
                                stats, SettingsData.empty());
                    });
                }));
    }

    /** Live playback fields derived from the player's current session. */
    private LivePlayback livePlayback(Optional<PlaybackSession> session) {
        if (session.isEmpty() || session.get().getSong() == null) {
            return LivePlayback.none();
        }
        PlaybackSession current = session.get();
        Song song = current.getSong();
        double positionSeconds = song.tempoMap().secondsFor(current.getPositionTicks());
        return new LivePlayback(song.id(), song.metadata().author(), current.getState(),
                positionSeconds, song.durationSeconds());
    }

    private record LivePlayback(String songId, String artist, PlaybackState state,
                                double positionSeconds, double lengthSeconds) {
        static LivePlayback none() {
            return new LivePlayback(null, null, PlaybackState.STOPPED, 0, 0);
        }
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    /**
     * Settings menu: build the immutable {@link SettingsData} from the
     * player's {@link SettingsAPI} snapshot and render. Settings are read
     * synchronously from memory, so there is no async provisioning step.
     */
    private void renderSettings(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("settings");
        SettingsData data = SettingsData.of(settingsAPI.getSettings(player.getUniqueId()));
        renderPage(player, gui, view, token, SongsData.empty(), QueueData.empty(),
                StatsData.empty(), data);
    }

    /** A Settings category page: the same snapshot plus which category it shows. */
    private void renderSettingsCategory(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("settings-category");
        SettingsCategory category = gui.settingsCategory() == null
                ? SettingsCategory.AUDIO : gui.settingsCategory();
        SettingsData data = SettingsData.of(settingsAPI.getSettings(player.getUniqueId()), category);
        renderPage(player, gui, view, token, SongsData.empty(), QueueData.empty(),
                StatsData.empty(), data);
    }

    private void openSettingsCategory(Player player, PlayerGui gui, String categoryId) {
        SettingsCategory category = SettingsCategory.byId(categoryId);
        if (category == null) {
            return;
        }
        MenuView view = views.get("settings-category");
        String current = gui.stack().peek();
        if (view == null || (view.parentId() != null && !view.parentId().equals(current))) {
            return;
        }
        if (!gui.stack().push("settings-category")) {
            return;
        }
        gui.setSettingsCategory(category);
        render(player, gui, "settings-category", 1);
    }

    /**
     * A Settings row was clicked: apply the change through {@link SettingsAPI}
     * (left-click advances, right-click reverses), then re-render the menu so
     * the new value shows immediately. Persistence happens asynchronously on
     * the settings store's I/O thread.
     */
    private void changeSetting(Player player, PlayerGui gui, String key, boolean forward) {
        SettingKey settingKey = parseSettingKey(key);
        if (settingKey == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        if (forward) {
            settingsAPI.next(playerId, settingKey);
        } else {
            settingsAPI.previous(playerId, settingKey);
        }
        render(player, gui, gui.view(), gui.page());
    }

    private static SettingKey parseSettingKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            return SettingKey.valueOf(key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void onEntityIfOnline(Player player, Runnable runnable) {
        platform.runOnEntity(player, () -> {
            if (player.isOnline()) {
                runnable.run();
            }
        });
    }

    private static Set<String> permissionsOf(Player player) {
        Set<String> perms = new HashSet<>();
        for (String name : TOFEMUSIC_PERMISSIONS) {
            if (player.hasPermission(name)) {
                perms.add(name);
            }
        }
        return perms;
    }

    private static final List<String> TOFEMUSIC_PERMISSIONS = List.of(
            "tofemusic.use", "tofemusic.play", "tofemusic.stop",
            "tofemusic.pause", "tofemusic.resume", "tofemusic.list", "tofemusic.info",
            "tofemusic.playlist", "tofemusic.reload", "tofemusic.admin", "tofemusic.dev", "tofemusic.gui"
    );
}
