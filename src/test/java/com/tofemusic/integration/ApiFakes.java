package com.tofemusic.integration;

import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.module.ModuleId;
import com.tofemusic.core.service.ServiceRegistry;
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
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;
import com.tofemusic.modules.group.RegionBounds;
import com.tofemusic.modules.individual.IndividualPlaybackService;
import com.tofemusic.modules.individual.IndividualProgress;
import com.tofemusic.modules.individual.IndividualResult;
import com.tofemusic.modules.individual.IndividualStatus;
import com.tofemusic.stats.PlayerStats;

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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Internal-service doubles for the public API bridge tests. */
final class ApiFakes {

    static final Logger LOGGER = Logger.getLogger("api-bridge-test");
    static final ModuleId INDIVIDUAL_MODULE = MusicMode.INDIVIDUAL.moduleId();
    static final ModuleId GROUP_MODULE = MusicMode.GROUP.moduleId();

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private ApiFakes() {
    }

    /** Controllable online set. */
    static final class Presence implements PlayerPresence, WorldPresence {
        final Set<UUID> online = ConcurrentHashMap.newKeySet();
        final Set<UUID> worlds = ConcurrentHashMap.newKeySet();

        @Override
        public boolean isOnline(UUID playerId) {
            return playerId != null && online.contains(playerId);
        }

        @Override
        public boolean exists(UUID worldId) {
            return worldId != null && worlds.contains(worldId);
        }
    }

    static ExternalApiProvider provider(ServiceRegistry registry, MusicMode mode, Presence presence) {
        return new ExternalApiProvider(registry, mode, "0.9.0-test", presence, presence, LOGGER);
    }

    /** Simulates the Individual module enabling: what ModuleContext.provide does. */
    static FakeIndividual enableIndividual(ServiceRegistry registry) {
        FakeIndividual individual = new FakeIndividual();
        registry.register(INDIVIDUAL_MODULE, IndividualPlaybackService.class, individual);
        return individual;
    }

    /** Simulates the Group module enabling: both Group-mode services appear. */
    static FakeGroup enableGroup(ServiceRegistry registry, FakeDefaults defaults) {
        FakeGroup group = new FakeGroup();
        registry.register(GROUP_MODULE, GroupPlaybackService.class, group);
        registry.register(GROUP_MODULE, DefaultMusicService.class, defaults);
        return group;
    }

    // ------------------------------------------------------------------
    // Individual
    // ------------------------------------------------------------------

    static final class FakeIndividual implements IndividualPlaybackService {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final Set<String> favorites = ConcurrentHashMap.newKeySet();
        final List<String> queue = new CopyOnWriteArrayList<>();
        volatile CompletableFuture<IndividualResult> next;
        volatile RuntimeException throwOnCall;
        volatile RepeatMode repeat = RepeatMode.NONE;
        volatile int volume = 100;
        volatile double speed = 1.0;
        volatile IndividualStatus status;
        volatile CompletableFuture<Optional<IndividualProgress>> progress =
                CompletableFuture.completedFuture(Optional.empty());
        volatile boolean favoritesReadOnly;

        private CompletableFuture<IndividualResult> answer(String call, IndividualResult fallback) {
            calls.add(call);
            if (throwOnCall != null) {
                throw throwOnCall;
            }
            CompletableFuture<IndividualResult> pending = next;
            if (pending != null) {
                next = null;
                return pending;
            }
            return CompletableFuture.completedFuture(fallback);
        }

        @Override
        public CompletableFuture<IndividualResult> play(UUID playerId, String songId) {
            return answer("play:" + songId, new IndividualResult.Playing(songId));
        }

        @Override
        public CompletableFuture<IndividualResult> playPlaylist(UUID playerId, String playlistName) {
            return answer("playlist:" + playlistName, new IndividualResult.Playing("first"));
        }

        @Override
        public CompletableFuture<IndividualResult> enqueue(UUID playerId, String songId) {
            queue.add(songId);
            return answer("enqueue:" + songId, new IndividualResult.Queued(songId, queue.size()));
        }

        @Override
        public CompletableFuture<IndividualResult> stop(UUID playerId) {
            return answer("stop", new IndividualResult.Stopped());
        }

        @Override
        public CompletableFuture<IndividualResult> pause(UUID playerId) {
            return answer("pause", new IndividualResult.Paused());
        }

