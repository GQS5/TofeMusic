package com.tofemusic.integration;

import com.tofemusic.api.v1.ApiVersion;
import com.tofemusic.api.v1.Availability;
import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.AvailabilityListener;
import com.tofemusic.api.v1.MusicMode;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.individual.IndividualPlaybackService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The one {@link TofeMusicProvider} TofeMusic registers with Bukkit's
 * {@code ServicesManager}. It sits on top of the internal
 * {@link ServiceRegistry} and is the only bridge between the public API and
 * the modules.
 *
 * <ul>
 *   <li>Handles are created lazily and bound to one internal service
 *       instance. The provider listens to registry changes and invalidates a
 *       handle (cancelling its subscriptions) the moment its module is
 *       disabled or reloaded, before availability listeners hear about it.</li>
 *   <li>Internal registry keys ({@code Class} objects of internal interfaces)
 *       never leave this package.</li>
 *   <li>{@link #shutdown()} is idempotent and permanent.</li>
 * </ul>
 */
public final class ExternalApiProvider implements TofeMusicProvider {

    private final ServiceRegistry registry;
    private final MusicMode mode;
    private final String pluginVersion;
    private final PlayerPresence presence;
    private final WorldPresence worlds;
    private final Logger logger;
    private final Runnable registryListener = this::onRegistryChanged;
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final Set<AvailabilityEntry> availabilityListeners = ConcurrentHashMap.newKeySet();

    private final Object lock = new Object();
    private final Map<ServiceType, Availability> last = new EnumMap<>(ServiceType.class);
    private IndividualServiceAdapter individual;
    private GroupServiceAdapter group;
    private DefaultMusicServiceAdapter defaultMusic;

    public ExternalApiProvider(ServiceRegistry registry, com.tofemusic.core.mode.MusicMode mode,
                               String pluginVersion, PlayerPresence presence, WorldPresence worlds,
                               Logger logger) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.mode = Objects.requireNonNull(mode, "mode") == com.tofemusic.core.mode.MusicMode.GROUP
                ? MusicMode.GROUP : MusicMode.INDIVIDUAL;
        this.pluginVersion = pluginVersion == null ? "unknown" : pluginVersion;
        this.presence = presence == null ? PlayerPresence.everyone() : presence;
        this.worlds = worlds == null ? WorldPresence.any() : worlds;
        this.logger = logger == null ? Logger.getLogger("TofeMusic") : logger;
        synchronized (lock) {
            for (ServiceType type : ServiceType.values()) {
                last.put(type, computeAvailability(type));
            }
        }
        registry.addChangeListener(registryListener);
    }

    // ------------------------------------------------------------------
    // TofeMusicProvider
    // ------------------------------------------------------------------

    @Override
    public ApiVersion apiVersion() {
        return ApiVersion.CURRENT;
    }

    @Override
    public String pluginVersion() {
        return pluginVersion;
    }

    @Override
    public boolean isEnabled() {
        return enabled.get();
    }

    @Override
    public Optional<MusicMode> activeMode() {
        return enabled.get() ? Optional.of(mode) : Optional.empty();
    }

    @Override
    public Availability availability(ServiceType type) {
        Objects.requireNonNull(type, "type");
        return computeAvailability(type);
    }

    @Override
    public Optional<IndividualMusicService> individual() {
        if (!enabled.get() || !mode.provides(ServiceType.INDIVIDUAL)) {
            return Optional.empty();
        }
        IndividualPlaybackService service = registry.find(IndividualPlaybackService.class).orElse(null);
        if (service == null) {
            return Optional.empty();
        }
        synchronized (lock) {
            if (!enabled.get()) {
                return Optional.empty();
            }
            if (individual == null || !individual.isBoundTo(service) || !individual.isValid()) {
                individual = new IndividualServiceAdapter(service, registry, presence, logger);
            }
            return Optional.of(individual);
        }
    }

    @Override
    public Optional<GroupMusicService> group() {
        if (!enabled.get() || !mode.provides(ServiceType.GROUP)) {
            return Optional.empty();
        }
        GroupPlaybackService service = registry.find(GroupPlaybackService.class).orElse(null);
        if (service == null) {
            return Optional.empty();
        }
        synchronized (lock) {
            if (!enabled.get()) {
                return Optional.empty();
            }
            if (group == null || !group.isBoundTo(service) || !group.isValid()) {
                group = new GroupServiceAdapter(service, registry, worlds, logger);
            }
            return Optional.of(group);
        }
    }

    @Override
    public Optional<DefaultMusicService> defaultMusic() {
        if (!enabled.get() || !mode.provides(ServiceType.DEFAULT_MUSIC)) {
            return Optional.empty();
        }
        com.tofemusic.modules.group.DefaultMusicService service =
                registry.find(com.tofemusic.modules.group.DefaultMusicService.class).orElse(null);
        if (service == null) {
            return Optional.empty();
        }
        synchronized (lock) {
            if (!enabled.get()) {
                return Optional.empty();
            }
            if (defaultMusic == null || !defaultMusic.isBoundTo(service) || !defaultMusic.isValid()) {
                defaultMusic = new DefaultMusicServiceAdapter(service, registry, presence, worlds, logger);
            }
            return Optional.of(defaultMusic);
        }
    }

    @Override
    public Subscription addAvailabilityListener(AvailabilityListener listener) {
        Objects.requireNonNull(listener, "listener");
        if (!enabled.get()) {
            return ServiceHandle.HandleSubscription.inactive();
        }
        AvailabilityEntry entry = new AvailabilityEntry(listener);
        availabilityListeners.add(entry);
        if (!enabled.get()) {
            entry.unsubscribe();
        }
        return entry;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Permanently closes the provider: every handle becomes invalid, every
     * subscription is cancelled, availability listeners hear PLUGIN_DISABLED
     * once and are then dropped. Idempotent.
     */
    public void shutdown() {
        if (!enabled.compareAndSet(true, false)) {
            return;
        }
        registry.removeChangeListener(registryListener);
        List<AvailabilityChange> changes = new ArrayList<>();
        synchronized (lock) {
            invalidate(individual);
            invalidate(group);
            invalidate(defaultMusic);
            individual = null;
            group = null;
            defaultMusic = null;
            for (ServiceType type : ServiceType.values()) {
                Availability previous = last.put(type, Availability.PLUGIN_DISABLED);
                if (previous != Availability.PLUGIN_DISABLED) {
                    changes.add(new AvailabilityChange(type, previous, Availability.PLUGIN_DISABLED));
                }
            }
        }
        fire(changes);
        for (AvailabilityEntry entry : Set.copyOf(availabilityListeners)) {
            entry.unsubscribe();
        }
    }

    /** Number of live availability listeners (diagnostics and tests). */
    public int availabilityListenerCount() {
        return availabilityListeners.size();
    }

    private void onRegistryChanged() {
        if (!enabled.get()) {
            return;
        }
        List<AvailabilityChange> changes = new ArrayList<>();
        synchronized (lock) {
            individual = dropIfStale(individual);
            group = dropIfStale(group);
            defaultMusic = dropIfStale(defaultMusic);
            for (ServiceType type : ServiceType.values()) {
                Availability now = computeAvailability(type);
                Availability previous = last.put(type, now);
                if (previous != now) {
                    changes.add(new AvailabilityChange(type, previous, now));
                }
            }
        }
        fire(changes);
    }

    private Availability computeAvailability(ServiceType type) {
        if (!enabled.get()) {
            return Availability.PLUGIN_DISABLED;
        }
        if (!mode.provides(type)) {
            return Availability.INACTIVE_MODE;
        }
        Class<?> internal = switch (type) {
            case INDIVIDUAL -> IndividualPlaybackService.class;
            case GROUP -> GroupPlaybackService.class;
            case DEFAULT_MUSIC -> com.tofemusic.modules.group.DefaultMusicService.class;
        };
        return registry.find(internal).isPresent() ? Availability.AVAILABLE : Availability.MODULE_DISABLED;
    }

    private static <H extends ServiceHandle<?>> H dropIfStale(H handle) {
        if (handle != null && !handle.isAvailable()) {
            handle.invalidate();
            return null;
        }
        return handle;
    }

    private static void invalidate(ServiceHandle<?> handle) {
        if (handle != null) {
            handle.invalidate();
        }
    }

    private void fire(List<AvailabilityChange> changes) {
        for (AvailabilityChange change : changes) {
            for (AvailabilityEntry entry : availabilityListeners) {
                if (!entry.isActive()) {
                    continue;
                }
                try {
                    entry.listener.onAvailabilityChanged(change);
                } catch (RuntimeException | LinkageError e) {
                    logger.log(Level.WARNING, "TofeMusic API: an availability listener failed", e);
                }
            }
        }
    }

    private final class AvailabilityEntry implements Subscription {

        private final AvailabilityListener listener;
        private final AtomicBoolean active = new AtomicBoolean(true);

        private AvailabilityEntry(AvailabilityListener listener) {
            this.listener = listener;
        }

        @Override
        public void unsubscribe() {
            if (active.compareAndSet(true, false)) {
                availabilityListeners.remove(this);
            }
        }

        @Override
        public boolean isActive() {
            return active.get();
        }
    }
}
