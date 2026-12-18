package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.mode.MusicModeService;
import com.tofemusic.core.module.ModuleContext;
import com.tofemusic.core.module.ModuleDescriptor;
import com.tofemusic.core.module.TofeModule;
import com.tofemusic.core.storage.StorageDomain;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.core.storage.YamlStore;
import com.tofemusic.messages.Messages;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * The Group mode module: Music Disco regions with SYNC or ON_ENTRY playback,
 * plus the Default Music ambient soundtrack that plays outside regions.
 *
 * <p>Everything is registered through {@link ModuleContext}: the mode service,
 * the {@link GroupPlaybackService}, the {@link DefaultMusicService}, the
 * {@code /music disco} and {@code /music default} branches, the movement and
 * selection listeners and the playback observers. Disabling the module stops
 * every Group- and Default-owned session and releases every registration.</p>
 */
public final class GroupModule implements TofeModule {

    public static final ModuleDescriptor DESCRIPTOR = new ModuleDescriptor(
            MusicMode.GROUP.moduleId(),
            "Group Mode",
            "1.0.0",
            "Region-based music: shared or per-player timelines inside disco regions, "
                    + "with an ambient default soundtrack outside them.",
            List.of(),
            Set.of(MusicMode.INDIVIDUAL.moduleId()));

    private final PlaylistAPI playlists;
    private final Messages messages;
    private final GroupConfig config;
    private final Supplier<Collection<? extends Player>> onlinePlayers;
    private final DefaultMusicCommands.WorldLookup worlds;

    private GroupSessionManager sessions;
    private DefaultMusicManager defaultMusic;

    public GroupModule(PlaylistAPI playlists, Messages messages, GroupConfig config,
                       Supplier<Collection<? extends Player>> onlinePlayers) {
        this(playlists, messages, config, onlinePlayers,
                DefaultMusicCommands.WorldLookup.bukkitWorlds());
    }