        @Override
        public CompletableFuture<IndividualResult> resume(UUID playerId) {
            return answer("resume", new IndividualResult.Resumed());
        }

        @Override
        public CompletableFuture<IndividualResult> next(UUID playerId) {
            return answer("next", new IndividualResult.Rejected(IndividualResult.Reason.EMPTY_QUEUE, ""));
        }

        @Override
        public CompletableFuture<IndividualResult> previous(UUID playerId) {
            return answer("previous", new IndividualResult.Rejected(IndividualResult.Reason.NO_SESSION, ""));
        }

        @Override
        public CompletableFuture<IndividualResult> removeFromQueue(UUID playerId, int position) {
            return answer("remove:" + position, new IndividualResult.Removed("song", position));
        }

        @Override
        public CompletableFuture<IndividualResult> clearQueue(UUID playerId) {
            int size = queue.size();
            queue.clear();
            return answer("clear", new IndividualResult.Cleared(size));
        }

        @Override
        public void fadeIn(UUID playerId) {
            calls.add("fadeIn");
        }

        @Override
        public void fadeOut(UUID playerId) {
            calls.add("fadeOut");
        }

        @Override
        public int volume(UUID playerId) {
            return volume;
        }

        @Override
        public void setVolume(UUID playerId, int volume) {
            calls.add("volume:" + volume);
            this.volume = Math.max(0, Math.min(100, volume));
        }

        @Override
        public double speed(UUID playerId) {
            return speed;
        }

        @Override
        public void setSpeed(UUID playerId, double speed) {
            calls.add("speed:" + speed);
            this.speed = Math.round(speed * 4) / 4.0;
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
            return Optional.ofNullable(status);
        }

        @Override
        public CompletableFuture<Optional<IndividualProgress>> progress(UUID playerId) {
            return progress;
        }

        @Override
        public List<String> queue(UUID playerId) {
            return new ArrayList<>(queue);
        }

        @Override
        public Set<String> favorites(UUID playerId) {
            return new HashSet<>(favorites);
        }

        @Override
        public boolean toggleFavorite(UUID playerId, String songId) {
            if (favoritesReadOnly) {
                return false;
            }
            if (!favorites.add(songId)) {
                favorites.remove(songId);
                return false;
            }
            return true;
        }

        @Override
        public PlayerStats statistics(UUID playerId) {
            return new PlayerStats(5000L, 3, "intro", 2, "Zun", List.of("intro", "outro"),
                    Map.of("intro", 1L), null);
        }

        static IndividualStatus playing(String song) {
            return new IndividualStatus(song, PlaybackState.PLAYING, RepeatMode.ALL, 80, 1.5,
                    List.of("b", "c"), 1, true, 1200L, null);
        }
    }

    // ------------------------------------------------------------------
    // Group
    // ------------------------------------------------------------------

    static final class FakeGroup implements GroupPlaybackService {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final Map<String, GroupRegion> regions = new LinkedHashMap<>();
        final Map<UUID, String> membership = new ConcurrentHashMap<>();
        final List<GroupListener> listeners = new CopyOnWriteArrayList<>();
        volatile GroupResult nextResult;

        GroupRegion add(String name, UUID world, RegionBounds bounds) {
            GroupRegion region = new GroupRegion(name, world, bounds, GroupPlaybackMode.SYNC, "calm",
                    RepeatMode.ALL, 7L);
            regions.put(name, region);
            return region;
        }

        private CompletableFuture<GroupResult> answer(String call, GroupResult fallback) {
            calls.add(call);
            GroupResult result = nextResult;
            nextResult = null;
            return CompletableFuture.completedFuture(result != null ? result : fallback);
        }

        @Override
        public CompletableFuture<GroupResult> createRegion(String name, UUID worldId, RegionBounds bounds,
                                                           GroupPlaybackMode mode, String playlist,
                                                           RepeatMode repeat) {
            GroupRegion region = new GroupRegion(name, worldId, bounds, mode, playlist, repeat, 1L);
            regions.put(region.name(), region);
            return answer("create:" + name + ":" + mode + ":" + playlist + ":" + repeat,
                    new GroupResult.RegionSaved(region));
        }

        @Override
        public CompletableFuture<GroupResult> deleteRegion(String name) {
            regions.remove(name);
            return answer("delete:" + name, new GroupResult.RegionDeleted(name));
        }

