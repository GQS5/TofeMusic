package com.tofemusic.modules.individual;

import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.mode.MusicModeService;
import com.tofemusic.core.module.ModuleContext;
import com.tofemusic.core.module.ModuleDescriptor;
import com.tofemusic.core.module.TofeModule;
import com.tofemusic.messages.Messages;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.StatsAPI;

import java.util.Set;

/**
 * The Individual mode module: independent personal playback for every player.
 *
 * <p>It owns one {@link IndividualPlaybackManager} per activation (published as
 * an {@link IndividualPlaybackService}), the {@code /music} branches of
 * {@link IndividualCommands} and the quit listener. Everything is registered
 * through {@link ModuleContext}, so disabling the module removes the commands,
 * unregisters the listener, stops observing playback and stops every session it
 * owns. A reload enables a brand-new instance - nothing is reused.</p>
 *
 * <p>Domain services (settings, favorites, statistics, playlists, messages) are
 * injected by the composition root ({@code TofeMusicPlugin}); the core services
 * (engine, commands, scheduler, listeners, storage) come from the context.</p>
 */
public final class IndividualModule implements TofeModule {

    public static final ModuleDescriptor DESCRIPTOR = new ModuleDescriptor(
            MusicMode.INDIVIDUAL.moduleId(),
            "Individual Mode",
            "1.0.0",
            "Per-player music: every listener owns their playback.",
            java.util.List.of(),
            Set.of(MusicMode.GROUP.moduleId()));

    private final SettingsAPI settings;
    private final FavoritesAPI favorites;
    private final StatsAPI stats;
    private final PlaylistAPI playlists;
    private final Messages messages;

    private IndividualPlaybackManager manager;

    public IndividualModule(SettingsAPI settings, FavoritesAPI favorites, StatsAPI stats,
                            PlaylistAPI playlists, Messages messages) {
        this.settings = settings;
        this.favorites = favorites;
        this.stats = stats;
        this.playlists = playlists;
        this.messages = messages;
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onEnable(ModuleContext context) {
        manager = new IndividualPlaybackManager(context.engine(), settings, favorites, stats,
                playlists, context.logger());
        context.provide(MusicModeService.class, () -> MusicMode.INDIVIDUAL);
        context.provide(IndividualPlaybackService.class, manager);

        context.resources().track(context.engine().observe(manager));

        IndividualCommands commands = new IndividualCommands(manager, context.engine(), playlists,
                context.scheduler(), messages);
        commands.register(context.commands());

        context.resources().track(context.listeners().register(new IndividualQuitListener(manager)));

        context.logger().info("TofeMusic: Individual module enabled");
    }

    @Override
    public void onDisable(ModuleContext context) {
        if (manager != null) {
            manager.stopAll();
            manager = null;
        }
    }
}