    public GroupModule(PlaylistAPI playlists, Messages messages, GroupConfig config,
                       Supplier<Collection<? extends Player>> onlinePlayers,
                       DefaultMusicCommands.WorldLookup worlds) {
        this.playlists = playlists;
        this.messages = messages;
        this.config = config == null ? GroupConfig.defaults() : config;
        this.onlinePlayers = onlinePlayers == null ? List::of : onlinePlayers;
        this.worlds = worlds == null ? DefaultMusicCommands.WorldLookup.none() : worlds;
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onEnable(ModuleContext context) {
        Logger logger = context.logger();
        GroupRegionManager regions = new GroupRegionManager(config.maxRegions(),
                config.maxRegionVolume(), logger);
        sessions = new GroupSessionManager(context.engine(), this::playlistSongs, logger);
        GroupPlaybackApi api = new GroupPlaybackApi(regions, sessions, playlists, logger);
        GroupRegionSelection selection = new GroupRegionSelection(config.maxRegionVolume());
        RegionMovementListener movement = new RegionMovementListener(regions, sessions,
                context.scheduler());
        api.setRegionRefresh(() -> movement.refreshAll(onlinePlayers.get()));

        DefaultMusicManager defaultMusic = new DefaultMusicManager(context.engine(), playlists,
                regions, sessions, context.scheduler(), onlinePlayers,
                new DefaultMusicConfig(config.defaultMusicFadeMillis(),
                        config.defaultMusicRepeat()), logger);
        this.defaultMusic = defaultMusic;
        // Default Music reacts to membership first; the API then reports it to
        // GroupListener integrations (report only, no playback change).
        sessions.setMembershipObserver(fanOut(defaultMusic, api.membershipEvents()));
        sessions.setEntryGate(defaultMusic::prepareRegionStart);

        context.provide(MusicModeService.class, () -> MusicMode.GROUP);
        context.provide(GroupPlaybackService.class, api);
        context.provide(DefaultMusicService.class, defaultMusic);
        // The admin GUI drives the same per-admin selection as /music disco and
        // the selection item; publishing it avoids a second selection model.
        context.provide(GroupRegionSelection.class, selection);
        context.resources().track(context.engine().observe(sessions));
        context.resources().track(context.engine().observe(defaultMusic));
        context.resources().track(defaultMusic);

        api.addListener(defaultMusic);
        context.resources().onClose(() -> api.removeListener(defaultMusic));

        new GroupCommands(api, regions, selection, playlists, context.scheduler(), messages)
                .register(context.commands());
        new DefaultMusicCommands(defaultMusic, playlists, context.scheduler(), messages,
                worlds, onlinePlayers).register(context.commands());

        context.resources().track(context.listeners().register(
                new RegionSelectionListener(selection, messages, config.selectionItem())));
        context.resources().track(context.listeners().register(movement));

        StorageManager storage = context.storage();
        if (storage == null) {
            regions.applyLoaded(new YamlConfiguration());
            defaultMusic.applyDefaults();
            defaultMusic.refreshAll(onlinePlayers.get());
            return;
        }
        YamlStore regionStore = storage.store(StorageDomain.REGIONS);
        regions.attach(regionStore);
        YamlStore defaultStore = storage.store(StorageDomain.DEFAULT_MUSIC);
        defaultMusic.attach(defaultStore);

        // Region definitions and default assignments load before player
        // detection starts; both stores share the storage I/O thread.
        CompletableFuture<YamlStore.LoadResult> regionLoad = regionStore.loadAsync();
        CompletableFuture<YamlStore.LoadResult> defaultLoad = defaultStore.loadAsync();
        CompletableFuture.allOf(regionLoad, defaultLoad).whenComplete((ignored, error) -> {
            YamlStore.LoadResult regionResult = regionLoad.join();
            YamlStore.LoadResult defaultResult = defaultLoad.join();
            context.scheduler().runOnMain(() -> {
                if (!context.isActive()) {
                    return;
                }
                if (regionResult.isFailure()) {
                    logger.severe("TofeMusic: region storage could not be read; region "
                            + "detection stays off and the file is left untouched: "
                            + regionResult.cause());
                } else {
                    GroupRegionManager.LoadOutcome outcome = regions.applyLoaded(regionStore.data());
                    logger.info("TofeMusic: loaded " + outcome.loaded() + " region(s)"
                            + (outcome.hasRejected()
                            ? ", " + outcome.rejected().size() + " rejected (kept in the file)" : ""));
                }
                if (defaultResult.isFailure()) {
                    logger.severe("TofeMusic: default music storage could not be read; the "
                            + "file is left untouched: " + defaultResult.cause());
                } else {
                    defaultMusic.applyLoaded(defaultStore.data());
                }
                movement.refreshAll(onlinePlayers.get());
                defaultMusic.refreshAll(onlinePlayers.get());
            });
        });
    }

    @Override
    public void onDisable(ModuleContext context) {
        // Default transitions first: they may hold delayed entity tasks and a
        // fade-out waiting on the engine; then stop every region session.
        if (defaultMusic != null) {
            defaultMusic.shutdown();
            defaultMusic = null;
        }
        if (sessions != null) {
            sessions.shutdown();
            sessions = null;
        }
    }

    static GroupSessionManager.MembershipObserver fanOut(GroupSessionManager.MembershipObserver primary,
                                                         GroupSessionManager.MembershipObserver reporter) {
        return new GroupSessionManager.MembershipObserver() {
            @Override
            public void onMembershipChanged(java.util.UUID playerId, java.util.UUID worldId,
                                            GroupRegion region, boolean regionSourceStopping) {
                primary.onMembershipChanged(playerId, worldId, region, regionSourceStopping);
                reporter.onMembershipChanged(playerId, worldId, region, regionSourceStopping);
            }

            @Override
            public void onRegionSourceStopped(java.util.UUID playerId, String regionName) {
                primary.onRegionSourceStopped(playerId, regionName);
            }

            @Override
            public void onPlayerQuit(java.util.UUID playerId) {
                primary.onPlayerQuit(playerId);
                reporter.onPlayerQuit(playerId);
            }
        };
    }

    private java.util.concurrent.CompletableFuture<List<String>> playlistSongs(String playlistName) {
        return playlists.show(playlistName).thenApply(result ->
                result instanceof PlaylistResult.Shown(var snapshot)
                        ? snapshot.getEffectiveOrder() : List.of());
    }
}
