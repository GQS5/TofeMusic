package com.tofemusic.gui;

import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.NowPlayingData;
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
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.modules.group.DefaultMusicService;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import com.tofemusic.modules.individual.IndividualPlaybackService;
import com.tofemusic.modules.individual.IndividualProgress;
import com.tofemusic.modules.individual.IndividualResult;
import com.tofemusic.modules.individual.IndividualStatus;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Executes player GUI actions and renders the player screens.
 *
 * <h2>Service boundary</h2>
 * Every playback action (play, queue, pause, resume, stop, previous, next,
 * repeat, queue removal/clear) goes through {@link IndividualPlaybackService},
 * resolved per call from {@link GuiServices}. The controller never sees the
 * playback engine or its dispatcher. In Group mode there is no Individual
 * service: the screens become read-only views of the region/default source
 * and no Group control is exposed to the player.
 *
 * <h2>Threading</h2>
 * Entry points run on the player's entity thread (click handler, ticker task).
 * Service futures complete on other threads; every completion is re-dispatched
 * through {@link PlatformScheduler#runOnEntity} and dropped when the session
 * was closed or replaced meanwhile. Storage (favorites/settings) is written
 * asynchronously by the shared stores; nothing here blocks on a future.
 */
final class PlayerGuiController {

    private final Map<String, MenuView> views;
    private final InventoryRenderer renderer;
    private final Messages messages;
    private final GuiSettings settings;
    private final GuiServices services;
    private final SongCatalog catalog;
    private final PlatformScheduler platform;
    private final FavoritesAPI favoritesAPI;
    private final StatsAPI statsAPI;
    private final SettingsAPI settingsAPI;

    PlayerGuiController(Map<String, MenuView> views, InventoryRenderer renderer, Messages messages,
                        GuiSettings settings, GuiServices services, SongCatalog catalog,
                        PlatformScheduler platform, FavoritesAPI favoritesAPI, StatsAPI statsAPI,
                        SettingsAPI settingsAPI) {
        this.views = views;
        this.renderer = renderer;
        this.messages = messages;
        this.settings = settings;
        this.services = services;
        this.catalog = catalog;
        this.platform = platform;
        this.favoritesAPI = favoritesAPI;
        this.statsAPI = statsAPI;
        this.settingsAPI = settingsAPI;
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

    // ------------------------------------------------------------------
    // Open / close
    // ------------------------------------------------------------------

    /** Opens the session's inventory on the root view. Entity thread only. */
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
        ViewRequest request = new ViewRequest(rootId, gui.page(), pageSize(player), permissionsOf(player),
                SongsData.empty(), QueueData.empty(), StatsData.empty(), SettingsData.empty(),
                gui.transport(), gui.nowPlayingData());
        MenuPage pageModel = view.render(messages, request);
        gui.setPage(pageModel.page());
        gui.setCurrentPage(pageModel);

        String title = Messages.colorize(messages.format("gui.title"));
        Inventory inv = player.getServer().createInventory(gui.holder(), Slots.SIZE, title);
        gui.setInventory(inv);
        renderer.render(inv, pageModel);
        gui.setRenderedInventory(inv);
        player.openInventory(inv);
        refreshLive(player, gui);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    void handle(Player player, PlayerGui gui, MenuAction action) {
        switch (action) {
            case MenuAction.Open(var viewId) -> openView(player, gui, viewId);
            case MenuAction.Back() -> back(player, gui);
            case MenuAction.NextPage() -> render(player, gui, gui.view(), gui.page() + 1);
            case MenuAction.PreviousPage() -> render(player, gui, gui.view(), Math.max(1, gui.page() - 1));
            case MenuAction.Refresh() -> render(player, gui, gui.view(), gui.page());
            // Every playback action re-checks, at click time, the same permission
            // nodes the matching command requires (R-10).
            case MenuAction.PlaySong(String songName) -> {
                if (permitted(player, LEGACY_PLAY, SESSION)) {
                    playback(player, gui, service -> service.play(player.getUniqueId(), songName));
                }
            }
            case MenuAction.EnqueueSong(String songName) -> {
                if (permitted(player, QUEUE)) {
                    playback(player, gui, service -> service.enqueue(player.getUniqueId(), songName));
                }
            }
            case MenuAction.ToggleFavorite(String songName) -> toggleFavorite(player, gui, songName);
            case MenuAction.Repeat() -> {
                if (permitted(player, SETTINGS)) {
                    toggleRepeat(player, gui);
                }
            }
            case MenuAction.OpenFavorites() -> openFavorites(player, gui);
            case MenuAction.NextSetting(String key) -> changeSetting(player, gui, key, true);
            case MenuAction.PreviousSetting(String key) -> changeSetting(player, gui, key, false);
            case MenuAction.OpenSettingsCategory(String category) -> openSettingsCategory(player, gui, category);
            case MenuAction.PreviousTrack() -> {
                if (permitted(player, CONTROL)) {
                    playback(player, gui, service -> service.previous(player.getUniqueId()));
                }
            }
            case MenuAction.NextTrack() -> {
                if (permitted(player, CONTROL)) {
                    playback(player, gui, service -> service.next(player.getUniqueId()));
                }
            }
            case MenuAction.PauseResume() -> pauseResume(player, gui);
            case MenuAction.Stop() -> {
                if (permitted(player, LEGACY_STOP, SESSION)) {
                    playback(player, gui, service -> service.stop(player.getUniqueId()));
                }
            }
            case MenuAction.ClearQueue() -> {
                if (permitted(player, QUEUE)) {
                    playback(player, gui, service -> service.clearQueue(player.getUniqueId()));
                }
            }
            case MenuAction.RemoveFromQueue(int position, String songId) -> {
                if (permitted(player, QUEUE)) {
                    removeFromQueue(player, gui, position, songId);
                }
            }
            case MenuAction.Inform(String key) -> player.sendMessage(messages.prefixed(key));
            default -> {
                // Administrator actions never reach the player controller.
            }
        }
    }

    /**
     * Runs one Individual playback request. A second mutating click while the
     * first is in flight is ignored; the result is reported in chat and the
     * screen refreshes - unless the session was closed or replaced meanwhile.
     */
    private void playback(Player player, PlayerGui gui,
                          Function<IndividualPlaybackService, CompletableFuture<IndividualResult>> call) {
        Optional<IndividualPlaybackService> service = services.individual();
        if (service.isEmpty()) {
            player.sendMessage(messages.prefixed("gui.feedback.group-managed"));
            return;
        }
        if (!gui.tryBeginAction()) {
            return;
        }
        CompletableFuture<IndividualResult> future;
        try {
            future = call.apply(service.get());
        } catch (RuntimeException e) {
            gui.endAction();
            player.sendMessage(messages.prefixed("errors.internal"));
            return;
        }
        future.whenComplete((result, error) -> platform.runOnEntity(player, () -> {
            gui.endAction();
            if (!player.isOnline()) {
                return;
            }
            // Chat feedback answers the player's own click even if they closed
            // the menu; GUI state is only touched for the live session.
            player.sendMessage(error != null || result == null
                    ? messages.prefixed("errors.internal")
                    : GuiFeedback.individual(messages, result));
            if (!gui.isDisposed()) {
                refreshAfterAction(player, gui);
            }
        }, gui::endAction));
    }

    private void refreshAfterAction(Player player, PlayerGui gui) {
        if ("songs".equals(gui.view())) {
            render(player, gui, "songs", gui.page());
        } else {
            refreshLive(player, gui);
        }
    }

    private void pauseResume(Player player, PlayerGui gui) {
        UUID id = player.getUniqueId();
        // Decide from the service's current state, not from what the page last showed.
        boolean paused = services.individual().flatMap(service -> service.status(id))
                .map(status -> status.state() == PlaybackState.PAUSED)
                .orElseGet(() -> gui.transport().isPaused());
        if (!permitted(player, paused ? LEGACY_RESUME : LEGACY_PAUSE, SESSION)) {
            return;
        }
        playback(player, gui, service -> paused ? service.resume(id) : service.pause(id));
    }

    /** Removes a queued song after checking the queue did not move since the page was drawn. */
    private void removeFromQueue(Player player, PlayerGui gui, int position, String songId) {
        Optional<IndividualPlaybackService> service = services.individual();
        if (service.isEmpty()) {
            player.sendMessage(messages.prefixed("gui.feedback.group-managed"));
            return;
        }
        List<String> queue = service.get().queue(player.getUniqueId());
        if (position < 1 || position > queue.size() || !queue.get(position - 1).equals(songId)) {
            player.sendMessage(messages.prefixed("gui.feedback.queue-changed"));
            refreshLive(player, gui);
            return;
        }
        playback(player, gui, s -> s.removeFromQueue(player.getUniqueId(), position, songId));
    }

    /** Bar Repeat: one on/off toggle for the current song, no mode cycling (0.9.0 decision). */
    private void toggleRepeat(Player player, PlayerGui gui) {
        Optional<IndividualPlaybackService> service = services.individual();
        if (service.isEmpty()) {
            player.sendMessage(messages.prefixed("gui.feedback.group-managed"));
            return;
        }
        UUID playerId = player.getUniqueId();
        boolean on = service.get().repeat(playerId) != RepeatMode.NONE;
        RepeatMode stored = service.get().setRepeat(playerId, on ? RepeatMode.NONE : RepeatMode.ONE);
        player.sendMessage(messages.prefixed("individual.repeat", "value",
                NowPlayingView.repeatLabel(messages, stored)));
        refreshLive(player, gui);
    }

    /** Right-click on a song row: flips the favorite state and re-renders at once. */
    private void toggleFavorite(Player player, PlayerGui gui, String songName) {
        UUID playerId = player.getUniqueId();
        Optional<IndividualPlaybackService> service = services.individual();
        if (service.isPresent()) {
            service.get().toggleFavorite(playerId, songName);
        } else {
            favoritesAPI.toggle(playerId, songName);
        }
        render(player, gui, gui.view(), gui.page());
    }

    private Set<String> favoritesOf(UUID playerId) {
        return services.individual().map(service -> service.favorites(playerId))
                .orElseGet(() -> favoritesAPI.list(playerId));
    }

    /** Main Menu Favorites card: open the Songs menu in favorites mode. */
    private void openFavorites(Player player, PlayerGui gui) {
        gui.setFavoritesOnly(true);
        if (!"songs".equals(gui.view()) && !gui.stack().push("songs")) {
            return;
        }
        render(player, gui, "songs", 1);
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
        if (viewId.equals(current)) {
            render(player, gui, viewId, gui.page());
            return;
        }
        if (!gui.stack().push(viewId)) {
            return;
        }
        render(player, gui, viewId, 1);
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

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render(Player player, PlayerGui gui, String viewId, int page) {
        MenuView view = views.get(viewId);
        if (view == null || gui.isDisposed()) {
            return;
        }
        gui.setView(viewId);
        gui.setPage(page);
        long token = gui.invalidateRender();

        if (view instanceof SongsView songsView) {
            renderSongs(player, gui, songsView, token);
        } else if (view instanceof StatsView) {
            gui.setStatsData(StatsData.loadingState());
            renderPage(player, gui, view, SongsData.empty(), StatsData.loadingState(), SettingsData.empty());
            refreshLive(player, gui);
        } else if (view instanceof NowPlayingView) {
            if (gui.nowPlayingData() == null) {
                gui.setNowPlayingData(NowPlayingData.loadingState());
            }
            renderPage(player, gui, view, SongsData.empty(), StatsData.empty(), SettingsData.empty());
            refreshLive(player, gui);
        } else if (view instanceof SettingsCategoryView) {
            SettingsCategory category = gui.settingsCategory() == null
                    ? SettingsCategory.AUDIO : gui.settingsCategory();
            renderPage(player, gui, view, SongsData.empty(), StatsData.empty(),
                    SettingsData.of(settingsAPI.getSettings(player.getUniqueId()), category));
        } else if (view instanceof SettingsView) {
            renderPage(player, gui, view, SongsData.empty(), StatsData.empty(),
                    SettingsData.of(settingsAPI.getSettings(player.getUniqueId())));
        } else {
            renderPage(player, gui, view, SongsData.empty(), StatsData.empty(), SettingsData.empty());
        }
    }

    /**
     * Renders a view with a fully built payload and writes only the changed
     * slots when the same inventory already shows a page of the same view.
     */
    private void renderPage(Player player, PlayerGui gui, MenuView view, SongsData songs, StatsData stats,
                            SettingsData settingsData) {
        ViewRequest request = new ViewRequest(view.id(), gui.page(), pageSize(player),
                permissionsOf(player), songs, QueueData.empty(), stats, settingsData, gui.transport(),
                gui.nowPlayingData());
        MenuPage pageModel = view.render(messages, request);
        gui.setPage(pageModel.page());
        MenuPage previous = gui.currentPage();
        gui.setCurrentPage(pageModel);

        Inventory inv = gui.inventory();
        if (inv == null) {
            return;
        }
        boolean sameInventory = gui.renderedInventory() == inv;
        gui.setRenderedInventory(inv);
        if (sameInventory) {
            renderer.renderDiff(inv, previous, pageModel);
        } else {
            renderer.render(inv, pageModel);
        }
    }

    /**
     * Songs provisioning: render a LOADING page immediately, then resolve
     * metadata lazily for the current page only. The library index, favorites
     * and current song are in-memory reads; only missing page metadata is
     * loaded, asynchronously, and the content render is dropped when the
     * player has moved on (render token) or closed the menu.
     */
    private void renderSongs(Player player, PlayerGui gui, SongsView view, long token) {
        int requestedPage = gui.page();
        boolean favoritesOnly = gui.favoritesOnly();
        renderPage(player, gui, view, SongsData.provisioning(favoritesOnly), StatsData.empty(),
                SettingsData.empty());

        UUID playerId = player.getUniqueId();
        List<String> library;
        try {
            library = new ArrayList<>(catalog.songIds());
        } catch (RuntimeException e) {
            renderPage(player, gui, view, SongsData.error(messages.format("errors.internal")),
                    StatsData.empty(), SettingsData.empty());
            return;
        }
        Set<String> favorites = favoritesOf(playerId);
        Set<String> unavailable = new HashSet<>();
        List<String> names;
        if (favoritesOnly) {
            // A favorite whose file was removed stays listed, clearly marked.
            Set<String> known = new HashSet<>(library);
            names = new ArrayList<>(favorites);
            for (String favorite : names) {
                if (!known.contains(favorite)) {
                    unavailable.add(favorite);
                }
            }
        } else {
            names = library;
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        boolean playable = services.individual().isPresent();
        String currentSongId = currentSong(playerId, gui);
        provisionSongs(player, gui, view, token, names, requestedPage, currentSongId, favoritesOnly,
                favorites, unavailable, playable);
    }

    private String currentSong(UUID playerId, PlayerGui gui) {
        return services.individual().flatMap(service -> service.status(playerId))
                .map(IndividualStatus::currentSong)
                .orElse(gui.transport().currentSongId());
    }

    private void provisionSongs(Player player, PlayerGui gui, SongsView view, long token, List<String> names,
                                int requestedPage, String currentSongId, boolean favoritesOnly,
                                Set<String> favorites, Set<String> unavailable, boolean playable) {
        SongsView.Provision provision = SongsView.planPage(names, requestedPage, pageSize(player),
                catalog::cached);
        gui.setPage(provision.page());

        Map<String, Song> metadata = new ConcurrentHashMap<>();
        for (String name : provision.pageNames()) {
            catalog.cached(name).ifPresent(song -> metadata.put(name, song));
        }
        Set<String> missing = ConcurrentHashMap.newKeySet();
        missing.addAll(unavailable);
        List<String> toLoad = provision.toLoad().stream().filter(name -> !unavailable.contains(name)).toList();
        if (toLoad.isEmpty()) {
            renderSongsContent(player, gui, view, token, names, metadata, currentSongId, favoritesOnly,
                    favorites, missing, playable);
            return;
        }
        List<CompletableFuture<Void>> loads = new ArrayList<>(toLoad.size());
        for (String name : toLoad) {
            loads.add(catalog.load(name).handle((song, error) -> {
                if (error == null && song.isPresent()) {
                    metadata.put(name, song.get());
                } else {
                    missing.add(name);
                }
                return null;
            }));
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, error) -> platform.runOnEntity(player, () -> {
                    if (player.isOnline() && gui.matchesToken(token)) {
                        renderSongsContent(player, gui, view, token, names, metadata, currentSongId,
                                favoritesOnly, favorites, missing, playable);
                    }
                }));
    }

    private void renderSongsContent(Player player, PlayerGui gui, SongsView view, long token, List<String> names,
                                    Map<String, Song> metadata, String currentSongId, boolean favoritesOnly,
                                    Set<String> favorites, Set<String> unavailable, boolean playable) {
        if (!gui.matchesToken(token)) {
            return;
        }
        renderPage(player, gui, view, SongsData.of(names, metadata, currentSongId, favorites, favoritesOnly,
                unavailable, playable), StatsData.empty(), SettingsData.empty());
    }

    // ------------------------------------------------------------------
    // Live state: one read per refresh feeds the bar, the player screen and
    // the statistics live rows.
    // ------------------------------------------------------------------

    /** What one live read produced. */
    record LiveState(NowPlayingData data, TransportContext transport) {
    }

    /**
     * Reads the live playback state and applies it on the entity thread. Only
     * the newest read is applied (bar sequence), and nothing is applied to a
     * closed or replaced session. Re-rendering is a diff: on most screens only
     * the bar slots change, on the player screen the progress card as well.
     */
    void refreshLive(Player player, PlayerGui gui) {
        if (gui.isDisposed()) {
            return;
        }
        long sequence = gui.nextBarSequence();
        CompletableFuture<LiveState> read;
        try {
            read = readLive(player.getUniqueId());
        } catch (RuntimeException e) {
            return;
        }
        read.whenComplete((live, error) -> {
            if (error != null || live == null) {
                return;
            }
            platform.runOnEntity(player, () -> {
                if (!player.isOnline() || !gui.isLatestBar(sequence)) {
                    return;
                }
                applyLive(player, gui, live);
            });
        });
    }

    /** Compatibility name for the bar refresh (playback events). */
    void refreshBar(Player player, PlayerGui gui) {
        refreshLive(player, gui);
    }

    private void applyLive(Player player, PlayerGui gui, LiveState live) {
        gui.setTransport(live.transport());
        String viewId = gui.view();
        MenuView view = viewId == null ? null : views.get(viewId);
        MenuPage current = gui.currentPage();
        if (view == null || current == null) {
            return;
        }
        if (view instanceof NowPlayingView) {
            gui.setNowPlayingData(live.data());
            renderPage(player, gui, view, SongsData.empty(), StatsData.empty(), SettingsData.empty());
            return;
        }
        if (view instanceof StatsView) {
            StatsData previous = gui.statsData();
            if (previous != null && previous.hasError()) {
                return;
            }
            NowPlayingData data = live.data();
            StatsData refreshed = StatsData.of(
                    previous == null || previous.isLoading()
                            ? statsAPI.getStats(player.getUniqueId()) : previous.stats(),
                    data.isActive() ? data.songId() : null, data.artist(), data.state(),
                    data.position(), data.length());
            gui.setStatsData(refreshed);
            renderPage(player, gui, view, SongsData.empty(), refreshed, SettingsData.empty());
            return;
        }
        MenuPage fresh = current.withBar(TransportBar.build(messages, live.transport()));
        gui.setCurrentPage(fresh);
        if (gui.inventory() != null) {
            renderer.renderDiff(gui.inventory(), current, fresh);
        }
    }

    /** One non-blocking live read from whichever service owns the player's music. */
    CompletableFuture<LiveState> readLive(UUID playerId) {
        Optional<IndividualPlaybackService> individual = services.individual();
        if (individual.isPresent()) {
            IndividualPlaybackService service = individual.get();
            Optional<IndividualStatus> status = service.status(playerId);
            RepeatMode repeat = service.repeat(playerId);
            return service.progress(playerId).handle((progress, error) ->
                    individualLive(status, repeat, error == null && progress != null
                            ? progress : Optional.empty()));
        }
        return CompletableFuture.completedFuture(managedLive(playerId));
    }

    private LiveState individualLive(Optional<IndividualStatus> status, RepeatMode repeat,
                                     Optional<IndividualProgress> progress) {
        String song = progress.map(IndividualProgress::songId)
                .orElseGet(() -> status.map(IndividualStatus::currentSong).orElse(null));
        PlaybackState state = progress.map(IndividualProgress::state)
                .orElseGet(() -> status.map(IndividualStatus::state).orElse(PlaybackState.STOPPED));
        if (progress.isEmpty() && state == PlaybackState.PLAYING) {
            state = PlaybackState.STOPPED;
        }
        Optional<Song> cached = song == null ? Optional.empty() : catalog.cached(song);
        String artist = progress.map(IndividualProgress::artist)
                .orElseGet(() -> cached.map(s -> s.metadata().author()).orElse(null));
        double position = progress.map(IndividualProgress::positionSeconds).orElse(0.0);
        double length = progress.map(IndividualProgress::lengthSeconds).filter(l -> l > 0)
                .orElseGet(() -> cached.map(Song::durationSeconds).orElse(0.0));
        List<String> queue = status.map(IndividualStatus::queue).orElse(List.of());
        int history = status.map(IndividualStatus::historySize).orElse(0);
        NowPlayingData data = new NowPlayingData(NowPlayingData.Source.INDIVIDUAL, null, song, artist, state,
                position, length, repeat, queue, history, false);
        boolean active = data.isActive();
        TransportContext transport = new TransportContext(state, active ? song : null, active ? artist : null,
                position, length, TransportContext.repeatOn(repeat), false,
                history > 0, !queue.isEmpty() || (active && repeat == RepeatMode.ALL), true);
        return new LiveState(data, transport);
    }

    /**
     * Group mode: the player's music belongs to a region or the default
     * soundtrack. Read-only, in-memory queries; no control is offered.
     */
    private LiveState managedLive(UUID playerId) {
        Optional<DefaultMusicService> defaults = services.defaultMusic();
        Optional<GroupPlaybackService> group = services.group();
        NowPlayingData.Source source = NowPlayingData.Source.NONE;
        String sourceName = null;
        String song = null;
        double position = 0;
        RepeatMode repeat = RepeatMode.NONE;
        PlayerMusicSourceState state = defaults.flatMap(service -> service.currentSource(playerId)).orElse(null);
        if (state != null && state.region() != null && group.isPresent()) {
            source = NowPlayingData.Source.REGION;
            sourceName = state.region();
            Optional<GroupStatus> region = group.get().status(state.region());
            song = state.song() != null ? state.song() : region.map(GroupStatus::currentSong).orElse(null);
            if (region.isPresent()) {
                repeat = region.get().repeat();
                if (region.get().mode() == GroupPlaybackMode.SYNC) {
                    position = region.get().positionSeconds();
                }
            }
        } else if (state != null && state.kind() != PlayerMusicSourceState.Kind.SILENT) {
            source = NowPlayingData.Source.DEFAULT;
            sourceName = state.playlist();
            song = state.song();
            repeat = defaults.map(service -> service.config().repeat()).orElse(RepeatMode.NONE);
        } else if (group.isPresent()) {
            for (GroupStatus status : group.get().sessions()) {
                if (status.participants().contains(playerId)) {
                    source = NowPlayingData.Source.REGION;
                    sourceName = status.region();
                    song = status.currentSong();
                    repeat = status.repeat();
                    position = status.mode() == GroupPlaybackMode.SYNC ? status.positionSeconds() : 0;
                    break;
                }
            }
        }
        Optional<Song> cached = song == null ? Optional.empty() : catalog.cached(song);
        String artist = cached.map(s -> s.metadata().author()).orElse(null);
        // A shared SYNC timeline has a known position; per-player timelines do not.
        double length = position > 0 ? cached.map(Song::durationSeconds).orElse(0.0) : 0.0;
        PlaybackState playback = song == null ? PlaybackState.STOPPED : PlaybackState.PLAYING;
        NowPlayingData data = new NowPlayingData(source, sourceName, song, artist, playback, position, length,
                repeat, List.of(), 0, false);
        TransportContext transport = new TransportContext(playback, song, artist, position, length,
                TransportContext.repeatOn(repeat), false, false, false, false);
        return new LiveState(data, transport);
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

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
     * A Settings row was clicked: apply the change through the existing
     * settings model (left-click advances, right-click reverses), then
     * re-render so the new value shows immediately. Repeat goes through the
     * Individual service so the live session and the stored preference stay in
     * step. Persistence runs on the settings store's I/O thread.
     */
    private void changeSetting(Player player, PlayerGui gui, String key, boolean forward) {
        SettingKey settingKey = parseSettingKey(key);
        if (settingKey == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        Optional<IndividualPlaybackService> individual = services.individual();
        if (settingKey == SettingKey.REPEAT && individual.isPresent()) {
            PlayerSettings current = settingsAPI.getSettings(playerId);
            PlayerSettings target = forward ? current.next(SettingKey.REPEAT) : current.previous(SettingKey.REPEAT);
            individual.get().setRepeat(playerId, target.repeatMode());
        } else if (forward) {
            settingsAPI.next(playerId, settingKey);
        } else {
            settingsAPI.previous(playerId, settingKey);
        }
        render(player, gui, gui.view(), gui.page());
        refreshLive(player, gui);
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

    private static final String LEGACY_PLAY = com.tofemusic.command.Permissions.PLAY;
    private static final String LEGACY_STOP = com.tofemusic.command.Permissions.STOP;
    private static final String LEGACY_PAUSE = com.tofemusic.command.Permissions.PAUSE;
    private static final String LEGACY_RESUME = com.tofemusic.command.Permissions.RESUME;
    private static final String SESSION = com.tofemusic.core.command.Permissions.node("individual", "session");
    private static final String QUEUE = com.tofemusic.core.command.Permissions.node("individual", "queue");
    private static final String CONTROL = com.tofemusic.core.command.Permissions.node("individual", "control");
    private static final String SETTINGS = com.tofemusic.core.command.Permissions.node("individual", "settings");

    /**
     * True when the player holds every node (admin and wildcard imply all, as
     * for commands); otherwise tells the player which node is missing.
     */
    private boolean permitted(Player player, String... nodes) {
        for (String node : nodes) {
            if (!com.tofemusic.core.command.Permissions.has(player::hasPermission, node)) {
                player.sendMessage(messages.prefixed("errors.no-permission", "permission", node));
                return false;
            }
        }
        return true;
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
