package com.tofemusic.gui;

import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.DefaultMusicService;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.group.GroupRegionSelection;
import com.tofemusic.modules.individual.IndividualPlaybackService;

import java.util.Optional;

/**
 * How the GUI reaches the module services. Lookups go through the core
 * {@link ServiceRegistry} on every use, so a disabled or reloaded module is
 * never called through a stale reference: once a module is disabled its
 * services disappear and the GUI degrades (Group controls vanish, Individual
 * controls become read-only) instead of touching a dead instance.
 *
 * <p>The GUI never sees the playback engine, its dispatcher or a module's
 * internal managers - only these published service interfaces.</p>
 */
public interface GuiServices {

    Optional<IndividualPlaybackService> individual();

    Optional<GroupPlaybackService> group();

    Optional<DefaultMusicService> defaultMusic();

    Optional<GroupRegionSelection> selection();

    /** Live view over the core service registry. */
    static GuiServices of(ServiceRegistry registry) {
        return new GuiServices() {
            @Override
            public Optional<IndividualPlaybackService> individual() {
                return registry.find(IndividualPlaybackService.class);
            }

            @Override
            public Optional<GroupPlaybackService> group() {
                return registry.find(GroupPlaybackService.class);
            }

            @Override
            public Optional<DefaultMusicService> defaultMusic() {
                return registry.find(DefaultMusicService.class);
            }

            @Override
            public Optional<GroupRegionSelection> selection() {
                return registry.find(GroupRegionSelection.class);
            }
        };
    }

    /** No module services at all (GUI disabled paths and tests). */
    static GuiServices none() {
        return new GuiServices() {
            @Override
            public Optional<IndividualPlaybackService> individual() {
                return Optional.empty();
            }

            @Override
            public Optional<GroupPlaybackService> group() {
                return Optional.empty();
            }

            @Override
            public Optional<DefaultMusicService> defaultMusic() {
                return Optional.empty();
            }

            @Override
            public Optional<GroupRegionSelection> selection() {
                return Optional.empty();
            }
        };
    }
}
