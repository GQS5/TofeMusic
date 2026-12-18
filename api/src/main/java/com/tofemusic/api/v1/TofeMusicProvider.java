package com.tofemusic.api.v1;

import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.individual.IndividualMusicService;

import java.util.Optional;

/**
 * The entry point of the public TofeMusic API.
 *
 * <h2>Discovery</h2>
 * <p>TofeMusic registers one provider with Bukkit's {@code ServicesManager}
 * while it is enabled, and unregisters it when it disables:</p>
 * <pre>{@code
 * RegisteredServiceProvider<TofeMusicProvider> registration =
 *         Bukkit.getServicesManager().getRegistration(TofeMusicProvider.class);
 * TofeMusicProvider tofeMusic = registration == null ? null : registration.getProvider();
 * }</pre>
 * <p>That registration is the only supported way to obtain the API. Internal
 * TofeMusic classes are not part of the contract and may change in any
 * release.</p>
 *
 * <h2>Mode-specific services</h2>
 * <p>Individual and Group are mutually exclusive modes. A service of the
 * inactive mode is reported as {@link Availability#INACTIVE_MODE} and its
 * accessor returns {@link Optional#empty()}; it never returns a dummy
 * implementation.</p>
 *
 * <h2>Threads</h2>
 * <p>Every method is thread-safe, non-blocking and may be called from any
 * thread, including Folia region and entity threads.</p>
 *
 * <h2>Lifecycle</h2>
 * <p>After TofeMusic disables, {@link #isEnabled()} is {@code false}, every
 * availability is {@link Availability#PLUGIN_DISABLED}, every handle is
 * invalid and every subscription is cancelled. Drop your reference: a
 * re-enabled TofeMusic registers a new provider.</p>
 *
 * @since 1.0
 */
public interface TofeMusicProvider {

    /** The version of the API contract this provider implements. */
    ApiVersion apiVersion();

    /** The TofeMusic plugin version, for diagnostics only. */
    String pluginVersion();

    /** True while TofeMusic is enabled and this provider is registered. */
    boolean isEnabled();

    /**
     * The configured music mode, or empty once TofeMusic has disabled. The mode
     * is fixed for the lifetime of this provider.
     */
    Optional<MusicMode> activeMode();

    /** Whether the given service can be used right now, and why not. */
    Availability availability(ServiceType type);

    /**
     * The Individual service, when TofeMusic runs in Individual mode and the
     * module is enabled. The returned handle is valid until the module is
     * disabled or reloaded; see {@link MusicService}.
     */
    Optional<IndividualMusicService> individual();

    /** The Group (Music Disco region) service, when Group mode is active and enabled. */
    Optional<GroupMusicService> group();

    /** The Default Music service, when Group mode is active and enabled. */
    Optional<DefaultMusicService> defaultMusic();

    /**
     * Listens for services appearing and disappearing. The subscription is
     * cancelled automatically when TofeMusic disables. If the provider is
     * already disabled, the returned subscription is inactive.
     */
    Subscription addAvailabilityListener(AvailabilityListener listener);
}
