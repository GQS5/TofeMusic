package com.tofemusic.gui;

import com.tofemusic.gui.render.IconFactory;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.modules.group.DefaultMusicAssignment;
import com.tofemusic.modules.group.DefaultMusicConfig;
import com.tofemusic.modules.group.DefaultMusicListener;
import com.tofemusic.modules.group.DefaultMusicResolver;
import com.tofemusic.modules.group.DefaultMusicResult;
import com.tofemusic.modules.group.DefaultMusicService;
import com.tofemusic.modules.group.GroupListener;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupRegionSelection;
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import com.tofemusic.modules.group.RegionBounds;
import com.tofemusic.modules.individual.IndividualPlaybackService;
import com.tofemusic.modules.individual.IndividualProgress;
import com.tofemusic.modules.individual.IndividualResult;
import com.tofemusic.modules.individual.IndividualStatus;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.stats.PlayerStats;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test doubles for the Phase 7 GUI: module services, a permission-aware
 * player, a counting scheduler and controller factories. Headless: no server.
 */
final class Phase7Fakes {

    private Phase7Fakes() {
    }

    static GuiServices services(IndividualPlaybackService individual, GroupPlaybackService group,
                                DefaultMusicService defaults, GroupRegionSelection selection) {
        return new GuiServices() {
            @Override
            public Optional<IndividualPlaybackService> individual() {
                return Optional.ofNullable(individual);
            }

            @Override
            public Optional<GroupPlaybackService> group() {
                return Optional.ofNullable(group);
            }

            @Override
            public Optional<DefaultMusicService> defaultMusic() {
                return Optional.ofNullable(defaults);
            }

            @Override
            public Optional<GroupRegionSelection> selection() {
                return Optional.ofNullable(selection);
            }
        };
    }

    /** Services that can be swapped at runtime (module enable/disable). */
    static final class SwitchableServices implements GuiServices {
        volatile GuiServices delegate;

        SwitchableServices(GuiServices delegate) {
            this.delegate = delegate;
        }

        @Override
        public Optional<IndividualPlaybackService> individual() {
            return delegate.individual();
        }

        @Override
        public Optional<GroupPlaybackService> group() {
            return delegate.group();
        }

        @Override
        public Optional<DefaultMusicService> defaultMusic() {
            return delegate.defaultMusic();
        }

        @Override
        public Optional<GroupRegionSelection> selection() {
            return delegate.selection();
        }
    }

    static PlayerGuiController playerController(GuiServices services, GuiTestSupport.FakeMusicAPI musicAPI,
                                                GuiTestSupport.FakeFavoritesAPI favorites,
                                                GuiTestSupport.FakeStatsAPI stats,
                                                GuiTestSupport.FakeSettingsAPI settings,
                                                PlatformScheduler scheduler) {
        return new PlayerGuiController(GuiManager.playerViews(), new InventoryRenderer(new IconFactory()),
                GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, services, SongCatalog.of(musicAPI), scheduler,
                favorites, stats, settings);
    }

    static AdminGuiController adminController(GuiServices services, List<String> playlists) {
        return new AdminGuiController(GuiTestSupport.MESSAGES, new InventoryRenderer(new IconFactory()), services,
                GuiTestSupport.DIRECT, () -> playlists, "BLAZE_ROD");
    }

    // ------------------------------------------------------------------
    // Scheduler that counts entity tasks (task budget measurements)
    // ------------------------------------------------------------------

