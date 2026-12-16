package com.tofemusic.gui;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.input.AnvilPrompt;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.search.SongFilter;
import com.tofemusic.gui.view.ConfirmData;
import com.tofemusic.gui.view.ConfirmView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.gui.view.PlaylistBrowserView;
import com.tofemusic.gui.view.PlaylistData;
import com.tofemusic.gui.view.PlaylistEditorView;
import com.tofemusic.gui.view.PlaylistView;
import com.tofemusic.gui.view.SearchView;
import com.tofemusic.gui.view.SettingsData;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.gui.view.SettingsCategoryView;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsData;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsData;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.gui.view.ViewRequest;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.PlayerSettings;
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
import java.util.Random;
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
    private final AnvilPrompt anvilPrompt;
    private final FavoritesAPI favoritesAPI;
    private final StatsAPI statsAPI;
    private final SettingsAPI settingsAPI;

    GuiController(Map<String, MenuView> views, InventoryRenderer renderer,
                  Messages messages, GuiSettings settings, MusicAPI musicAPI, PlaylistAPI playlistAPI,
                  PlatformScheduler platform, AnvilPrompt anvilPrompt, FavoritesAPI favoritesAPI,
                  StatsAPI statsAPI, SettingsAPI settingsAPI) {
        this.views = views;
        this.renderer = renderer;
        this.messages = messages;
        this.settings = settings;
        this.musicAPI = musicAPI;
        this.playlistAPI = playlistAPI;
        this.platform = platform;
        this.anvilPrompt = anvilPrompt;
        this.favoritesAPI = favoritesAPI;
        this.statsAPI = statsAPI;
        this.settingsAPI = settingsAPI;
    }

    MenuAction actionAt(MenuPage page, int slot) {
        return page.actionAt(slot);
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
        ViewRequest request = new ViewRequest(rootId, gui.page(), null, gui.renderToken(),
                settings.accentArgb(), pageSize(player), permissionsOf(player));
        MenuPage pageModel = view.render(messages, request);
        gui.setPage(pageModel.page());
        gui.setCurrentPage(pageModel);

        String title = IconFactory_color(messages.format("gui.title"));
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
            case MenuAction.Close() -> player.closeInventory();
            case MenuAction.NextPage() -> render(player, gui, gui.view(), gui.page() + 1);
            case MenuAction.PreviousPage() -> render(player, gui, gui.view(), Math.max(1, gui.page() - 1));
            case MenuAction.GoToPage(var page) -> render(player, gui, gui.view(), page);
            case MenuAction.Refresh() -> render(player, gui, gui.view(), gui.page());
            case MenuAction.PlaySong(String songName) -> playSong(player, songName);
            case MenuAction.ToggleFavorite(String songName) -> toggleFavorite(player, gui, songName);
            case MenuAction.Repeat() -> cycleRepeatContextual(player, gui);
            case MenuAction.Shuffle() -> shuffleContextual(player, gui);
            case MenuAction.Search() -> openSearch(player, gui);
            case MenuAction.ClearSearch() -> clearSearch(player, gui);
            case MenuAction.OpenFavorites() -> openFavorites(player, gui);
            case MenuAction.OpenPlaylists() -> openView(player, gui, "playlists");
            case MenuAction.CreatePlaylist() -> openCreatePlaylist(player, gui);
            case MenuAction.OpenPlaylist(String name) -> openPlaylist(player, gui, name);
            case MenuAction.EditPlaylist(String name) -> editPlaylist(player, gui, name);
            case MenuAction.RenamePlaylist(String name) -> openRename(player, gui, name);
            case MenuAction.DeletePlaylist(String name) ->
                    requestConfirm(player, gui, PlayerGui.ConfirmKind.DELETE_PLAYLIST, name);
            case MenuAction.ClearPlaylist(String name) ->
                    requestConfirm(player, gui, PlayerGui.ConfirmKind.CLEAR_PLAYLIST, name);
            case MenuAction.Confirm() -> handleConfirm(player, gui);
            case MenuAction.Cancel() -> cancel(player, gui);
            case MenuAction.SelectSongForPlaylist(String songName) -> toggleSelection(player, gui, songName);
            case MenuAction.PlayPlaylist(String name) -> playPlaylist(player, gui, name);
            case MenuAction.PlayPlaylistAt(String name, int index) -> playPlaylistAt(player, gui, name, index);
            case MenuAction.StopPlaylist() -> stopPlaylist(player, gui);
            case MenuAction.SelectAllSongs() -> selectAllSongs(player, gui);
            case MenuAction.ClearAllSongs() -> clearSelection(player, gui);
            case MenuAction.NextSetting(String key) -> changeSetting(player, gui, key, true);
            case MenuAction.PreviousSetting(String key) -> changeSetting(player, gui, key, false);
            case MenuAction.OpenSettingsCategory(String category) ->
                    openSettingsCategory(player, gui, category);
            case MenuAction.PlayPause() -> playPause(player, gui);
            case MenuAction.PreviousTrack() -> previousTrack(player, gui);
            case MenuAction.NextTrack() -> nextTrack(player, gui);
            case MenuAction.FavoriteCurrent() -> favoriteCurrent(player, gui);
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
            gui.setSearchQuery(null);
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
        } else if (view instanceof SearchView searchView) {
            renderSearch(player, gui, searchView, token);
        } else if (view instanceof PlaylistBrowserView) {
            renderPlaylists(player, gui, token);
        } else if (view instanceof PlaylistView) {
            renderPlaylist(player, gui, gui.playlistName(), token, page);
        } else if (view instanceof PlaylistEditorView) {
            renderEditor(player, gui, token);
        } else if (view instanceof ConfirmView) {
            renderConfirm(player, gui, token);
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
                            SongsData songs, PlaylistData playlist, ConfirmData confirm, StatsData stats,
                            SettingsData settingsData) {
        ViewRequest request = new ViewRequest(view.id(), gui.page(), null, token,
                settings.accentArgb(), pageSize(player), permissionsOf(player),
                songs, playlist, confirm, stats, settingsData, gui.transport());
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
     * {@link com.tofemusic.gui.menu.TransportContext} on the {@link PlayerGui}
     * and re-renders only the player bar (diff). Safe from any thread: reads
     * are async and the re-render is dispatched to the entity thread. The
     * render token is never invalidated, so in-flight content renders are not
     * aborted — every full render bakes in the latest cached snapshot anyway.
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
        PlaylistSnapshot active = activeResult instanceof PlaylistResult.Active(var snapshot)
                && snapshot.isActive() ? snapshot : null;
        boolean playlistActive = active != null;
        PlaybackState state;
        String currentSongId;
        PlaylistRepeat repeat = PlaylistRepeat.NONE;
        boolean shuffle = false;
        if (playlistActive) {
            state = active.getState();
            currentSongId = active.getCurrentSongId();
            repeat = active.getRepeat();
            shuffle = active.isShuffle();
        } else {
            state = PlaybackState.STOPPED;
            currentSongId = null;
        }
        double positionSeconds = 0;
        double lengthSeconds = 0;
        if (session.isPresent()) {
            PlaybackSession current = session.get();
            if (!playlistActive) {
                state = current.getState();
                currentSongId = current.getSong() == null ? null : current.getSong().id();
            }
            if (current.getSong() != null) {
                positionSeconds = current.getSong().tempoMap().secondsFor(current.getPositionTicks());
                lengthSeconds = current.getSong().durationSeconds();
            }
        }
        boolean favorite = currentSongId != null
                && favoritesAPI.list(player.getUniqueId()).contains(currentSongId);
        return new TransportContext(state, currentSongId, playlistActive, repeat, shuffle, favorite,
                positionSeconds, lengthSeconds, musicAPI.getRepeat(player.getUniqueId()));
    }

    private void renderPlain(Player player, PlayerGui gui, MenuView view, long token, SongsData songs) {
        renderPage(player, gui, view, token, songs, PlaylistData.empty(), null, StatsData.empty(),
                SettingsData.empty());
    }

    /**
     * Songs provisioning: render a LOADING page immediately, then resolve
     * metadata lazily for the current page only. Cached songs render at once;
     * the remaining page songs load async and the re-render is dispatched back
     * to the entity thread, guarded by the stale-render token. In search and
     * favorites modes the library is filtered synchronously (pure in-memory
     * work) before the same provisioning pipeline runs.
     */
    private void renderSongs(Player player, PlayerGui gui, SongsView view, long token) {
        int requestedPage = gui.page();
        String query = gui.searchQuery();
        boolean favoritesOnly = gui.favoritesOnly();
        RepeatMode repeat = musicAPI.getRepeat(player.getUniqueId());
        renderPlain(player, gui, view, token, SongsData.provisioning(query, favoritesOnly));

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
                List<String> names = (query == null || query.isBlank())
                        ? library
                        : SongFilter.search(library, query);
                provisionSongs(player, gui, view, token, names, requestedPage, currentSongId, query, favoritesOnly,
                        repeat, favorites);
            });
        });
    }

    private void provisionSongs(Player player, PlayerGui gui, MenuView view, long token,
                                List<String> names, int requestedPage, String currentSongId, String query,
                                boolean favoritesOnly, RepeatMode repeat, Set<String> favorites) {
        SongsView.Provision provision = SongsView.planPage(
                names, requestedPage, pageSize(player), musicAPI::getCachedSong);
        gui.setPage(provision.page());

        Map<String, Song> metadata = new ConcurrentHashMap<>();
        for (String name : provision.pageNames()) {
            musicAPI.getCachedSong(name).ifPresent(song -> metadata.put(name, song));
        }

        if (provision.toLoad().isEmpty()) {
            renderSongsContent(player, gui, view, token, names, metadata, currentSongId, query, favoritesOnly,
                    repeat, favorites);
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
                        renderSongsContent(player, gui, view, token, names, metadata, currentSongId, query,
                                favoritesOnly, repeat, favorites);
                    }
                }));
    }

    private void renderSongsContent(Player player, PlayerGui gui, MenuView view, long token,
                                    List<String> names, Map<String, Song> metadata, String currentSongId,
                                    String query, boolean favoritesOnly, RepeatMode repeat, Set<String> favorites) {
        if (!gui.matchesToken(token)) {
            return;
        }
        renderPlain(player, gui, view, token,
                SongsData.of(names, metadata, currentSongId, query, favorites, favoritesOnly, repeat));
    }

    /** Search: a hub when no query is active, and a filtered results screen once the player submits one. */
    private void renderSearch(Player player, PlayerGui gui, SearchView view, long token) {
        String query = gui.searchQuery();
        if (query == null || query.isBlank()) {
            renderPlain(player, gui, view, token, SongsData.empty());
            return;
        }
        renderPlain(player, gui, view, token, SongsData.provisioning(query));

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
                List<String> names = SongFilter.search(library, query);
                provisionSongs(player, gui, view, token, names, gui.page(), currentSongId, query, false,
                        musicAPI.getRepeat(player.getUniqueId()), favorites);
            });
        });
    }

    /**
     * Search is a verb, not a hub: it always opens the anvil prompt for the
     * current screen. Submitting pushes the results view; cancelling restores
     * the screen the player was on.
     */
    private void openSearch(Player player, PlayerGui gui) {
        gui.invalidateRender();
        anvilPrompt.open(player,
                messages.format("gui.search.title"),
                messages.format("gui.search.hint"),
                query -> platform.runOnEntity(player, () -> {
                    if (player.isOnline()) {
                        openSearchResults(player, gui, query);
                    }
                }),
                () -> platform.runOnEntity(player, () -> {
                    if (player.isOnline()) {
                        reopen(player, gui, gui.view(), gui.page());
                    }
                }));
    }

    private void clearSearch(Player player, PlayerGui gui) {
        gui.setSearchQuery(null);
        if ("search".equals(gui.view())) {
            back(player, gui);
        } else {
            render(player, gui, gui.view(), 1);
        }
    }

    private void openSearchResults(Player player, PlayerGui gui, String query) {
        String trimmed = query == null || query.isBlank() ? null : query.trim();
        if (trimmed == null) {
            reopen(player, gui, gui.view(), gui.page());
            return;
        }
        gui.setSearchQuery(trimmed);
        gui.setFavoritesOnly(false);
        if (!"search".equals(gui.stack().peek()) && !gui.stack().push("search")) {
            return;
        }
        reopen(player, gui, "search", 1);
    }

    /**
     * Recreates and opens the inventory for a view after a prompt took over
     * the screen, then renders it with the current per-player state.
     */
    private void reopen(Player player, PlayerGui gui, String viewId, int page) {
        if (viewId == null || views.get(viewId) == null) {
            return;
        }
        gui.setView(viewId);
        gui.setPage(page);
        Inventory inventory = player.getServer().createInventory(player, Slots.SIZE,
                IconFactory_color(messages.format("gui.title")));
        gui.setInventory(inventory);
        gui.setRenderedInventory(null);
        player.openInventory(inventory);
        render(player, gui, viewId, page);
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

    /**
     * Bar Repeat: cycles the active playlist's repeat, the open playlist's
     * repeat when none is active, or the session repeat otherwise.
     */
    private void cycleRepeatContextual(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, error) -> {
            if (error == null && activeResult instanceof PlaylistResult.Active(var snapshot)
                    && snapshot.isActive()) {
                playlists(player).setRepeat(snapshot.getPlaylistName(), nextRepeat(snapshot.getRepeat()))
                        .thenAccept(ignored -> onEntityIfOnline(player,
                                () -> render(player, gui, gui.view(), gui.page())));
                return;
            }
            if ("playlist".equals(gui.view()) && gui.playlistName() != null) {
                String name = gui.playlistName();
                playlists(player).show(name).thenCompose(result -> result instanceof PlaylistResult.Shown(var snapshot)
                                ? playlists(player).setRepeat(name, nextRepeat(snapshot.getRepeat()))
                                : CompletableFuture.completedFuture(result))
                        .thenAccept(ignored -> onEntityIfOnline(player,
                                () -> render(player, gui, gui.view(), gui.page())));
                return;
            }
            musicAPI.cycleRepeat(playerId);
            onEntityIfOnline(player, () -> render(player, gui, gui.view(), gui.page()));
        });
    }

    /**
     * Bar Shuffle: toggles the active playlist's shuffle, the open playlist's
     * shuffle when none is active, or plays a random visible song otherwise.
     */
    private void shuffleContextual(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, error) -> {
            if (error == null && activeResult instanceof PlaylistResult.Active(var snapshot)
                    && snapshot.isActive()) {
                playlists(player).setShuffle(snapshot.getPlaylistName(), !snapshot.isShuffle())
                        .thenAccept(ignored -> onEntityIfOnline(player,
                                () -> render(player, gui, gui.view(), gui.page())));
                return;
            }
            if ("playlist".equals(gui.view()) && gui.playlistName() != null) {
                String name = gui.playlistName();
                playlists(player).show(name).thenCompose(result -> result instanceof PlaylistResult.Shown(var snapshot)
                                ? playlists(player).setShuffle(name, !snapshot.isShuffle())
                                : CompletableFuture.completedFuture(result))
                        .thenAccept(ignored -> onEntityIfOnline(player,
                                () -> render(player, gui, gui.view(), gui.page())));
                return;
            }
            platform.runOnEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                List<String> candidates = visibleSongs(player, gui);
                if (!candidates.isEmpty()) {
                    playSong(player, candidates.get(new Random().nextInt(candidates.size())));
                }
            });
        });
    }

    private static PlaylistRepeat nextRepeat(PlaylistRepeat repeat) {
        return switch (repeat) {
            case NONE -> PlaylistRepeat.ONE;
            case ONE -> PlaylistRepeat.ALL;
            case ALL -> PlaylistRepeat.NONE;
        };
    }

    /** Bar Play/Pause: resolves the active context — playlist session, then direct session, else start the first visible song. */
    private void playPause(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, activeError) -> {
            if (activeError == null && activeResult instanceof PlaylistResult.Active(var snapshot)
                    && snapshot.isActive()) {
                if (snapshot.getState() == PlaybackState.PLAYING) {
                    playlists(player).pause(playerId);
                } else {
                    playlists(player).resume(playerId);
                }
                return;
            }
            musicAPI.getSessionAsync(playerId).whenComplete((session, error) -> {
                if (error != null) {
                    return;
                }
                if (session.isPresent() && session.get().isActive()) {
                    PlaybackState state = session.get().getState();
                    if (state == PlaybackState.PLAYING) {
                        musicAPI.pauseAsync(playerId);
                    } else if (state == PlaybackState.PAUSED) {
                        musicAPI.resumeAsync(playerId);
                    }
                    return;
                }
                platform.runOnEntity(player, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    List<String> current = visibleSongs(player, gui);
                    if (!current.isEmpty()) {
                        playSong(player, current.get(0));
                    }
                });
            });
        });
    }

    /** Bar Previous: previous track of the active playlist session. */
    private void previousTrack(Player player, PlayerGui gui) {
        playlists(player).previous(player.getUniqueId());
        render(player, gui, gui.view(), gui.page());
    }

    /** Bar Next: next track of the active playlist session. */
    private void nextTrack(Player player, PlayerGui gui) {
        playlists(player).next(player.getUniqueId());
        render(player, gui, gui.view(), gui.page());
    }

    /** Bar Favorite: toggles the favorite state of the current song. */
    private void favoriteCurrent(Player player, PlayerGui gui) {
        UUID playerId = player.getUniqueId();
        musicAPI.getSessionAsync(playerId).whenComplete((session, error) -> {
            if (error != null) {
                return;
            }
            if (session.isEmpty() || session.get().getSong() == null) {
                return;
            }
            String songId = session.get().getSong().id();
            favoritesAPI.toggle(playerId, songId);
            render(player, gui, gui.view(), gui.page());
        });
    }

    /** Main Menu Favorites card: open the Songs menu in favorites mode. */
    private void openFavorites(Player player, PlayerGui gui) {
        gui.setFavoritesOnly(true);
        gui.setSearchQuery(null);
        if (!"songs".equals(gui.view())) {
            gui.stack().push("songs");
        }
        render(player, gui, "songs", 1);
    }

    /** The library as the Songs view currently shows it (favorites + search). */
    private List<String> visibleSongs(Player player, PlayerGui gui) {
        List<String> library = new ArrayList<>(musicAPI.listSongs());
        if (gui.favoritesOnly()) {
            Set<String> favorites = favoritesAPI.list(player.getUniqueId());
            library.removeIf(name -> !favorites.contains(name));
        }
        String query = gui.searchQuery();
        if (query != null && !query.isBlank()) {
            return SongFilter.search(library, query);
        }
        return library;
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
    // Playlists
    // ------------------------------------------------------------------

    /** Playlist browser: list every playlist plus which one is actively playing. */
    private void renderPlaylists(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("playlists");
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.browserLoading(), null,
                StatsData.empty(), SettingsData.empty());
        UUID playerId = player.getUniqueId();
        playlists(player).list().whenComplete((listResult, listError) -> {
            if (listError != null) {
                onEntityIfOnline(player, () -> {
                    if (gui.matchesToken(token)) {
                        renderPage(player, gui, view, token, SongsData.empty(),
                                PlaylistData.browserError(messages.format("errors.internal")), null,
                                StatsData.empty(), SettingsData.empty());
                    }
                });
                return;
            }
            List<PlaylistInfo> infos = listResult instanceof PlaylistResult.Listed(var listed)
                    ? listed : List.of();
            playlists(player).getActive(playerId).whenComplete((activeResult, activeError) -> {
                if (!gui.matchesToken(token)) {
                    return;
                }
                String activeName = activeResult instanceof PlaylistResult.Active(var snapshot)
                        ? snapshot.getPlaylistName() : null;
                onEntityIfOnline(player, () -> renderPage(player, gui, view, token, SongsData.empty(),
                        PlaylistData.browser(infos, activeName), null, StatsData.empty(), SettingsData.empty()));
            });
        });
    }

    /** Single-playlist view: playlist content plus live status from the active session. */
    private void renderPlaylist(Player player, PlayerGui gui, String name, long token, int requestedPage) {
        MenuView view = views.get("playlist");
        String playlistName = name == null ? "" : name;
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.playlistLoading(playlistName), null,
                StatsData.empty(), SettingsData.empty());
        UUID playerId = player.getUniqueId();
        playlists(player).show(playlistName).whenComplete((showResult, showError) -> {
            if (showError != null) {
                renderPlaylistError(player, gui, view, token, playlistName, messages.format("errors.internal"));
                return;
            }
            if (!(showResult instanceof PlaylistResult.Shown(var snapshot))) {
                renderPlaylistError(player, gui, view, token, playlistName, messages.format("errors.internal"));
                return;
            }
            playlists(player).getActive(playerId).whenComplete((activeResult, activeError) -> {
                platform.runOnEntity(player, () -> {
                    if (!player.isOnline() || !gui.matchesToken(token)) {
                        return;
                    }
                    String currentSongId = null;
                    boolean playing = false;
                    int currentIndex = -1;
                    if (activeResult instanceof PlaylistResult.Active(var active)
                            && active.getPlaylistName().equalsIgnoreCase(playlistName)) {
                        currentSongId = active.getCurrentSongId();
                        playing = active.isActive();
                        currentIndex = active.getCurrentIndex();
                    }
                    provisionPlaylistContent(player, gui, view, token, snapshot, playlistName,
                            currentSongId, playing, currentIndex, requestedPage);
                });
            });
        });
    }

    private void renderPlaylistError(Player player, PlayerGui gui, MenuView view, long token,
                                     String name, String reason) {
        onEntityIfOnline(player, () -> {
            if (gui.matchesToken(token)) {
                renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.playlistError(name, reason),
                        null, StatsData.empty(), SettingsData.empty());
            }
        });
    }

    private void provisionPlaylistContent(Player player, PlayerGui gui, MenuView view, long token,
                                          PlaylistSnapshot snapshot, String name, String currentSongId,
                                          boolean playing, int currentIndex, int requestedPage) {
        List<String> songIds = snapshot.getEffectiveOrder();
        SongsView.Provision provision = SongsView.planPage(
                songIds, requestedPage, pageSize(player), musicAPI::getCachedSong);
        gui.setPage(provision.page());

        Map<String, Song> metadata = new ConcurrentHashMap<>();
        for (String songId : provision.pageNames()) {
            musicAPI.getCachedSong(songId).ifPresent(song -> metadata.put(songId, song));
        }

        if (provision.toLoad().isEmpty()) {
            renderPlaylistContent(player, gui, view, token, snapshot, name, metadata,
                    currentSongId, playing, currentIndex);
            return;
        }
        List<CompletableFuture<Void>> loads = new ArrayList<>();
        for (String songId : provision.toLoad()) {
            loads.add(musicAPI.loadSong(songId).thenAccept(result -> {
                if (result instanceof SongLoadResult.Loaded(var song)) {
                    metadata.put(songId, song);
                }
            }));
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, error) -> platform.runOnEntity(player, () -> {
                    if (gui.matchesToken(token)) {
                        renderPlaylistContent(player, gui, view, token, snapshot, name, metadata,
                                currentSongId, playing, currentIndex);
                    }
                }));
    }

    private void renderPlaylistContent(Player player, PlayerGui gui, MenuView view, long token,
                                       PlaylistSnapshot snapshot, String name, Map<String, Song> metadata,
                                       String currentSongId, boolean playing, int currentIndex) {
        if (!gui.matchesToken(token)) {
            return;
        }
        renderPage(player, gui, view, token, SongsData.empty(),
                PlaylistData.playlist(name, snapshot.getEffectiveOrder(), snapshot.getRepeat(),
                        snapshot.isShuffle(), metadata, currentSongId, playing, currentIndex),
                null, StatsData.empty(), SettingsData.empty());
    }

    /** Editor: the library paged with the player's ordered selection overlaid. */
    private void renderEditor(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("playlist-editor");
        String name = gui.playlistName() == null ? "" : gui.playlistName();
        boolean create = gui.editorCreateMode();
        renderPage(player, gui, view, token, SongsData.provisioning(),
                PlaylistData.editor(name, create, gui.playlistSelection(), gui.playlistSongs()), null,
                StatsData.empty(), SettingsData.empty());

        List<String> library;
        try {
            library = new ArrayList<>(musicAPI.listSongs());
        } catch (RuntimeException e) {
            renderPage(player, gui, view, token, SongsData.error(messages.format("errors.internal")),
                    PlaylistData.editor(name, create, gui.playlistSelection(), gui.playlistSongs()), null,
                    StatsData.empty(), SettingsData.empty());
            return;
        }
        provisionEditorSongs(player, gui, view, token, library, gui.page(), name, create);
    }

    private void provisionEditorSongs(Player player, PlayerGui gui, MenuView view, long token,
                                      List<String> names, int requestedPage, String name, boolean create) {
        SongsView.Provision provision = SongsView.planPage(
                names, requestedPage, pageSize(player), musicAPI::getCachedSong);
        gui.setPage(provision.page());

        Map<String, Song> metadata = new ConcurrentHashMap<>();
        for (String songId : provision.pageNames()) {
            musicAPI.getCachedSong(songId).ifPresent(song -> metadata.put(songId, song));
        }

        if (provision.toLoad().isEmpty()) {
            renderEditorContent(player, gui, view, token, names, metadata, name, create);
            return;
        }
        List<CompletableFuture<Void>> loads = new ArrayList<>();
        for (String songId : provision.toLoad()) {
            loads.add(musicAPI.loadSong(songId).thenAccept(result -> {
                if (result instanceof SongLoadResult.Loaded(var song)) {
                    metadata.put(songId, song);
                }
            }));
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, error) -> platform.runOnEntity(player, () -> {
                    if (gui.matchesToken(token)) {
                        renderEditorContent(player, gui, view, token, names, metadata, name, create);
                    }
                }));
    }

    private void renderEditorContent(Player player, PlayerGui gui, MenuView view, long token,
                                     List<String> names, Map<String, Song> metadata, String name, boolean create) {
        if (!gui.matchesToken(token)) {
            return;
        }
        renderPage(player, gui, view, token, SongsData.of(names, metadata, null),
                PlaylistData.editor(name, create, gui.playlistSelection(), gui.playlistSongs()), null,
                StatsData.empty(), SettingsData.empty());
    }

    /** Confirm view: renders the pending confirmation, if any. */
    private void renderConfirm(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("confirm");
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(),
                confirmData(gui), StatsData.empty(), SettingsData.empty());
    }

    // ------------------------------------------------------------------
    // Statistics
    // ------------------------------------------------------------------

    /**
     * Statistics menu: render LOADING immediately, then build the immutable
     * {@link StatsData} (stats snapshot + playlist count + live playback) once
     * the playlist count resolves. The result is cached on the {@link PlayerGui}
     * so the global ticker can refresh only the live rows without re-fetching.
     */
    private void renderStats(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("stats");
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(), null, StatsData.loadingState(),
                SettingsData.empty());
        UUID playerId = player.getUniqueId();
        playlists(player).list().whenComplete((listResult, listError) -> {
            if (listError != null) {
                onEntityIfOnline(player, () -> {
                    if (gui.matchesToken(token)) {
                        gui.setStatsData(null);
                        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(),
                                null, StatsData.error(messages.format("errors.internal")), SettingsData.empty());
                    }
                });
                return;
            }
            if (!gui.matchesToken(token)) {
                return;
            }
            int playlistCount = listResult instanceof PlaylistResult.Listed(var listed) ? listed.size() : 0;
            musicAPI.getSessionAsync(playerId).whenComplete((session, sessionError) -> {
                if (!gui.matchesToken(token)) {
                    return;
                }
                StatsData data = buildStatsData(player, gui, playlistCount, session);
                onEntityIfOnline(player, () -> {
                    if (gui.matchesToken(token)) {
                        gui.setStatsData(data);
                        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(), null, data,
                                SettingsData.empty());
                    }
                });
            });
        });
    }

    /** Now Playing: a dedicated player screen built from the live session, queue snapshot, and settings. */
    private void renderNowPlaying(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("now-playing");
        SettingsData settingsData = SettingsData.of(settingsAPI.getSettings(player.getUniqueId()));
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(),
                settingsData);
        UUID playerId = player.getUniqueId();
        playlists(player).getActive(playerId).whenComplete((activeResult, activeError) ->
                musicAPI.getSessionAsync(playerId).whenComplete((session, sessionError) -> {
                    if (activeError != null || sessionError != null || !gui.matchesToken(token)) {
                        return;
                    }
                    StatsData stats = buildStatsData(player, gui, 0, session);
                    PlaylistData playlist = nowPlayingPlaylist(activeResult);
                    onEntityIfOnline(player, () -> {
                        if (gui.matchesToken(token)) {
                            renderPage(player, gui, view, token, SongsData.empty(), playlist, null, stats,
                                    settingsData);
                        }
                    });
                }));
    }

    /** The full stats snapshot: immutable {@code StatsAPI} data + playlist count + live playback. */
    private StatsData buildStatsData(Player player, PlayerGui gui, int playlistCount,
                                     Optional<PlaybackSession> session) {
        LivePlayback live = livePlayback(session);
        return StatsData.of(statsAPI.getStats(player.getUniqueId()), live.songId, live.artist, live.state,
                live.startedAtMillis, live.positionSeconds, live.lengthSeconds, playlistCount);
    }

    /** Converts the active playlist snapshot into the queue preview used by the Now Playing screen. */
    private PlaylistData nowPlayingPlaylist(PlaylistResult activeResult) {
        if (activeResult instanceof PlaylistResult.Active(var snapshot)) {
            return PlaylistData.playlist(snapshot.getPlaylistName(), snapshot.getEffectiveOrder(), snapshot.getRepeat(),
                    snapshot.isShuffle(), Map.of(), snapshot.getCurrentSongId(), snapshot.isActive(),
                    snapshot.getCurrentIndex());
        }
        return PlaylistData.empty();
    }

    /**
     * Ticker path: recomputes only the live playback fields from the current
     * session and re-renders in place, keeping the accumulated statistics and
     * playlist count untouched. Runs on the entity thread via the ticker, and
     * reads the session without blocking the main/global thread.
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
                if (!player.isOnline() || !"stats".equals(gui.view())) {
                    return;
                }
                LivePlayback live = livePlayback(session);
                StatsData refreshed = StatsData.of(current.stats(), live.songId, live.artist, live.state,
                        live.startedAtMillis, live.positionSeconds, live.lengthSeconds, current.playlistCount());
                gui.setStatsData(refreshed);

                MenuView view = views.get("stats");
                if (view == null) {
                    return;
                }
                Inventory inv = gui.inventory();
                if (inv == null) {
                    return;
                }
                ViewRequest request = new ViewRequest(view.id(), gui.page(), null, gui.renderToken(),
                        settings.accentArgb(), pageSize(player), permissionsOf(player),
                        SongsData.empty(), PlaylistData.empty(), null, refreshed, SettingsData.empty(),
                        gui.transport());
                MenuPage pageModel = view.render(messages, request);
                MenuPage previous = gui.currentPage();
                boolean sameInventory = gui.renderedInventory() == inv;
                gui.setCurrentPage(pageModel);
                gui.setRenderedInventory(inv);
                if (sameInventory) {
                    renderer.renderDiff(inv, previous, pageModel);
                } else {
                    renderer.render(inv, pageModel);
                }
            });
        });
    }

    /** Live updates for the Now Playing screen: refresh progress, queue preview, and state in place. */
    void refreshNowPlayingLive(Player player, PlayerGui gui) {
        if (!"now-playing".equals(gui.view())) {
            return;
        }
        MenuView view = views.get("now-playing");
        if (view == null) {
            return;
        }
        SettingsData settingsData = SettingsData.of(settingsAPI.getSettings(player.getUniqueId()));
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
                        StatsData stats = buildStatsData(player, gui, 0, session);
                        PlaylistData playlist = nowPlayingPlaylist(activeResult);
                        Inventory inv = gui.inventory();
                        if (inv == null) {
                            return;
                        }
                        ViewRequest request = new ViewRequest(view.id(), gui.page(), null, gui.renderToken(),
                                settings.accentArgb(), pageSize(player), permissionsOf(player), SongsData.empty(),
                                playlist, null, stats, settingsData, gui.transport());
                        MenuPage pageModel = view.render(messages, request);
                        MenuPage previous = gui.currentPage();
                        boolean sameInventory = gui.renderedInventory() == inv;
                        gui.setCurrentPage(pageModel);
                        gui.setRenderedInventory(inv);
                        if (sameInventory) {
                            renderer.renderDiff(inv, previous, pageModel);
                        } else {
                            renderer.render(inv, pageModel);
                        }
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
                current.getStartedAtMillis(), positionSeconds, song.durationSeconds());
    }

    private record LivePlayback(String songId, String artist, PlaybackState state,
                                long startedAtMillis, double positionSeconds, double lengthSeconds) {
        static LivePlayback none() {
            return new LivePlayback(null, null, PlaybackState.STOPPED, 0, 0, 0);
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
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), data);
    }

    /** A Settings category page: the same snapshot plus which category it shows. */
    private void renderSettingsCategory(Player player, PlayerGui gui, long token) {
        MenuView view = views.get("settings-category");
        SettingsCategory category = gui.settingsCategory() == null
                ? SettingsCategory.AUDIO : gui.settingsCategory();
        SettingsData data = SettingsData.of(settingsAPI.getSettings(player.getUniqueId()), category);
        renderPage(player, gui, view, token, SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), data);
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

    /** Opens the create-playlist wizard screen, or (from that screen) the name prompt. */
    private void openCreatePlaylist(Player player, PlayerGui gui) {
        if ("create-playlist".equals(gui.view())) {
            openCreateNamePrompt(player, gui);
            return;
        }
        MenuView view = views.get("create-playlist");
        if (view == null) {
            return;
        }
        String current = gui.stack().peek();
        if (view.parentId() != null && !view.parentId().equals(current)) {
            return;
        }
        if (!gui.stack().push("create-playlist")) {
            return;
        }
        gui.setSearchQuery(null);
        gui.setFavoritesOnly(false);
        render(player, gui, "create-playlist", 1);
    }

    private void openCreateNamePrompt(Player player, PlayerGui gui) {
        gui.invalidateRender();
        anvilPrompt.open(player,
                messages.format("gui.playlists.create.title"),
                messages.format("gui.playlists.create.hint"),
                text -> platform.runOnEntity(player, () -> handleCreateName(player, gui, text)),
                () -> platform.runOnEntity(player, () -> {
                    if (player.isOnline()) {
                        render(player, gui, "create-playlist", 1);
                    }
                }));
    }

    /** Create wizard naming step: create() validates; on success open the empty editor. */
    private void handleCreateName(Player player, PlayerGui gui, String text) {
        String name = text == null ? "" : text.trim();
        if (name.isEmpty()) {
            onEntityIfOnline(player, () -> {
                player.sendMessage(messages.prefixed("playlist.errors.name-blank"));
                openCreateNamePrompt(player, gui);
            });
            return;
        }
        playlists(player).create(name).whenComplete((result, error) -> {
            if (error != null) {
                onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("errors.internal"));
                    returnToBrowser(player, gui);
                });
                return;
            }
            switch (result) {
                case PlaylistResult.Created(var playlist) -> onEntityIfOnline(player, () -> {
                    gui.setPlaylistName(playlist.getName());
                    gui.setEditorCreateMode(true);
                    gui.setPlaylistSelection(List.of());
                    gui.setPlaylistSongs(List.of());
                    openEditor(player, gui);
                });
                case PlaylistResult.InvalidName(String reason) -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed(reason));
                    openCreateNamePrompt(player, gui);
                });
                case PlaylistResult.LimitReached(int max) -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("playlist.errors.limit-reached", "max", String.valueOf(max)));
                    returnToBrowser(player, gui);
                });
                default -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("errors.internal"));
                    returnToBrowser(player, gui);
                });
            }
        });
    }

    private void returnToBrowser(Player player, PlayerGui gui) {
        popTo(gui, "playlists");
        render(player, gui, "playlists", 1);
    }

    /** Opens the playlist view for the named playlist. */
    private void openPlaylist(Player player, PlayerGui gui, String name) {
        String current = gui.stack().peek();
        MenuView view = views.get("playlist");
        if (view == null || (view.parentId() != null && !view.parentId().equals(current))) {
            return;
        }
        if (!gui.stack().push("playlist")) {
            return;
        }
        gui.setSearchQuery(null);
        gui.setFavoritesOnly(false);
        gui.setPlaylistName(name);
        gui.setEditorCreateMode(false);
        render(player, gui, "playlist", 1);
    }

    /** Opens the editor for an existing playlist; pre-selects its current songs. */
    private void editPlaylist(Player player, PlayerGui gui, String name) {
        gui.setPlaylistName(name);
        gui.setEditorCreateMode(false);
        playlists(player).show(name).whenComplete((result, error) -> {
            if (result instanceof PlaylistResult.Shown(var snapshot)) {
                gui.setPlaylistSelection(new ArrayList<>(snapshot.getEffectiveOrder()));
                gui.setPlaylistSongs(new ArrayList<>(snapshot.getEffectiveOrder()));
            }
            onEntityIfOnline(player, () -> {
                if (player.isOnline()) {
                    openEditor(player, gui);
                }
            });
        });
    }

    /** Pushes the editor onto the stack and renders it with the current context. */
    private void openEditor(Player player, PlayerGui gui) {
        MenuView view = views.get("playlist-editor");
        if (view == null) {
            return;
        }
        if (!gui.stack().push("playlist-editor")) {
            return;
        }
        gui.setSearchQuery(null);
        gui.setFavoritesOnly(false);
        render(player, gui, "playlist-editor", 1);
    }

    /** Rename flow: anvil prompt, then rename() with the original name. */
    private void openRename(Player player, PlayerGui gui, String name) {
        gui.invalidateRender();
        anvilPrompt.open(player,
                messages.format("gui.playlist.rename.title"),
                messages.format("gui.playlist.rename.hint"),
                text -> platform.runOnEntity(player, () -> handleRename(player, gui, name, text)),
                () -> platform.runOnEntity(player, () -> {
                    if (player.isOnline()) {
                        render(player, gui, "playlist", 1);
                    }
                }));
    }

    private void handleRename(Player player, PlayerGui gui, String from, String text) {
        String to = text == null ? "" : text.trim();
        if (to.isEmpty() || to.equalsIgnoreCase(from)) {
            onEntityIfOnline(player, () -> {
                player.sendMessage(messages.prefixed("playlist.errors.name-blank"));
                openRename(player, gui, from);
            });
            return;
        }
        playlists(player).rename(from, to).whenComplete((result, error) -> {
            if (error != null) {
                onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("errors.internal"));
                    render(player, gui, "playlist", 1);
                });
                return;
            }
            switch (result) {
                case PlaylistResult.Renamed(var playlist) -> onEntityIfOnline(player, () -> {
                    gui.setPlaylistName(playlist.getName());
                    render(player, gui, "playlist", 1);
                });
                case PlaylistResult.InvalidName(String reason) -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed(reason));
                    openRename(player, gui, from);
                });
                case PlaylistResult.NotFound(String ignored) -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("playlist.errors.not-found", "playlist", from));
                    returnToBrowser(player, gui);
                });
                default -> onEntityIfOnline(player, () -> {
                    player.sendMessage(messages.prefixed("errors.internal"));
                    render(player, gui, "playlist", 1);
                });
            }
        });
    }

    /** Playlist primary Play: start playing the named playlist. */
    private void playPlaylist(Player player, PlayerGui gui, String name) {
        UUID playerId = player.getUniqueId();
        playlists(player).start(playerId, name).whenComplete((result, error) -> {
            String feedback;
            if (error != null) {
                feedback = messages.prefixed("errors.internal");
            } else {
                feedback = switch (result) {
                    case PlaylistResult.Started(var snapshot) ->
                            messages.prefixed("playlist.started", "playlist", snapshot.getPlaylistName());
                    case PlaylistResult.EmptyPlaylist(String playlist) ->
                            messages.prefixed("playlist.errors.empty", "playlist", playlist);
                    case PlaylistResult.NotFound(String playlist) ->
                            messages.prefixed("playlist.errors.not-found", "playlist", playlist);
                    default -> messages.prefixed("errors.internal");
                };
            }
            onEntityIfOnline(player, () -> {
                player.sendMessage(feedback);
                render(player, gui, gui.view(), gui.page());
            });
        });
    }

    /** Playlist row click: start the playlist at the clicked song. */
    private void playPlaylistAt(Player player, PlayerGui gui, String name, int index) {
        playlists(player).startAt(player.getUniqueId(), name, index)
                .whenComplete((result, error) -> onEntityIfOnline(player,
                        () -> render(player, gui, gui.view(), gui.page())));
    }

    /** Playlist primary Stop: stop the player's active session. */
    private void stopPlaylist(Player player, PlayerGui gui) {
        playlists(player).stop(player.getUniqueId()).whenComplete((result, error) -> {
            String feedback = error != null
                    ? messages.prefixed("errors.internal")
                    : switch (result) {
                        case PlaylistResult.Stopped(var ignored) -> messages.prefixed("playlist.stopped");
                        case PlaylistResult.NoActive() -> messages.prefixed("playlist.none-active");
                        default -> messages.prefixed("errors.internal");
                    };
            onEntityIfOnline(player, () -> {
                player.sendMessage(feedback);
                render(player, gui, gui.view(), gui.page());
            });
        });
    }

    /** Editor row toggle: add (append) or remove, preserving order, then re-render. */
    private void toggleSelection(Player player, PlayerGui gui, String songName) {
        List<String> selection = new ArrayList<>(gui.playlistSelection());
        if (selection.contains(songName)) {
            selection.remove(songName);
        } else {
            selection.add(songName);
        }
        gui.setPlaylistSelection(selection);
        render(player, gui, "playlist-editor", gui.page());
    }

    private void selectAllSongs(Player player, PlayerGui gui) {
        List<String> library = new ArrayList<>(musicAPI.listSongs());
        List<String> selection = new ArrayList<>(gui.playlistSelection());
        for (String song : library) {
            if (!selection.contains(song)) {
                selection.add(song);
            }
        }
        gui.setPlaylistSelection(selection);
        render(player, gui, "playlist-editor", gui.page());
    }

    private void clearSelection(Player player, PlayerGui gui) {
        gui.setPlaylistSelection(List.of());
        render(player, gui, "playlist-editor", gui.page());
    }

    // ------------------------------------------------------------------
    // Confirm dialog
    // ------------------------------------------------------------------

    private void requestConfirm(Player player, PlayerGui gui, PlayerGui.ConfirmKind kind, String name) {
        int count = kind == PlayerGui.ConfirmKind.SAVE_PLAYLIST
                ? gui.playlistSelection().size() : 0;
        gui.setPendingConfirm(new PlayerGui.PendingConfirm(kind, name, count, gui.editorCreateMode()));
        if (!gui.stack().push("confirm")) {
            return;
        }
        render(player, gui, "confirm", 1);
    }

    /** Confirm button: the editor opens the save dialog; the dialog executes the pending action. */
    private void handleConfirm(Player player, PlayerGui gui) {
        if ("playlist-editor".equals(gui.view())) {
            requestConfirm(player, gui, PlayerGui.ConfirmKind.SAVE_PLAYLIST, gui.playlistName());
            return;
        }
        executeConfirm(player, gui);
    }

    private void executeConfirm(Player player, PlayerGui gui) {
        PlayerGui.PendingConfirm pending = gui.pendingConfirm();
        if (pending == null) {
            return;
        }
        gui.setPendingConfirm(null);
        gui.stack().pop(); // drop "confirm"

        CompletableFuture<PlaylistResult> future = switch (pending.kind()) {
            case DELETE_PLAYLIST -> playlists(player).delete(pending.playlistName());
            case CLEAR_PLAYLIST -> playlists(player).clear(pending.playlistName());
            case SAVE_PLAYLIST -> playlists(player).setSongs(pending.playlistName(), gui.playlistSelection());
        };
        future.whenComplete((result, error) -> {
            String feedback = error != null ? messages.prefixed("errors.internal")
                    : switch (result) {
                        case PlaylistResult.Deleted(var playlist) ->
                                messages.prefixed("playlist.deleted", "playlist", playlist.getName());
                        case PlaylistResult.Cleared(var playlist) ->
                                messages.prefixed("playlist.cleared", "playlist", playlist.getName());
                        case PlaylistResult.Updated(var playlist) ->
                                messages.prefixed("playlist.updated", "playlist", playlist.getName());
                        case PlaylistResult.NotFound(String name) ->
                                messages.prefixed("playlist.errors.not-found", "playlist", name);
                        case PlaylistResult.MissingSong(String song) ->
                                messages.prefixed("playlist.errors.missing-song", "song", song);
                        default -> messages.prefixed("errors.internal");
                    };
            onEntityIfOnline(player, () -> {
                player.sendMessage(feedback);
                returnToAfterConfirm(player, gui, pending);
            });
        });
    }

    /** Navigates back to the view appropriate after the confirmed action landed. */
    private void returnToAfterConfirm(Player player, PlayerGui gui, PlayerGui.PendingConfirm pending) {
        switch (pending.kind()) {
            case DELETE_PLAYLIST -> {
                popTo(gui, "playlists");
                render(player, gui, "playlists", 1);
            }
            case CLEAR_PLAYLIST -> {
                popTo(gui, "playlist");
                render(player, gui, "playlist", 1);
            }
            case SAVE_PLAYLIST -> {
                gui.setEditorCreateMode(false);
                popTo(gui, "playlists");
                gui.stack().push("playlist");
                render(player, gui, "playlist", 1);
            }
        }
    }

    /** Cancel: from the editor or the confirm dialog, abandon without an API call. */
    private void cancel(Player player, PlayerGui gui) {
        gui.setPendingConfirm(null);
        gui.stack().pop();
        String parent = gui.stack().peek();
        if (parent == null) {
            player.closeInventory();
            return;
        }
        render(player, gui, parent, 1);
    }

    private ConfirmData confirmData(PlayerGui gui) {
        PlayerGui.PendingConfirm pending = gui.pendingConfirm();
        if (pending == null) {
            return null;
        }
        String name = pending.playlistName() == null ? "" : pending.playlistName();
        String title;
        List<String> lore;
        switch (pending.kind()) {
            case DELETE_PLAYLIST -> {
                title = messages.format("gui.confirm.delete.title", "playlist", name);
                lore = List.of(messages.format("gui.confirm.delete.lore"));
            }
            case CLEAR_PLAYLIST -> {
                title = messages.format("gui.confirm.clear.title", "playlist", name);
                lore = List.of(messages.format("gui.confirm.clear.lore"));
            }
            case SAVE_PLAYLIST -> {
                String count = String.valueOf(pending.songCount());
                title = messages.format(pending.createMode()
                                ? "gui.confirm.save.create.title" : "gui.confirm.save.overwrite.title",
                        "playlist", name, "count", count);
                lore = List.of(messages.format("gui.confirm.save.lore"));
            }
            default -> {
                return null;
            }
        }
        return new ConfirmData(title,
                messages.format("gui.confirm.confirm"),
                messages.format("gui.confirm.cancel"),
                lore);
    }

    private void popTo(PlayerGui gui, String viewId) {
        while (gui.stack().depth() > 0 && !viewId.equals(gui.stack().peek())) {
            gui.stack().pop();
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

    private static String IconFactory_color(String text) {
        return com.tofemusic.messages.Messages.colorize(text);
    }
}