        @Override
        public CompletableFuture<GroupResult> assignPlaylist(String name, String playlist) {
            return answer("assign:" + name + ":" + playlist, saved(name, r -> r.withPlaylist(playlist)));
        }

        @Override
        public CompletableFuture<GroupResult> setMode(String name, GroupPlaybackMode mode) {
            return answer("mode:" + name + ":" + mode, saved(name, r -> r.withMode(mode)));
        }

        @Override
        public CompletableFuture<GroupResult> setRepeat(String name, RepeatMode repeat) {
            return answer("repeat:" + name + ":" + repeat, saved(name, r -> r.withRepeat(repeat)));
        }

        @Override
        public CompletableFuture<GroupResult> setSilent(String name, boolean silent) {
            return answer("silent:" + name + ":" + silent, saved(name, r -> r.withSilent(silent)));
        }

        private GroupResult saved(String name, java.util.function.UnaryOperator<GroupRegion> change) {
            GroupRegion region = regions.get(name);
            if (region == null) {
                return new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name);
            }
            GroupRegion updated = change.apply(region);
            regions.put(name, updated);
            return new GroupResult.RegionSaved(updated);
        }

        @Override
        public CompletableFuture<GroupResult> start(String name) {
            GroupRegion region = regions.get(name);
            return answer("start:" + name, region == null
                    ? new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, name)
                    : new GroupResult.Started(GroupStatus.idle(region)));
        }

        @Override
        public CompletableFuture<GroupResult> stop(String name) {
            return answer("stop:" + name, new GroupResult.Stopped(name));
        }

        @Override
        public CompletableFuture<GroupResult> next(String name) {
            return answer("next:" + name, new GroupResult.Rejected(GroupResult.Reason.NO_SESSION, name));
        }

        @Override
        public CompletableFuture<GroupResult> previous(String name) {
            return answer("previous:" + name, new GroupResult.Rejected(GroupResult.Reason.NO_SESSION, name));
        }

        @Override
        public List<GroupRegion> regions() {
            return new ArrayList<>(regions.values());
        }

        @Override
        public Optional<GroupRegion> region(String name) {
            return Optional.ofNullable(regions.get(name));
        }

        @Override
        public Optional<GroupStatus> status(String name) {
            return region(name).map(GroupStatus::idle);
        }

        @Override
        public List<GroupStatus> sessions() {
            List<GroupStatus> statuses = new ArrayList<>();
            for (GroupRegion region : regions.values()) {
                statuses.add(new GroupStatus(region.name(), region.mode(), region.playlist(), region.repeat(),
                        true, "song", 12.5, List.copyOf(membersOf(region.name())), 2, null));
            }
            return statuses;
        }

        @Override
        public Optional<String> regionOf(UUID playerId) {
            return Optional.ofNullable(membership.get(playerId));
        }

        @Override
        public Set<UUID> membersOf(String regionName) {
            Set<UUID> members = new HashSet<>();
            membership.forEach((player, region) -> {
                if (region.equals(regionName)) {
                    members.add(player);
                }
            });
            return members;
        }

        @Override
        public void addListener(GroupListener listener) {
            listeners.add(listener);
        }

        @Override
        public void removeListener(GroupListener listener) {
            listeners.remove(listener);
        }
    }

    // ------------------------------------------------------------------
    // Default Music
    // ------------------------------------------------------------------

    static final class FakeDefaults implements DefaultMusicService {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<DefaultMusicListener> listeners = new CopyOnWriteArrayList<>();
        final Map<UUID, PlayerMusicSourceState> sources = new HashMap<>();
        volatile DefaultMusicAssignment assignment = DefaultMusicAssignment.empty();
        volatile DefaultMusicConfig config = DefaultMusicConfig.defaults();
        volatile DefaultMusicResult nextResult;

        private CompletableFuture<DefaultMusicResult> applied(String call) {
            calls.add(call);
            DefaultMusicResult result = nextResult;
            nextResult = null;
            return CompletableFuture.completedFuture(result != null ? result
                    : new DefaultMusicResult.Applied(assignment, config));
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
            return applied("world:" + playlist);
        }

        @Override
        public CompletableFuture<DefaultMusicResult> clearWorldPlaylist(UUID worldId) {
            assignment = assignment.withoutWorld(worldId);
            return applied("clear-world");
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
            calls.add("transition");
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
            listeners.add(listener);
        }

        @Override
        public void removeListener(DefaultMusicListener listener) {
            listeners.remove(listener);
        }
    }
}