    static final class CountingScheduler implements PlatformScheduler {
        final AtomicInteger entityTasks = new AtomicInteger();
        final AtomicInteger repeating = new AtomicInteger();
        final List<Runnable> retired = new ArrayList<>();
        boolean retireEverything;

        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            repeating.incrementAndGet();
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            entityTasks.incrementAndGet();
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task, Runnable retiredCallback) {
            entityTasks.incrementAndGet();
            if (retireEverything) {
                if (retiredCallback != null) {
                    retired.add(retiredCallback);
                    retiredCallback.run();
                }
                return;
            }
            task.run();
        }
    }

    // ------------------------------------------------------------------
    // Permission-aware player
    // ------------------------------------------------------------------

    static final class TestPlayer {
        final UUID id;
        final Set<String> permissions;
        final List<String> messages = new ArrayList<>();
        final UUID worldId = UUID.randomUUID();
        boolean online = true;
        int closed;
        int opened;
        final Player proxy;

        TestPlayer(UUID id, Set<String> permissions) {
            this.id = id;
            this.permissions = new HashSet<>(permissions);
            World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                    (target, method, args) -> switch (method.getName()) {
                        case "getUID" -> worldId;
                        case "getName" -> "world";
                        default -> defaultValue(method.getReturnType());
                    });
            Location location = new Location(world, 10, 64, 20);
            Server server = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                    new Class<?>[]{Server.class}, (target, method, args) -> switch (method.getName()) {
                        case "getWorlds" -> List.of(world);
                        case "getWorld" -> world;
                        default -> defaultValue(method.getReturnType());
                    });
            this.proxy = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                    (target, method, args) -> switch (method.getName()) {
                        case "getUniqueId" -> id;
                        case "isOnline" -> online;
                        case "getName" -> "Admin";
                        case "getWorld" -> world;
                        case "getLocation" -> location;
                        case "getServer" -> server;
                        case "hasPermission" -> args != null && args[0] instanceof String node
                                && this.permissions.contains(node);
                        case "sendMessage" -> {
                            if (args != null && args.length == 1 && args[0] instanceof String text) {
                                messages.add(text);
                            }
                            yield null;
                        }
                        case "closeInventory" -> {
                            closed++;
                            yield null;
                        }
                        case "openInventory" -> {
                            opened++;
                            yield null;
                        }
                        default -> defaultValue(method.getReturnType());
                    });
        }

        static TestPlayer admin() {
            return new TestPlayer(UUID.randomUUID(), Set.of(AdminGuiController.PERMISSION,
                    AdminGuiController.REGIONS_PERMISSION, AdminGuiController.DEFAULT_PERMISSION));
        }

        static TestPlayer regular() {
            return new TestPlayer(UUID.randomUUID(), Set.of("tofemusic.gui", "tofemusic.play"));
        }

        Player player() {
            return proxy;
        }

        String allMessages() {
            return String.join("\n", messages);
        }
    }

    static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class || type == long.class || type == short.class || type == byte.class) {
            return 0;
        }
        if (type == double.class || type == float.class) {
            return 0.0;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Individual service
    // ------------------------------------------------------------------

    static final class FakeIndividual implements IndividualPlaybackService {
        final List<String> calls = new ArrayList<>();
        RepeatMode repeat = RepeatMode.NONE;
        IndividualStatus status;
        IndividualProgress progress;
        CompletableFuture<IndividualResult> pendingPlay;
        CompletableFuture<Optional<IndividualProgress>> pendingProgress;
        final Set<String> favorites = new HashSet<>();
        List<String> queue = new ArrayList<>();

        void playing(String song, PlaybackState state, double position, double length, List<String> queued,
                     int history) {
            queue = new ArrayList<>(queued);
            status = new IndividualStatus(song, state, repeat, 100, 1.0, queued, history, false, 0, null);
            progress = new IndividualProgress(song, "Zun", state, position, length);
        }

        private CompletableFuture<IndividualResult> record(String call, IndividualResult result) {
            calls.add(call);
            return CompletableFuture.completedFuture(result);
        }

        @Override
        public CompletableFuture<IndividualResult> play(UUID playerId, String songId) {
            calls.add("play:" + songId);
            return pendingPlay != null ? pendingPlay
                    : CompletableFuture.completedFuture(new IndividualResult.Playing(songId));
        }

        @Override
        public CompletableFuture<IndividualResult> playPlaylist(UUID playerId, String playlistName) {
            return record("playlist:" + playlistName, new IndividualResult.Playing(playlistName));
        }

        @Override
        public CompletableFuture<IndividualResult> enqueue(UUID playerId, String songId) {
            queue.add(songId);
            return record("enqueue:" + songId, new IndividualResult.Queued(songId, queue.size()));
        }

        @Override
        public CompletableFuture<IndividualResult> stop(UUID playerId) {
            return record("stop", new IndividualResult.Stopped());
        }

        @Override
        public CompletableFuture<IndividualResult> pause(UUID playerId) {
            return record("pause", new IndividualResult.Paused());
        }

        @Override
        public CompletableFuture<IndividualResult> resume(UUID playerId) {
            return record("resume", new IndividualResult.Resumed());
        }

        @Override
        public CompletableFuture<IndividualResult> next(UUID playerId) {
            return record("next", new IndividualResult.Playing("next"));
        }

        @Override
        public CompletableFuture<IndividualResult> previous(UUID playerId) {
            return record("previous", new IndividualResult.Playing("previous"));
        }

        @Override
        public CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position) {
            String removed = queue.remove(position - 1);
            return record("remove:" + position, new IndividualResult.Removed(removed, position));
        }

        @Override
        public CompletableFuture<IndividualResult> clearQueue(UUID playerId) {
            int count = queue.size();
            queue.clear();
            return record("clear", new IndividualResult.Cleared(count));
        }

        @Override
        public void fadeIn(UUID playerId) {
        }

        @Override
        public void fadeOut(UUID playerId) {
        }

        @Override
        public int volume(UUID playerId) {
            return 100;
        }

        @Override
        public void setVolume(UUID playerId, int volume) {
            calls.add("volume:" + volume);
        }

        @Override
        public double speed(UUID playerId) {
            return 1.0;
        }

        @Override
        public void setSpeed(UUID playerId, double speed) {
            calls.add("speed:" + speed);
        }

        @Override
        public RepeatMode repeat(UUID playerId) {
            return repeat;
        }

        @Override
        public RepeatMode setRepeat(UUID playerId, RepeatMode mode) {
            calls.add("repeat:" + mode);
            repeat = mode;
            return mode;
        }

        @Override
        public Optional<IndividualStatus> status(UUID playerId) {
            if (status == null) {
                return Optional.empty();
            }
            return Optional.of(new IndividualStatus(status.currentSong(), status.state(), repeat, status.volume(),
                    status.speed(), queue, status.historySize(), false, 0, null));
        }

        @Override
        public CompletableFuture<Optional<IndividualProgress>> progress(UUID playerId) {
            if (pendingProgress != null) {
                return pendingProgress;
            }
            return CompletableFuture.completedFuture(Optional.ofNullable(progress));
        }

        @Override
        public List<String> queue(UUID playerId) {
            return List.copyOf(queue);
        }

        @Override
        public Set<String> favorites(UUID playerId) {
            return Set.copyOf(favorites);
        }

        @Override
        public boolean toggleFavorite(UUID playerId, String songId) {
            calls.add("favorite:" + songId);
            if (!favorites.add(songId)) {
                favorites.remove(songId);
                return false;
            }
            return true;
        }

        @Override
        public PlayerStats statistics(UUID playerId) {
            return PlayerStats.empty();
        }
    }

    // ------------------------------------------------------------------
    // Group + Default services
    // ------------------------------------------------------------------

    static final class FakeGroup implements GroupPlaybackService {
        final List<String> calls = new ArrayList<>();
        final Map<String, GroupRegion> regions = new LinkedHashMap<>();
        final Map<String, GroupStatus> statuses = new HashMap<>();

        GroupRegion add(String name, UUID world) {
            GroupRegion region = new GroupRegion(name, world, new RegionBounds(0, 0, 0, 9, 9, 9),
                    GroupPlaybackMode.SYNC, null, RepeatMode.NONE, 0L);
            regions.put(name, region);
            return region;
        }

        private CompletableFuture<GroupResult> saved(String call, GroupRegion region) {
            calls.add(call);
            regions.put(region.name(), region);
            return CompletableFuture.completedFuture(new GroupResult.RegionSaved(region));
        }

        private CompletableFuture<GroupResult> missing(String name) {
            return CompletableFuture.completedFuture(
                    new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name));
        }

        @Override
        public CompletableFuture<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                                           GroupPlaybackMode mode, String playlist, RepeatMode repeat) {
            return saved("create:" + name + ":" + bounds.describe(),
                    new GroupRegion(name, worldId, bounds, mode, playlist, repeat, 0L));
        }

        @Override
        public CompletableFuture<GroupResult> deleteRegion(String name) {
            calls.add("delete:" + name);
            regions.remove(name);
            return CompletableFuture.completedFuture(new GroupResult.RegionDeleted(name));
        }

        @Override
        public CompletableFuture<GroupResult> assignPlaylist(String name, String playlist) {
            GroupRegion region = regions.get(name);
            return region == null ? missing(name) : saved("playlist:" + name + ":" + playlist,
                    region.withPlaylist(playlist));
        }

        @Override
        public CompletableFuture<GroupResult> setMode(String name, GroupPlaybackMode mode) {
            GroupRegion region = regions.get(name);
            return region == null ? missing(name) : saved("mode:" + name + ":" + mode, region.withMode(mode));
        }

        @Override
        public CompletableFuture<GroupResult> setRepeat(String name, RepeatMode repeat) {
            GroupRegion region = regions.get(name);
            return region == null ? missing(name) : saved("repeat:" + name + ":" + repeat, region.withRepeat(repeat));
        }

        @Override
        public CompletableFuture<GroupResult> setSilent(String name, boolean silent) {
            GroupRegion region = regions.get(name);
            return region == null ? missing(name) : saved("silent:" + name + ":" + silent, region.withSilent(silent));
        }

        @Override
        public CompletableFuture<GroupResult> start(String name) {
            calls.add("start:" + name);
            return CompletableFuture.completedFuture(new GroupResult.Started(
                    GroupStatus.idle(regions.get(name))));
        }

        @Override
        public CompletableFuture<GroupResult> stop(String name) {
            calls.add("stop:" + name);
            return CompletableFuture.completedFuture(new GroupResult.Stopped(name));
        }

        @Override
        public CompletableFuture<GroupResult> next(String name) {
            calls.add("next:" + name);
            return CompletableFuture.completedFuture(new GroupResult.Advanced(GroupStatus.idle(regions.get(name))));
        }

        @Override
        public CompletableFuture<GroupResult> previous(String name) {
            calls.add("previous:" + name);
            return CompletableFuture.completedFuture(new GroupResult.Advanced(GroupStatus.idle(regions.get(name))));
        }

        @Override
        public List<GroupRegion> regions() {
            return List.copyOf(regions.values());
        }

        @Override
        public Optional<GroupRegion> region(String name) {
            return Optional.ofNullable(regions.get(name));
        }

        @Override
        public Optional<GroupStatus> status(String name) {
            GroupRegion region = regions.get(name);
            if (region == null) {
                return Optional.empty();
            }
            return Optional.of(statuses.getOrDefault(name, GroupStatus.idle(region)));
        }

        @Override
        public List<GroupStatus> sessions() {
            return List.copyOf(statuses.values());
        }

        @Override
        public void addListener(GroupListener listener) {
        }

        @Override
        public void removeListener(GroupListener listener) {
        }
    }

    static final class FakeDefaults implements DefaultMusicService {
        final List<String> calls = new ArrayList<>();
        DefaultMusicAssignment assignment = DefaultMusicAssignment.empty();
        DefaultMusicConfig config = DefaultMusicConfig.defaults();
        final Map<UUID, PlayerMusicSourceState> sources = new HashMap<>();

        private CompletableFuture<DefaultMusicResult> applied(String call) {
            calls.add(call);
            return CompletableFuture.completedFuture(new DefaultMusicResult.Applied(assignment, config));
        }

        @Override
        public CompletableFuture<DefaultMusicResult> setGlobalPlaylist(String playlist) {
            assignment = assignment.withGlobal(playlist);
            return applied("global:" + playlist);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> clearGlobalPlaylist() {
            assignment = assignment.withoutGlobal();
            return applied("clear-global");
        }

        @Override
        public CompletableFuture<DefaultMusicResult> setWorldPlaylist(UUID worldId, String playlist) {
            assignment = assignment.withWorld(worldId, playlist);
            return applied("world:" + worldId + ":" + playlist);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> clearWorldPlaylist(UUID worldId) {
            assignment = assignment.withoutWorld(worldId);
            return applied("clear-world:" + worldId);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> setFadeMillis(long fadeMillis) {
            config = config.withFadeMillis(fadeMillis);
            return applied("fade:" + fadeMillis);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> setRepeat(RepeatMode repeat) {
            config = config.withRepeat(repeat);
            return applied("repeat:" + repeat);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> requestTransition(UUID playerId) {
            calls.add("transition:" + playerId);
            return CompletableFuture.completedFuture(new DefaultMusicResult.TransitionRequested(playerId,
                    PlayerMusicSourceState.silent(playerId)));
        }

        @Override
        public DefaultMusicAssignment assignments() {
            return assignment;
        }

        @Override
        public DefaultMusicConfig config() {
            return config;
        }

        @Override
        public DefaultMusicResolver.Resolution resolve(UUID worldId) {
            return new DefaultMusicResolver().resolve(worldId, assignment);
        }

        @Override
        public Optional<PlayerMusicSourceState> currentSource(UUID playerId) {
            return Optional.ofNullable(sources.get(playerId));
        }

        @Override
        public void addListener(DefaultMusicListener listener) {
        }

        @Override
        public void removeListener(DefaultMusicListener listener) {
        }
    }
}
